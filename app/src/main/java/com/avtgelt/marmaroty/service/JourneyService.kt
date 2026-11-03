package com.avtgelt.marmaroty.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.avtgelt.marmaroty.BuildConfig
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.FamilyRepository
import com.avtgelt.marmaroty.data.Station
import com.avtgelt.marmaroty.data.StationChimeStore
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.avtgelt.marmaroty.data.local.JourneyLog
import com.avtgelt.marmaroty.util.VoiceManager
import com.avtgelt.marmaroty.util.FallDetector
import com.avtgelt.marmaroty.ui.emergency.FallAlertActivity
import com.google.android.gms.location.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.avtgelt.marmaroty.ui.alarm.AlarmActivity
import com.avtgelt.marmaroty.data.sync.CloudSync

class JourneyService : Service(), SharedPreferences.OnSharedPreferenceChangeListener {

    companion object {
        const val ACTION_JOURNEY_UPDATE = "com.avtgelt.marmaroty.ACTION_JOURNEY_UPDATE"
        const val ACTION_GEOFENCE_TRIGGERED = "com.avtgelt.marmaroty.ACTION_GEOFENCE_TRIGGERED"
        const val ACTION_START_ROUTE_TRACKING = "com.avtgelt.marmaroty.ACTION_START_ROUTE_TRACKING"
        const val EXTRA_GEOFENCE_ID = "geofence_id"

        const val EXTRA_CURRENT_STATION = "extra_current_station"
        const val EXTRA_NEXT_STATION = "extra_next_station"
        const val EXTRA_REMAINING_DISTANCE = "extra_remaining_distance"
        const val EXTRA_IS_ARRIVED = "extra_is_arrived"
        /** True from a wrong-direction alert until the train heads to the next station again. */
        const val EXTRA_WRONG_DIRECTION = "extra_wrong_direction"

        const val CHANNEL_ID = "journey_channel"
        // Since the journey chimes, only the fall alert uses this (sounding) channel
        const val CHANNEL_ALERTS_ID = "journey_alerts_channel"
        // Stop, wrong-direction, resync and arrival notifications: silent, because the chimes
        // play through the VoiceManager queue instead (a channel's sound can't be changed later)
        const val CHANNEL_STOP_ALERTS_ID = "journey_stop_alerts_channel"
        const val NOTIFICATION_ID = 1
        const val FALL_ALERT_NOTIFICATION_ID = 5
        private const val FALL_ALERT_TIMEOUT_MS = 10 * 60 * 1000L
        // Debug builds only (see testReceiver)
        private const val ACTION_TEST_ARRIVAL_ALARM = "com.avtgelt.marmaroty.ACTION_TEST_ARRIVAL_ALARM"
        private const val ACTION_TEST_TRIP_UI = "com.avtgelt.marmaroty.ACTION_TEST_TRIP_UI"
        private const val ACTION_TEST_ARRIVE = "com.avtgelt.marmaroty.ACTION_TEST_ARRIVE"
        // Longest wait for the final announcement before the service stops anyway
        private const val FINAL_ANNOUNCEMENT_TIMEOUT_MS = 20_000L

        const val EXTRA_START_STATION = "start_station"
        const val EXTRA_TARGET_STATION = "target_station"
        /**
         * Planned transfers ("Aktarma ekle"): the legs after the first, each "lineId\tstart\ttarget".
         * A leg's start is where the one before it ends.
         */
        const val EXTRA_NEXT_LEGS = "extra_next_legs"
        /** From AlarmActivity: the alarm at a planned transfer was dismissed, start the next leg. */
        const val ACTION_NEXT_LEG = "com.avtgelt.marmaroty.ACTION_NEXT_LEG"
        /** On ACTION_JOURNEY_UPDATE: a new leg started; the trip panel reloads the route. */
        const val EXTRA_LEG_CHANGED = "extra_leg_changed"
        /** On ACTION_JOURNEY_UPDATE: the trip is over; the trip panel closes. */
        const val EXTRA_TRIP_ENDED = "extra_trip_ended"
        /** The stop / arrival alert (the alarm one is ongoing): AlarmActivity clears it when dismissed. */
        const val STOP_ALERT_NOTIFICATION_ID = 2
        private const val KEY_NEXT_LEGS = "next_legs"
        private const val KEY_BETWEEN_LEGS = "between_legs"

        /** True while a leg has ended at a planned transfer and the next one waits for the alarm. */
        fun isBetweenLegs(context: Context): Boolean =
            context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_BETWEEN_LEGS, false)

        const val DEFAULT_ARRIVAL_RADIUS_METERS = 200f

        private const val STATE_PREFS = "journey_state"
        private const val KEY_STOPPED_BY_USER = "stopped_by_user"

        /**
         * Ends the trip for good. A plain stopService() keeps the saved state (onDestroy
         * saves it so a trip the system killed can resume), which let a trip the user had
         * stopped come back later via START_STICKY or a pending geofence. The flag makes
         * onDestroy clear the state and remove the geofences instead; it also covers the
         * case where the service is no longer running.
         */
        fun stopByUser(context: Context) {
            context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE).edit()
                .clear()
                .putBoolean(KEY_STOPPED_BY_USER, true)
                .apply()
            context.stopService(Intent(context, JourneyService::class.java))
        }
    }

    // Set when the final destination is reached, so onDestroy doesn't save the finished trip again
    private var tripEnded = false

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var geofencingClient: GeofencingClient
    private lateinit var locationCallback: LocationCallback

    // Aile Takibi station sharing - explicit opt-in, checked locally (no
    // network call in this hot path) before ever pushing a station update.
    private val familyRepository by lazy { FamilyRepository(this) }
    private val stationChimes by lazy { StationChimeStore(this) }
    // The user's automations; created on first use, after onCreate has made the VoiceManager
    private val automations by lazy { AutomationRunner(this, voiceManager) { endTrip -> automationAlarm(endTrip) } }
    private var automationsStarted = false

    private var activeRoute: List<Station> = emptyList()
    private var targetStations: List<String> = emptyList()
    private var nextStationIndex: Int = 0
    private var currentStationName: String = "Bilinmiyor"
    private var journeyStartTime: Long = 0L
    private var currentLineId: String? = null
    /** The legs still to come after this one (EXTRA_NEXT_LEGS format). */
    private var nextLegs: List<String> = emptyList()
    /** This leg ended at a planned transfer; the next starts on ACTION_NEXT_LEG. */
    private var betweenLegs = false

    private var arrivalRadius = DEFAULT_ARRIVAL_RADIUS_METERS

    // Resync and Directionality state
    private var lastLocationTime: Long = 0L
    private var isSignalLost: Boolean = false
    private var lastDistToNext: Float = Float.MAX_VALUE
    private var lastDistToPrev: Float = Float.MAX_VALUE
    private var minDistToNext: Float = Float.MAX_VALUE
    private var wrongDirectionCount: Int = 0
    // Shown by the trip panel (red card); the alert notification alone was invisible there
    private var isWrongDirection: Boolean = false

    private val testReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "com.avtgelt.marmaroty.ACTION_TEST_FALL") {
                fallDetector?.simulateFall()
            }
            // Opens the arrival alarm without arriving, to check its sound (extra: "sound",
            // an ArrivalAlarmSound.prefValue). Shown only, nothing is sent anywhere.
            // Shows the trip panel a pretend update (extras: "skip" stations ahead, "wrong"
            // direction) to check its motion. Display only: no announcement, notification or
            // state change; the next real location update shows the real state again.
            if (intent?.action == ACTION_TEST_TRIP_UI) {
                val target = activeRoute.getOrNull(nextStationIndex + intent.getIntExtra("skip", 0)) ?: return
                sendBroadcast(Intent(ACTION_JOURNEY_UPDATE).apply {
                    putExtra(EXTRA_CURRENT_STATION, currentStationName)
                    putExtra(EXTRA_NEXT_STATION, target.name)
                    putExtra(EXTRA_REMAINING_DISTANCE, 1200f)
                    putExtra(EXTRA_IS_ARRIVED, false)
                    putExtra(EXTRA_WRONG_DIRECTION, intent.getBooleanExtra("wrong", false))
                    setPackage(packageName)
                })
            }
            // A real arrival at the running trip's next station, as if the train had pulled in:
            // announcement, notification, saved state and the station chime unlock/seen mark.
            // For testing without riding (adb shell am broadcast -a ...ACTION_TEST_ARRIVE).
            if (intent?.action == ACTION_TEST_ARRIVE) {
                activeRoute.getOrNull(nextStationIndex)?.let { handleArrival(it) }
            }
            if (intent?.action == ACTION_TEST_ARRIVAL_ALARM) {
                startActivity(Intent(this@JourneyService, AlarmActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("station_name", "Test")
                    putExtra(AlarmActivity.EXTRA_DEBUG_SOUND, intent.getStringExtra("sound"))
                })
            }
        }
    }
    private var isTestReceiverRegistered = false

    private lateinit var voiceManager: VoiceManager
    private var fallDetector: FallDetector? = null

    private val geofencePendingIntent: PendingIntent by lazy {
        val intent = Intent(this, GeofenceBroadcastReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        PendingIntent.getBroadcast(this, 0, intent, flags)
    }

    override fun onCreate() {
        super.onCreate()

        voiceManager = VoiceManager(this)

        fallDetector = FallDetector(this)
        fallDetector?.start {
            val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
            if (prefs.getBoolean("emergency_enabled", false)) {
                launchFallAlert()
            }
        }

        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        arrivalRadius = prefs.getInt("pref_alarm_distance", 200).toFloat()
        prefs.registerOnSharedPreferenceChangeListener(this)

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        geofencingClient = LocationServices.getGeofencingClient(this)
        createNotificationChannel()

        // Debug-only: this receiver has to be exported so `adb shell am broadcast`
        // can reach it. Requiring DUMP (held by the adb shell, not grantable to normal
        // apps) stops other installed apps from sending it, e.g. faking a fall that fires
        // a real IMDAT alert (112 call + push to every emergency contact).
        // Never register it in release builds.
        if (BuildConfig.DEBUG) {
            val filter = IntentFilter("com.avtgelt.marmaroty.ACTION_TEST_FALL").apply {
                addAction(ACTION_TEST_ARRIVAL_ALARM)
                addAction(ACTION_TEST_TRIP_UI)
                addAction(ACTION_TEST_ARRIVE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(testReceiver, filter, Manifest.permission.DUMP, null, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(testReceiver, filter, Manifest.permission.DUMP, null)
            }
            isTestReceiverRegistered = true
        }

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.lastLocation?.let { location ->
                    processLocation(location)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, createNotification(getString(R.string.notif_journey_ongoing), "..."))

        if (activeRoute.isEmpty()) {
            restoreState()
        }

        if (intent?.action == ACTION_NEXT_LEG) {
            if (betweenLegs) startNextLeg()
            if (activeRoute.isEmpty()) {
                stopServiceInternal()
                return START_NOT_STICKY
            }
            return START_STICKY
        }

        if (intent?.action == ACTION_GEOFENCE_TRIGGERED) {
            val geofenceId = intent.getStringExtra(EXTRA_GEOFENCE_ID)
            if (geofenceId != null) {
                val station = activeRoute.find { it.id == geofenceId }
                if (station != null && nextStationIndex < activeRoute.size && activeRoute[nextStationIndex].id == geofenceId) {
                    handleArrival(station)
                }
            }
            if (activeRoute.isEmpty()) {
                // A geofence left over from a trip that already ended: nothing to track,
                // don't keep an empty "ongoing trip" notification around
                stopServiceInternal()
                return START_NOT_STICKY
            }
            resumeAutomations()
            if (!betweenLegs) startLocationUpdates()
            return START_STICKY
        }

        val startName = intent?.getStringExtra(EXTRA_START_STATION)
        val targetNames = intent?.getStringArrayExtra(EXTRA_TARGET_STATION)?.toList() ?: emptyList()
        val lineId = intent?.getStringExtra("EXTRA_LINE_ID")

        if (startName != null && targetNames.isNotEmpty()) {
            nextLegs = intent.getStringArrayExtra(EXTRA_NEXT_LEGS)?.toList().orEmpty()
            betweenLegs = false
            if (!startRoute(startName, targetNames, lineId)) stopServiceInternal()
        } else if (activeRoute.isNotEmpty() && betweenLegs) {
            // Restarted while the transfer alarm waits: nothing to track until it's dismissed
            updateNotificationContent(getString(R.string.notif_journey_ongoing), getString(R.string.notif_route, activeRoute.first().name, activeRoute.last().name))
        } else if (activeRoute.isNotEmpty()) {
            val targetStation = activeRoute.getOrNull(nextStationIndex)
            sendUpdateBroadcast(targetStation?.name ?: "", 0f, false)
            resumeAutomations()
            startLocationUpdates()
            updateNotificationContent(getString(R.string.notif_journey_ongoing), getString(R.string.notif_route, activeRoute.first().name, activeRoute.last().name))
        } else {
            stopServiceInternal()
        }

        return START_STICKY
    }

    /**
     * Starts tracking one route on one line (a new trip, or the next leg after a planned
     * transfer). False when the line or a station can't be found.
     */
    private fun startRoute(startName: String, targetNames: List<String>, lineId: String?): Boolean {
        // A new trip: forget an earlier user stop
        tripEnded = false
        getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit().remove(KEY_STOPPED_BY_USER).apply()
        targetStations = targetNames
        val line = if (lineId != null) AppData.getLineById(lineId) else AppData.findLineByStopNames(startName, targetNames.first())

        if (line != null) {
            currentLineId = line.id
            val allStops = line.stops.map { stop ->
                Station(stop.id, stop.name, stop.order, stop.lat, stop.lon, stop.isUnderground, stop.transferLines)
            }

            val startIndex = allStops.indexOfFirst { it.name.equals(startName.trim(), ignoreCase = true) }
            val lastTargetName = targetNames.last()
            val endIndex = allStops.indexOfFirst { it.name.equals(lastTargetName.trim(), ignoreCase = true) }

            if (startIndex != -1 && endIndex != -1) {
                activeRoute = if (startIndex < endIndex) allStops.subList(startIndex, endIndex + 1) else allStops.subList(endIndex, startIndex + 1).reversed()
                
                if (activeRoute.isNotEmpty()) {
                    currentStationName = activeRoute[0].name
                    nextStationIndex = 1
                    journeyStartTime = System.currentTimeMillis()
                    
                    // Initialize resync state
                    lastLocationTime = System.currentTimeMillis()
                    isSignalLost = false
                    lastDistToNext = Float.MAX_VALUE
                    lastDistToPrev = Float.MAX_VALUE
                    minDistToNext = Float.MAX_VALUE
                    wrongDirectionCount = 0
                    isWrongDirection = false
                    
                    saveState()

                    voiceManager.playStart(currentLineId)
                    if (nextStationIndex < activeRoute.size) {
                        val nextStation = activeRoute[nextStationIndex]
                        voiceManager.playNextStation(nextStation.id, currentLineId, nextStation.order, nextStation.name)
                        setGeofenceForStation(nextStation)
                    }

                    automations.start(activeRoute, alreadyBoarded = false, endsInTransfer = nextLegs.isNotEmpty())
                    automationsStarted = true
                    startLocationUpdates()
                    updateNotificationContent(getString(R.string.notif_journey_started), getString(R.string.notif_route, startName, targetNames.last()))
                    return true
                }
            }
        }
        return false
    }

    private fun stopServiceInternal() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun setGeofenceForStation(station: Station) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        geofencingClient.removeGeofences(geofencePendingIntent).addOnCompleteListener {
            val geofenceRadius = if (station.isUnderground) (if (arrivalRadius < 400f) 500f else arrivalRadius * 2f) else arrivalRadius
            val geofence = Geofence.Builder()
                .setRequestId(station.id)
                .setCircularRegion(station.lat, station.lon, geofenceRadius)
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                .build()

            val geofencingRequest = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofence(geofence).build()

            geofencingClient.addGeofences(geofencingRequest, geofencePendingIntent)
        }
    }

    private fun processLocation(location: Location) {
        if (tripEnded || activeRoute.isEmpty() || nextStationIndex >= activeRoute.size) return
        automations.onLocation(location)
        // An automation ("Alarmı erkenden çal") may have ended the trip just now
        if (tripEnded) return

        val currentTime = System.currentTimeMillis()
        val timeDelta = if (lastLocationTime == 0L) 0L else currentTime - lastLocationTime
        
        // 1. Signal Loss Detection (30 seconds gap)
        if (timeDelta > 30000L) {
            isSignalLost = true
        }
        lastLocationTime = currentTime

        // 2. Robust Resync Logic
        if (isSignalLost && location.accuracy < 100f) {
            var closestStation: Station? = null
            var minDist = Float.MAX_VALUE
            var closestIndex = -1

            for (i in activeRoute.indices) {
                val station = activeRoute[i]
                val results = FloatArray(1)
                Location.distanceBetween(location.latitude, location.longitude, station.lat, station.lon, results)
                if (results[0] < minDist) {
                    minDist = results[0]
                    closestStation = station
                    closestIndex = i
                }
            }

            if (closestStation != null && minDist < 500f) {
                // If we found a station within 500m, resync to it
                nextStationIndex = closestIndex
                isSignalLost = false
                lastDistToNext = Float.MAX_VALUE
                lastDistToPrev = Float.MAX_VALUE
                minDistToNext = Float.MAX_VALUE
                wrongDirectionCount = 0
                isWrongDirection = false

                handleArrival(closestStation)
                
                // Show a resync notification
                val manager = getSystemService(NotificationManager::class.java)
                manager.notify(3, createAlertNotification(
                    getString(R.string.notif_arrived_inter_title),
                    getString(R.string.notif_resync_body, closestStation.name)
                ))
                return
            }
        }

        val targetStation = activeRoute[nextStationIndex]
        val prevStation = activeRoute[Math.max(0, nextStationIndex - 1)]
        
        val resultsNext = FloatArray(1)
        Location.distanceBetween(location.latitude, location.longitude, targetStation.lat, targetStation.lon, resultsNext)
        val distanceToNext = resultsNext[0]

        val resultsPrev = FloatArray(1)
        Location.distanceBetween(location.latitude, location.longitude, prevStation.lat, prevStation.lon, resultsPrev)
        val distanceToPrev = resultsPrev[0]

        // 3. Directionality Check
        if (minDistToNext == Float.MAX_VALUE) {
            minDistToNext = distanceToNext
        }

        if (!isSignalLost) {
            if (distanceToNext < minDistToNext) {
                minDistToNext = distanceToNext
                // Getting closer to the next station again: direction is fine
                isWrongDirection = false
            } else if (distanceToNext > minDistToNext + 600f) {
                triggerWrongDirectionAlert()
                // Reset minDist to current distance to avoid spamming alerts every second
                // It will trigger again if the user moves another 600m away
                minDistToNext = distanceToNext
            }
        }

        lastDistToNext = distanceToNext
        lastDistToPrev = distanceToPrev

        sendUpdateBroadcast(targetStation.name, distanceToNext, false)
        updateNotificationContent(getString(R.string.notif_next_station, targetStation.name), getString(R.string.notif_distance, distanceToNext.toInt()))

        val checkRadius = if (targetStation.isUnderground) (if (arrivalRadius < 400f) 500f else arrivalRadius * 2f) else arrivalRadius
        if (distanceToNext <= checkRadius) handleArrival(targetStation)
    }

    private fun triggerWrongDirectionAlert() {
        isWrongDirection = true
        voiceManager.playWarning()
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(4, createAlertNotification(
            getString(R.string.notif_wrong_direction_title),
            getString(R.string.notif_wrong_direction_body)
        ))
        automations.onWrongDirection()
    }

    private fun handleArrival(station: Station) {
        if (tripEnded || betweenLegs) return
        if (currentStationName == station.name && nextStationIndex > 0 && activeRoute[nextStationIndex-1].name == station.name) return
        
        currentStationName = station.name
        pushStationToFamilyIfSharing(station.name)
        val isTarget = targetStations.any { it.equals(station.name, ignoreCase = true) }
        val isFinalDestination = station.name.equals(targetStations.lastOrNull(), ignoreCase = true)
        // The end of this leg, with a planned transfer to the next one
        val transferHere = isFinalDestination && nextLegs.isNotEmpty()

        // Station chimes: getting off at a station unlocks its chime, passing it marks it seen.
        // Recorded here, before the announcement, so it counts even with announcements off.
        if (currentLineId == StationChimeStore.LINE_ID) {
            if (isFinalDestination) stationChimes.unlock(station.id) else stationChimes.markSeen(station.id)
        }

        voiceManager.playArrival(station.id, currentLineId, station.order, isFinalDestination, station.name)

        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        if (isTarget) {
            triggerArrivalAlert(station, prefs.getBoolean("pref_alarm_mode", true))
        } else if (prefs.getBoolean("pref_intermediate_notify", true)) {
            val manager = getSystemService(NotificationManager::class.java)

            val lastTargetName = targetStations.lastOrNull()
            val targetIndex = if (lastTargetName != null) activeRoute.indexOfFirst { it.name.equals(lastTargetName, ignoreCase = true) } else -1
            val remainingStops = if (targetIndex != -1) targetIndex - nextStationIndex else -1

            val bodyText = if (remainingStops > 0) {
                getString(R.string.notif_arrived_inter_body_with_remaining, station.name, remainingStops)
            } else {
                getString(R.string.notif_arrived_inter_body, station.name)
            }
            manager.notify(STOP_ALERT_NOTIFICATION_ID, createAlertNotification(getString(R.string.notif_arrived_inter_title), bodyText))
        }

        sendUpdateBroadcast(station.name, 0f, true)
        nextStationIndex++
        
        // Reset direction tracking for the new station pair
        lastDistToNext = Float.MAX_VALUE
        lastDistToPrev = Float.MAX_VALUE
        minDistToNext = Float.MAX_VALUE
        wrongDirectionCount = 0
        isWrongDirection = false

        saveState()

        // Automations see the arrival before the trip moves on ("İnerken" needs the final stop),
        // and one of them may end the trip here ("Alarmı erkenden çal")
        automations.onArrival(station, isFinal = isFinalDestination && !transferHere, plannedTransfer = transferHere)
        if (tripEnded) return

        if (nextStationIndex < activeRoute.size && !isFinalDestination) {
             val nextStation = activeRoute[nextStationIndex]
             voiceManager.playNextStation(nextStation.id, currentLineId, nextStation.order, nextStation.name)
             setGeofenceForStation(nextStation)
        } else if (isFinalDestination || nextStationIndex >= activeRoute.size) {
             // The end chime, unless the full-screen alarm (with its own looping chime) takes over
             if (transferHere) endLeg(alarmMode = prefs.getBoolean("pref_alarm_mode", true))
             else finishTrip(playEndChime = !prefs.getBoolean("pref_alarm_mode", true))
        }
    }

    private fun finishTrip(playEndChime: Boolean) {
        if (tripEnded) return
        automations.stop()
        saveJourneyToHistory(System.currentTimeMillis())
        geofencingClient.removeGeofences(geofencePendingIntent)
        tripEnded = true
        clearState()
        sendBroadcast(Intent(ACTION_JOURNEY_UPDATE).putExtra(EXTRA_TRIP_ENDED, true).setPackage(packageName))
        stopLocationUpdates()
        if (playEndChime) voiceManager.playTripEnd()
        // Stopping right away released the queue, cutting the final announcement after a
        // few ms. Wait for it to finish; the timeout covers a player that never reports
        // back. tripEnded is false again if a new trip has started in the meantime.
        var stopped = false
        val stopOnce = {
            if (!stopped && tripEnded) {
                stopped = true
                stopServiceInternal()
            }
        }
        voiceManager.whenIdle(stopOnce)
        Handler(Looper.getMainLooper()).postDelayed(stopOnce, FINAL_ANNOUNCEMENT_TIMEOUT_MS)
    }

    /**
     * A leg ended at a planned transfer: the arrival alarm rang (time to get off). Tracking pauses;
     * the next leg starts when the alarm is dismissed (AlarmActivity sends ACTION_NEXT_LEG), or at
     * once when the full-screen alarm is off. The leg goes to the history like a trip.
     */
    private fun endLeg(alarmMode: Boolean) {
        automations.stop()
        saveJourneyToHistory(System.currentTimeMillis())
        geofencingClient.removeGeofences(geofencePendingIntent)
        stopLocationUpdates()
        betweenLegs = true
        saveState()
        if (!alarmMode) startNextLeg()
    }

    private fun startNextLeg() {
        val leg = nextLegs.firstOrNull()?.split('\t')
        betweenLegs = false
        if (leg == null || leg.size < 3) {
            finishTrip(playEndChime = false)
            return
        }
        nextLegs = nextLegs.drop(1)
        if (!startRoute(leg[1], listOf(leg[2]), leg[0])) {
            finishTrip(playEndChime = false)
            return
        }
        sendUpdateBroadcast(activeRoute.getOrNull(nextStationIndex)?.name ?: "", -1f, false, legChanged = true)
    }

    /** "Alarmı erkenden çal" / "Fazladan alarm çal": the full arrival alarm at the last stop passed. */
    private fun automationAlarm(endTrip: Boolean) {
        val station = activeRoute.getOrNull(nextStationIndex - 1) ?: activeRoute.firstOrNull() ?: return
        triggerArrivalAlert(station, alarmMode = true)
        if (endTrip) finishTrip(playEndChime = false)
    }

    /** A trip the system restarted: the automations pick up where it is (no second "Bindiğimde"). */
    private fun resumeAutomations() {
        if (automationsStarted || activeRoute.isEmpty() || betweenLegs) return
        automations.start(activeRoute, alreadyBoarded = nextStationIndex > 1, endsInTransfer = nextLegs.isNotEmpty())
        automationsStarted = true
    }

    /**
     * Pushes the current station to the backend for Aile Takibi, but only if
     * the user has explicitly turned station sharing on (isStationSharingEnabledLocal
     * defaults closed, so a user who's never touched the toggle - or isn't
     * even in a family - never triggers a network call here at all).
     */
    private fun pushStationToFamilyIfSharing(stationName: String) {
        if (!familyRepository.isStationSharingEnabledLocal()) return
        CoroutineScope(Dispatchers.IO).launch {
            familyRepository.pushCurrentStation(stationName, currentLineId)
        }
    }

    private fun triggerArrivalAlert(station: Station, alarmMode: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        if (alarmMode) {
            val alarmIntent = Intent(this, AlarmActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("station_name", station.name)
            }
            val pendingIntent = PendingIntent.getActivity(this, 100, alarmIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            
            // Silent channel: AlarmActivity plays the looping arrival chime
            val builder = NotificationCompat.Builder(this, CHANNEL_STOP_ALERTS_ID)
                .setContentTitle(getString(R.string.notif_alight_title))
                .setContentText(getString(R.string.notif_target_reached_body, station.name))
                .setSmallIcon(R.drawable.ic_train)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setDefaults(Notification.DEFAULT_VIBRATE or Notification.DEFAULT_LIGHTS)
                .setFullScreenIntent(pendingIntent, true)
                .setAutoCancel(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setOngoing(true)
            }

            manager.notify(STOP_ALERT_NOTIFICATION_ID, builder.build())
            
            try {
                startActivity(alarmIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        } else {
            manager.notify(STOP_ALERT_NOTIFICATION_ID, createAlertNotification(getString(R.string.notif_target_reached_title), getString(R.string.notif_target_reached_body, station.name)))
        }
    }

    /**
     * A bare startActivity() from this service is blocked on Android 10+ while
     * the app is in the background (phone in a pocket, screen off), which is
     * exactly when a fall happens. Post a full-screen-intent notification like
     * triggerArrivalAlert() does, so the system brings FallAlertActivity up over
     * the lock screen; the direct start is still tried for the foreground case.
     * FallAlertActivity cancels this notification when it closes.
     */
    private fun launchFallAlert() {
        val alertIntent = Intent(this, FallAlertActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingIntent = PendingIntent.getActivity(this, 101, alertIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(this, CHANNEL_ALERTS_ID)
            .setContentTitle(getString(R.string.fall_alert_detected))
            .setContentText(getString(R.string.fall_alert_warning_desc))
            .setSmallIcon(R.drawable.ic_train)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(pendingIntent, true)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            // If the system refuses the full-screen launch (Android 14+ without the
            // permission), don't leave a tap-to-start-a-112-countdown sitting around
            // for hours - expire it after the window where it could still matter.
            .setTimeoutAfter(FALL_ALERT_TIMEOUT_MS)
            .build()
        getSystemService(NotificationManager::class.java).notify(FALL_ALERT_NOTIFICATION_ID, notification)

        try {
            startActivity(alertIntent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun saveJourneyToHistory(endTime: Long) {
        if (activeRoute.isEmpty()) return
        val startStation = activeRoute.first().name
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppDatabase.getDatabase(applicationContext).journeyDao().insertJourney(
                    JourneyLog(
                        startStation = startStation,
                        targetStation = targetStations.joinToString(", "),
                        startTime = journeyStartTime,
                        endTime = endTime,
                        status = "COMPLETED",
                        lineId = currentLineId,
                        cityId = AppData.getCityIdByLineId(currentLineId)
                    )
                )
                CloudSync.requestSync(applicationContext)
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    private fun createAlertNotification(title: String, content: String): Notification {
        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        val builder = NotificationCompat.Builder(this, CHANNEL_STOP_ALERTS_ID)
            .setContentTitle(title).setContentText(content).setSmallIcon(R.drawable.ic_train)
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM).setAutoCancel(true)
        if (prefs.getBoolean("pref_vibration", true)) builder.setVibrate(longArrayOf(0, 500, 200, 500))
        // No notification sound: the journey chimes play through VoiceManager
        return builder.build()
    }

    private fun sendUpdateBroadcast(nextStationName: String, distance: Float, isArrived: Boolean, legChanged: Boolean = false) {
        sendBroadcast(Intent(ACTION_JOURNEY_UPDATE).apply {
            if (legChanged) putExtra(EXTRA_LEG_CHANGED, true)
            putExtra(EXTRA_CURRENT_STATION, currentStationName)
            putExtra(EXTRA_NEXT_STATION, nextStationName)
            putExtra(EXTRA_REMAINING_DISTANCE, distance)
            putExtra(EXTRA_IS_ARRIVED, isArrived)
            putExtra(EXTRA_WRONG_DIRECTION, isWrongDirection)
            setPackage(packageName)
        })
    }

    private fun startLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000).setMinUpdateIntervalMillis(2000).build()
        fusedLocationClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
    }

    private fun stopLocationUpdates() { fusedLocationClient.removeLocationUpdates(locationCallback) }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Yolculuk Takibi", NotificationManager.IMPORTANCE_LOW))
            // Same id as before, so re-creating it only renames it
            val alertChannel = NotificationChannel(CHANNEL_ALERTS_ID, "Acil Durum Uyarıları", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(alertChannel)
            val stopChannel = NotificationChannel(CHANNEL_STOP_ALERTS_ID, "Durak Bildirimleri", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(stopChannel)
        }
    }

    private fun createNotification(title: String, content: String): Notification {
        val intent = Intent(this, com.avtgelt.marmaroty.ui.journey.JourneyTrackingActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title).setContentText(content).setSmallIcon(R.drawable.ic_train)
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(pendingIntent).build()
    }

    private fun updateNotificationContent(title: String, content: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, createNotification(title, content))
    }

    private fun saveState() {
        if (activeRoute.isEmpty()) return
        getSharedPreferences("journey_state", MODE_PRIVATE).edit()
            .putString("start_station", activeRoute.first().name)
            .putString("target_stations", targetStations.joinToString(","))
            .putInt("next_index", nextStationIndex).putString("current_station", currentStationName)
            .putLong("journey_start_time", journeyStartTime).putString("line_id", currentLineId)
            .putString(KEY_NEXT_LEGS, nextLegs.joinToString("\n")).putBoolean(KEY_BETWEEN_LEGS, betweenLegs).apply()
    }

    private fun clearState() { getSharedPreferences("journey_state", MODE_PRIVATE).edit().clear().apply() }

    private fun restoreState(): Boolean {
        val prefs = getSharedPreferences("journey_state", MODE_PRIVATE)
        val startName = prefs.getString("start_station", null) ?: return false
        val targetNamesStr = prefs.getString("target_stations", null) ?: return false
        targetStations = targetNamesStr.split(",")
        nextLegs = prefs.getString(KEY_NEXT_LEGS, null).orEmpty().split("\n").filter { it.isNotBlank() }
        betweenLegs = prefs.getBoolean(KEY_BETWEEN_LEGS, false)
        val lineId = prefs.getString("line_id", null)
        val line = AppData.getLineById(lineId) ?: AppData.findLineByStopNames(startName, targetStations.first()) ?: return false

        currentLineId = line.id
        val allStops = line.stops.map { Station(it.id, it.name, it.order, it.lat, it.lon, it.isUnderground, it.transferLines) }
        val startIndex = allStops.indexOfFirst { it.name.equals(startName, ignoreCase = true) }
        val lastTargetName = targetStations.last()
        val endIndex = allStops.indexOfFirst { it.name.equals(lastTargetName, ignoreCase = true) }

        if (startIndex != -1 && endIndex != -1) {
            activeRoute = if (startIndex < endIndex) allStops.subList(startIndex, endIndex + 1) else allStops.subList(endIndex, startIndex + 1).reversed()
            nextStationIndex = prefs.getInt("next_index", 0)
            currentStationName = prefs.getString("current_station", "Bilinmiyor") ?: "Bilinmiyor"
            journeyStartTime = prefs.getLong("journey_start_time", System.currentTimeMillis())
            return true
        }
        return false
    }

    override fun onDestroy() {
        if (isTestReceiverRegistered) {
            unregisterReceiver(testReceiver)
            isTestReceiverRegistered = false
        }
        fallDetector?.stop()
        stopLocationUpdates()
        if (automationsStarted) automations.release()
        if (::voiceManager.isInitialized) voiceManager.release()
        getSharedPreferences("app_prefs", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(this)
        val stoppedByUser = getSharedPreferences(STATE_PREFS, MODE_PRIVATE).getBoolean(KEY_STOPPED_BY_USER, false)
        if (tripEnded || stoppedByUser) {
            // Finished or stopped on purpose: nothing may resume it
            clearState()
            geofencingClient.removeGeofences(geofencePendingIntent)
        } else {
            // Killed by the system mid-trip: keep the state so the restart can resume
            saveState()
        }
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == "pref_alarm_distance") {
            arrivalRadius = sharedPreferences?.getInt("pref_alarm_distance", 200)?.toFloat() ?: 200f
            if (activeRoute.isNotEmpty() && nextStationIndex < activeRoute.size) setGeofenceForStation(activeRoute[nextStationIndex])
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
