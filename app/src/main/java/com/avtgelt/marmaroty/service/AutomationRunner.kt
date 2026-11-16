package com.avtgelt.marmaroty.service

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.avtgelt.marmaroty.BuildConfig
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.Station
import com.avtgelt.marmaroty.data.automation.ActionType
import com.avtgelt.marmaroty.data.automation.AutomationChain
import com.avtgelt.marmaroty.data.automation.AutomationEvaluator
import com.avtgelt.marmaroty.data.automation.AutomationRepository
import com.avtgelt.marmaroty.data.automation.AutomationRule
import com.avtgelt.marmaroty.data.automation.AutomationStep
import com.avtgelt.marmaroty.data.automation.AutomationText
import com.avtgelt.marmaroty.data.automation.TripEvent
import com.avtgelt.marmaroty.data.automation.TripMoment
import com.avtgelt.marmaroty.ui.automation.AutomationBlocks
import com.avtgelt.marmaroty.util.VoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Runs the user's saved automations during a trip. JourneyService reports what happens
 * (location fixes, arrivals, wrong direction); each rule fires once when its triggers turn
 * true (AutomationEvaluator), and its actions run here. Local only: nothing about the trip
 * leaves the phone except what a web-request action the user wrote sends.
 */
class AutomationRunner(
    private val context: Context,
    private val voice: VoiceManager,
    /** Plays the full-screen arrival alarm now; [endTrip] also finishes the trip. */
    private val alarmNow: (endTrip: Boolean) -> Unit
) {
    private class RuleState(val rule: AutomationRule, var held: Boolean = false, var firedAt: Long = 0L)

    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var rules: List<RuleState> = emptyList()
    private var route: List<Station> = emptyList()
    private var running = false

    private var boarded = false
    private var boardingAnchor: Location? = null
    private var lastFix: Location? = null
    private var lastFixAt = 0L
    private var previousFix: Location? = null
    private var previousFixAt = 0L
    // Where the phone last moved more than STILL_RADIUS_M, and when
    private var stillAnchor: Location? = null
    private var stillSince = 0L
    private var startedAt = 0L
    /** The route index of the last stop reached (0 = still at the start). */
    private var reached = 0

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val pendingSpeech = mutableListOf<String>()

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            evaluate(TripEvent.None)
            handler.postDelayed(this, TICK_MS)
        }
    }

    /**
     * [alreadyBoarded]: a trip resumed after the system restarted the service. [endsInTransfer]:
     * this route is a leg the user's planned transfer continues; each leg runs the rules afresh.
     */
    fun start(route: List<Station>, alreadyBoarded: Boolean, endsInTransfer: Boolean = false) {
        stop()
        this.route = route
        val routeIds = route.map { it.id }
        val transferIds = route.filter { it.transferLines.isNotEmpty() }.map { it.id }.toSet()
        rules = AutomationRepository.getInstance(app).rules.value
            .filter { it.isEnabled }
            .mapNotNull { rule -> rule.steps?.let { rule to it } }
            .filter { (_, steps) ->
                AutomationChain.isComplete(steps) &&
                    steps.none { AutomationBlocks.isMissingSetting(it) } &&
                    AutomationEvaluator.canFireOn(steps, routeIds, transferIds, endsInTransfer)
            }
            .map { RuleState(it.first) }
        boarded = alreadyBoarded
        boardingAnchor = null
        lastFix = null
        previousFix = null
        stillAnchor = null
        startedAt = SystemClock.elapsedRealtime()
        reached = 0
        running = rules.isNotEmpty()
        debug("trip with ${rules.size} automation(s): ${rules.joinToString { it.rule.name }}")
        if (running) handler.postDelayed(tick, TICK_MS)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
        rules = emptyList()
    }

    fun onLocation(location: Location) {
        if (!running) return
        val now = SystemClock.elapsedRealtime()
        previousFix = lastFix
        previousFixAt = lastFixAt
        lastFix = location
        lastFixAt = now
        val anchor = stillAnchor
        if (anchor == null || anchor.distanceTo(location) > STILL_RADIUS_M) {
            stillAnchor = location
            stillSince = now
        }
        val start = route.firstOrNull()
        if (!boarded && start != null) {
            // Measured from the start station when the trip begins near it, else from where it
            // was started (a trip started at home would otherwise count as boarded at once)
            val from = boardingAnchor ?: (if (distance(location, start) <= START_AREA_M)
                Location("station").apply { latitude = start.lat; longitude = start.lon } else location
            ).also { boardingAnchor = it }
            if (from.distanceTo(location) > BOARDED_DISTANCE_M) {
                boarded = true
                evaluate(TripEvent.Boarded)
            }
        }
        evaluate(TripEvent.None)
    }

    /** [isFinal]: the journey's last stop; [plannedTransfer]: the end of a leg the next one continues. */
    fun onArrival(station: Station, isFinal: Boolean, plannedTransfer: Boolean = false) {
        if (!running) return
        val index = route.indexOfFirst { it.id == station.id }
        if (index <= 0) return
        if (!boarded) {
            // No fix left the start area (e.g. underground): reaching a stop proves it
            boarded = true
            evaluate(TripEvent.Boarded)
        }
        reached = index
        val cityChanged = AutomationEvaluator.provinceOf(station.id) != AutomationEvaluator.provinceOf(route[index - 1].id)
        evaluate(TripEvent.Arrived(station.id, index, isFinal, cityChanged, route.size - 1 - index, station.transferLines.isNotEmpty(), plannedTransfer))
    }

    fun onWrongDirection() {
        if (running) evaluate(TripEvent.WrongDirection)
    }

    private fun evaluate(event: TripEvent) {
        val moment = moment(event)
        val now = SystemClock.elapsedRealtime()
        // Copy: an action may end the trip, which clears the list
        for (state in rules.toList()) {
            val steps = state.rule.steps ?: continue
            val holds = AutomationEvaluator.triggersHold(steps, moment)
            // Without the event: what stays true afterwards. An event (an arrival) fires the rule
            // when it made the difference, even right after another event; a lasting condition
            // (distance, speed) fires once when it turns true. The guard stops a measured value
            // jittering across its line from firing again and again.
            val steady = if (event == TripEvent.None) holds else AutomationEvaluator.triggersHold(steps, moment.copy(event = TripEvent.None))
            val rising = holds && (!state.held || !steady)
            val jitter = steady && now - state.firedAt <= REFIRE_GUARD_MS
            if (rising && !jitter) {
                state.firedAt = now
                debug("fire '${state.rule.name}' on $event")
                AutomationEvaluator.actions(steps).forEach { runAction(state.rule, it) }
            }
            state.held = steady
        }
    }

    private fun moment(event: TripEvent): TripMoment {
        val now = SystemClock.elapsedRealtime()
        val fix = lastFix?.takeIf { now - lastFixAt < FIX_FRESH_MS }
        val final = route.lastOrNull()
        val speed = fix?.let {
            when {
                it.hasSpeed() && now - lastFixAt < SPEED_FRESH_MS -> it.speed * 3.6f
                previousFix != null && lastFixAt > previousFixAt ->
                    previousFix!!.distanceTo(it) / ((lastFixAt - previousFixAt) / 1000f) * 3.6f
                else -> null
            }
        }
        return TripMoment(
            event = event,
            distanceToFinalMeters = if (fix != null && final != null) distance(fix, final) else null,
            speedKmh = speed,
            stillForSeconds = fix?.let { (now - stillSince) / 1000 },
            clock = SimpleDateFormat("HH:mm", Locale.US).format(Date()),
            noFixForSeconds = (now - (if (lastFix != null) lastFixAt else startedAt)) / 1000
        )
    }

    // ------------------------------------------------------------------ actions

    private fun runAction(rule: AutomationRule, step: AutomationStep) {
        val p = step.params
        try {
            when (runCatching { ActionType.valueOf(step.type) }.getOrNull()) {
                ActionType.EARLY_ALARM_STOP -> alarmNow(true)
                ActionType.EXTRA_ALARM_CONTINUE -> alarmNow(false)
                ActionType.HTTP_WEBHOOK -> sendRequest(
                    p[AutomationBlocks.PARAM_URL].orEmpty(), p[AutomationBlocks.PARAM_METHOD].orEmpty(), fill(p[AutomationBlocks.PARAM_BODY].orEmpty())
                )
                ActionType.START_STOPWATCH -> stopwatch(rule)
                ActionType.START_TIMER -> p[AutomationBlocks.PARAM_VALUE]?.toIntOrNull()?.takeIf { it > 0 }?.let { timer(rule, it) }
                ActionType.CALL_NUMBER -> call(rule, p[AutomationBlocks.PARAM_PHONE].orEmpty(), p[AutomationBlocks.PARAM_NAME].orEmpty())
                ActionType.TTS_SPEAK -> when (p[AutomationBlocks.PARAM_MODE]) {
                    AutomationBlocks.MODE_TEXT -> speak(fill(p[AutomationBlocks.PARAM_TEXT].orEmpty()))
                    AutomationBlocks.MODE_LAST_STATION ->
                        route.lastOrNull()?.let { speak(app.getString(R.string.automa_run_last_station, it.name)) }
                    // Weather needs a forecast source the app doesn't have yet
                    else -> debug("skip: read-aloud mode ${p[AutomationBlocks.PARAM_MODE]} not supported yet")
                }
                ActionType.SHOW_NOTIFICATION -> showNotification(rule, fill(p[AutomationBlocks.PARAM_TEXT].orEmpty()))
                ActionType.PAUSE_MEDIA -> pauseMedia()
                ActionType.FLASHLIGHT -> blinkTorch()
                // Needs the calendar permission and a calendar to write to: not built yet
                ActionType.EDIT_CALENDAR, ActionType.MANAGE_SCREEN, null -> debug("skip: ${step.type} not supported yet")
            }
        } catch (e: Exception) {
            Log.w(TAG, "automation action ${step.type} failed", e)
        }
    }

    /** The trip values for "{kalan_durak}", "{istasyon}", … in the user's own text. */
    private fun fill(text: String): String {
        if ('{' !in text || route.isEmpty()) return text
        return AutomationText.fill(text, AutomationText.Values(
            stopsLeft = route.size - 1 - reached,
            station = route[reached.coerceIn(0, route.lastIndex)].name,
            destination = route.last().name,
            time = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        ))
    }

    private fun showNotification(rule: AutomationRule, text: String) {
        if (text.isBlank()) return
        notify(notificationId(rule, 0), builder()
            .setContentTitle(rule.name)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH))
    }

    /** The "pause" media key, as headphones send it: whatever app is playing pauses (no permission). */
    private fun pauseMedia() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
    }

    /**
     * The back camera's light on and off [TORCH_BLINKS] times (no permission needed for the torch).
     * Fails quietly when the camera is in use or the phone has no flash; always ends with it off.
     */
    private fun blinkTorch() {
        val cameras = app.getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.firstOrNull { cameraId ->
            val c = cameras.getCameraCharacteristics(cameraId)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return
        fun set(on: Boolean) = runCatching { cameras.setTorchMode(id, on) }
        repeat(TORCH_BLINKS) { i ->
            handler.postDelayed({ set(true) }, i * TORCH_STEP_MS * 2)
            handler.postDelayed({ set(false) }, i * TORCH_STEP_MS * 2 + TORCH_STEP_MS)
        }
    }

    /** The user's own request, as written in the editor. Cleartext http is refused by the platform. */
    private fun sendRequest(url: String, method: String, body: String) {
        val verb = method.uppercase(Locale.US).takeIf { it in METHODS } ?: return
        if (!url.startsWith("https://") && !url.startsWith("http://")) return
        io.launch {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = verb
                conn.connectTimeout = 10_000
                conn.readTimeout = 10_000
                conn.setRequestProperty("User-Agent", "Marmarotay/${BuildConfig.VERSION_NAME}")
                if (verb in BODY_METHODS) {
                    val trimmed = body.trim()
                    val type = if (trimmed.startsWith("{") || trimmed.startsWith("[")) "application/json" else "text/plain"
                    conn.setRequestProperty("Content-Type", "$type; charset=utf-8")
                    conn.doOutput = true
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                conn.disconnect()
                debug("web request $verb -> $code")
            } catch (e: Exception) {
                Log.w(TAG, "automation web request failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun stopwatch(rule: AutomationRule) {
        val now = System.currentTimeMillis()
        // The trip panel shows it as a card and can stop it
        AutomationClock.start(app, AutomationClock.Kind.STOPWATCH, now, 0L, rule.id, notificationId(rule, 1))
        notify(notificationId(rule, 1), builder()
            .setContentTitle(app.getString(R.string.automa_run_stopwatch, rule.name))
            .setUsesChronometer(true)
            .setWhen(now)
            .setShowWhen(true)
            .setSilent(true))
    }

    private fun timer(rule: AutomationRule, seconds: Int) {
        val now = System.currentTimeMillis()
        val endsAt = now + seconds * 1000L
        AutomationClock.start(app, AutomationClock.Kind.TIMER, now, endsAt, rule.id, notificationId(rule, 2))
        notify(notificationId(rule, 2), builder()
            .setContentTitle(app.getString(R.string.automa_run_timer, rule.name))
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(endsAt)
            .setShowWhen(true)
            .setTimeoutAfter(seconds * 1000L)
            .setSilent(true))
        // The "time's up" alert comes from AlarmManager, so it rings even after the trip ends
        val done = PendingIntent.getBroadcast(
            app, rule.id.hashCode(),
            Intent(app, AutomationTimerReceiver::class.java).putExtra(AutomationTimerReceiver.EXTRA_NAME, rule.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarms = app.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, done)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, done)
    }

    /**
     * Android blocks starting a call from the background, so the call goes through a
     * full-screen notification: with the screen off it calls at once, with the screen on it
     * shows a heads-up the user taps. Without the call permission it opens the dialer.
     */
    private fun call(rule: AutomationRule, phone: String, name: String) {
        if (phone.isBlank()) return
        val canCall = ContextCompat.checkSelfPermission(app, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(app, rule.id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        notify(notificationId(rule, 3), builder()
            .setContentTitle(app.getString(R.string.automa_run_call, rule.name, name.ifBlank { phone }))
            .setContentText(app.getString(R.string.automa_run_call_body))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(pending)
            .setFullScreenIntent(pending, true)
            .setAutoCancel(true))
    }

    /** After the station announcements, so the two never talk over each other. */
    private fun speak(text: String) {
        if (text.isBlank()) return
        voice.whenIdle {
            val engine = tts
            when {
                engine != null && ttsReady -> say(engine, text)
                engine != null -> pendingSpeech += text
                else -> {
                    pendingSpeech += text
                    tts = TextToSpeech(app) { status -> onTtsReady(status == TextToSpeech.SUCCESS) }
                }
            }
        }
    }

    private fun onTtsReady(ok: Boolean) {
        val engine = tts ?: return
        ttsReady = ok
        if (ok) {
            engine.language = Locale.getDefault()
            engine.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { handler.post { shutdownIfReleased() } }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { handler.post { shutdownIfReleased() } }
            })
            pendingSpeech.forEach { say(engine, it) }
        }
        pendingSpeech.clear()
        shutdownIfReleased()
    }

    private fun say(engine: TextToSpeech, text: String) {
        engine.speak(text, TextToSpeech.QUEUE_ADD, null, "automation-${SystemClock.elapsedRealtime()}")
    }

    private var released = false

    /** Frees the speech engine once it has said everything (the service may already be gone). */
    fun release() {
        stop()
        released = true
        shutdownIfReleased()
    }

    private fun shutdownIfReleased() {
        val engine = tts ?: return
        // Still starting up with something to say, or still talking: wait for onDone
        if (!released || (!ttsReady && pendingSpeech.isNotEmpty()) || engine.isSpeaking) return
        engine.shutdown()
        tts = null
        ttsReady = false
    }

    /** Notification ids per rule and kind, clear of JourneyService's own (1–5). */
    private fun notificationId(rule: AutomationRule, kind: Int) = 10_000 + (rule.id.hashCode() and 0xFFFF) * 4 + kind

    private fun builder() = NotificationCompat.Builder(app, ensureChannel(app))
        .setSmallIcon(R.drawable.ic_train)
        .setAutoCancel(true)

    private fun notify(id: Int, builder: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        app.getSystemService(NotificationManager::class.java).notify(id, builder.build())
    }

    private fun distance(location: Location, station: Station): Float {
        val out = FloatArray(1)
        Location.distanceBetween(location.latitude, location.longitude, station.lat, station.lon, out)
        return out[0]
    }

    private fun debug(message: String) {
        // Info level: some phones (the user's Infinix) drop debug logs
        if (BuildConfig.DEBUG) Log.i(TAG, message)
    }

    companion object {
        private const val TAG = "Automations"
        const val CHANNEL_ID = "automations_channel"
        private const val TICK_MS = 15_000L
        private const val REFIRE_GUARD_MS = 30_000L
        private const val FIX_FRESH_MS = 30_000L
        private const val SPEED_FRESH_MS = 10_000L
        private const val STILL_RADIUS_M = 30f
        private const val BOARDED_DISTANCE_M = 300f
        private const val START_AREA_M = 500f
        private const val TORCH_BLINKS = 5
        private const val TORCH_STEP_MS = 300L
        private val METHODS = setOf("GET", "POST", "PUT", "PATCH", "DELETE")
        private val BODY_METHODS = setOf("POST", "PUT", "PATCH")

        fun ensureChannel(context: Context): String {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    manager.createNotificationChannel(NotificationChannel(
                        CHANNEL_ID, context.getString(R.string.automa_run_channel), NotificationManager.IMPORTANCE_HIGH
                    ))
                }
            }
            return CHANNEL_ID
        }
    }
}
