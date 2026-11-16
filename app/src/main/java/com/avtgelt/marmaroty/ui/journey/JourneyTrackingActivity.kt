package com.avtgelt.marmaroty.ui.journey

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.avtgelt.marmaroty.BaseActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.Stop
import com.avtgelt.marmaroty.databinding.ActivityJourneyTrackingBinding
import com.avtgelt.marmaroty.service.AutomationClock
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.emergency.FallAlertActivity
import com.avtgelt.marmaroty.ui.main.ListMotion
import com.avtgelt.marmaroty.ui.main.Motion
import com.avtgelt.marmaroty.util.VoiceManager
import java.util.Locale

/**
 * Trip panel (Figma 523:1405, wrong-direction state 523:1465). Shows the next station,
 * the distance to it, the direction state and the stations left, from JourneyService's
 * ACTION_JOURNEY_UPDATE broadcasts.
 *
 * Opened with the route extras (start, targets, line, city) it starts JourneyService.
 * Opened without them (the ongoing-trip notification has none) it rebuilds the route
 * from the service's saved "journey_state" instead of closing, as the old screen did.
 *
 * Extends BaseActivity for the in-app language (the old screen extended AppCompatActivity
 * and so always followed the phone language) and shake-to-feedback.
 */
class JourneyTrackingActivity : BaseActivity() {

    private lateinit var binding: ActivityJourneyTrackingBinding
    private var route: List<Stop> = emptyList()
    private var targetNames: List<String> = emptyList()
    private var nextIndex = 1
    private var wrongDirection = false
    private var stopping = false
    private var resumedBefore = false

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != JourneyService.ACTION_JOURNEY_UPDATE) return
            if (intent.getBooleanExtra(JourneyService.EXTRA_TRIP_ENDED, false)) {
                finish()
                return
            }
            if (intent.getBooleanExtra(JourneyService.EXTRA_LEG_CHANGED, false)) {
                showNewLeg()
                return
            }
            val nextName = intent.getStringExtra(JourneyService.EXTRA_NEXT_STATION) ?: return
            val distance = intent.getFloatExtra(JourneyService.EXTRA_REMAINING_DISTANCE, -1f)
            val arrived = intent.getBooleanExtra(JourneyService.EXTRA_IS_ARRIVED, false)
            wrongDirection = intent.getBooleanExtra(JourneyService.EXTRA_WRONG_DIRECTION, false)

            route.indexOfFirst { it.name.equals(nextName, ignoreCase = true) }
                .takeIf { it >= 0 }
                ?.let { nextIndex = it }
            render(distance, arrived)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The panel rises and drops like a sheet over the screen below (sheet curves), not
        // the page slide the other windows use
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.ds_trip_enter, R.anim.ds_hold)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.ds_hold, R.anim.ds_trip_exit)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.ds_trip_enter, R.anim.ds_hold)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        binding = ActivityJourneyTrackingBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyInsets()

        // Trips always keep the screen on ("Ekranı Açık Tut" left Settings, user 2026-10-29)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val fromIntent = intent.getStringExtra(JourneyService.EXTRA_START_STATION) != null
        if (!loadRoute(fromIntent)) {
            Toast.makeText(this, getString(if (fromIntent) R.string.error_line_not_found else R.string.trip_ended), Toast.LENGTH_LONG).show()
            finish()
            return
        }

        // A fresh trip from the plan screen starts the service; a rotation or a launch
        // from the notification must not restart (and reset) the running trip
        if (fromIntent && savedInstanceState == null) startTrackingService()

        setRouteText()
        binding.btnClockStop.contentDescription = getString(R.string.trip_clock_stop_cd)
        binding.btnClockStop.setOnClickListener { AutomationClock.stop(this) }
        binding.clockPill.contentDescription = getString(R.string.trip_clock_show_cd)
        binding.clockPill.setOnClickListener { showClockCard() }
        binding.btnSos.setOnClickListener { startSos() }
        binding.btnStop.setOnClickListener { stopJourney() }
        render(distance = -1f, arrived = false)
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(JourneyService.ACTION_JOURNEY_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(updateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(updateReceiver, filter)
        }
        if (shownWrong == true) startPulse()
        // A stopwatch / timer that is already running shows as the small pill
        AutomationClock.prefs(this).registerOnSharedPreferenceChangeListener(clockListener)
        syncClock(announce = false)
        // The next leg may have started while the alarm covered this screen (no updates then)
        val state = getSharedPreferences("journey_state", Context.MODE_PRIVATE)
        val savedStart = state.getString("start_station", null)
        // Or the trip ended then: the service clears its saved state. Not on the first resume,
        // when a fresh trip's service may not have saved it yet.
        if (resumedBefore && savedStart == null) {
            finish()
            return
        }
        resumedBefore = true
        if (route.isNotEmpty() && savedStart != null && !savedStart.equals(route.first().name, ignoreCase = true)) showNewLeg()
    }

    /** The next leg after a planned transfer: its route from the saved state, drawn afresh. */
    private fun showNewLeg() {
        if (!loadRoute(fromIntent = false)) return
        shownIndex = -1
        setRouteText()
        render(distance = -1f, arrived = false)
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(updateReceiver)
        stopPulse()
        AutomationClock.prefs(this).unregisterOnSharedPreferenceChangeListener(clockListener)
        handler.removeCallbacks(clockTick)
        handler.removeCallbacks(clockCollapse)
        // Back on this screen the clock shows as the pill, not a card left half way
        if (binding.clockCard.visibility == View.VISIBLE) hideClockViews()
    }

    /** "Osmangazi → Pendik"; going the wrong way greys the origin (Figma 523:1466, #525252). */
    private fun setRouteText() {
        if (route.isEmpty()) return
        val from = route.first().name
        val text = getString(R.string.trip_route, from, route.last().name)
        val start = text.indexOf(from)
        binding.tvRoute.text = if (shownWrong == true && start >= 0) {
            SpannableString(text).apply {
                setSpan(ForegroundColorSpan(color(R.color.ds_route_from_wrong)), start, start + from.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else text
    }

    override fun finish() {
        super.finish()
        // Before Android 14 the close animation is set after finish() (see onCreate)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.ds_hold, R.anim.ds_trip_exit)
        }
    }

    // ---------------------------------------------------------------- route

    private fun loadRoute(fromIntent: Boolean): Boolean {
        val startName: String
        val lineId: String?
        if (fromIntent) {
            startName = intent.getStringExtra(JourneyService.EXTRA_START_STATION) ?: return false
            targetNames = intent.getStringArrayExtra(JourneyService.EXTRA_TARGET_STATION)?.toList().orEmpty()
            lineId = intent.getStringExtra("EXTRA_LINE_ID")
        } else {
            // Same keys JourneyService.saveState() writes
            val state = getSharedPreferences("journey_state", Context.MODE_PRIVATE)
            startName = state.getString("start_station", null) ?: return false
            targetNames = state.getString("target_stations", null)?.split(",")?.map { it.trim() }.orEmpty()
            lineId = state.getString("line_id", null)
            nextIndex = state.getInt("next_index", 1)
        }
        val destination = targetNames.lastOrNull() ?: return false
        val line = AppData.getLineById(lineId) ?: AppData.findLineByStopNames(startName, destination) ?: return false

        val startIndex = line.stops.indexOfFirst { it.name.equals(startName, ignoreCase = true) }
        val endIndex = line.stops.indexOfFirst { it.name.equals(destination, ignoreCase = true) }
        if (startIndex == -1 || endIndex == -1 || startIndex == endIndex) return false
        route = if (startIndex < endIndex) line.stops.subList(startIndex, endIndex + 1)
        else line.stops.subList(endIndex, startIndex + 1).reversed()
        nextIndex = nextIndex.coerceIn(1, route.lastIndex)
        return true
    }

    private fun startTrackingService() {
        startService(Intent(this, JourneyService::class.java).apply {
            action = JourneyService.ACTION_START_ROUTE_TRACKING
            putExtra(JourneyService.EXTRA_START_STATION, intent.getStringExtra(JourneyService.EXTRA_START_STATION))
            putExtra(JourneyService.EXTRA_TARGET_STATION, targetNames.toTypedArray())
            putExtra("EXTRA_LINE_ID", intent.getStringExtra("EXTRA_LINE_ID"))
            putExtra("EXTRA_CITY_ID", intent.getStringExtra("EXTRA_CITY_ID"))
            putExtra(JourneyService.EXTRA_NEXT_LEGS, intent.getStringArrayExtra(JourneyService.EXTRA_NEXT_LEGS))
        })
    }

    // ---------------------------------------------------------------- rendering

    // What the screen shows now. Updates come about every second (the distance); only a passed
    // station and a direction change animate, so they are told apart from those.
    private var shownIndex = -1
    private var shownWrong: Boolean? = null
    private var listMoving = false
    private var directionMotion: Animator? = null
    private var pulse: Animator? = null
    private val handler = Handler(Looper.getMainLooper())
    private val pulseBeat = Runnable { beat() }

    /** [distance] < 0 means no location fix yet. */
    private fun render(distance: Float, arrived: Boolean) {
        val next = route[nextIndex]

        // "N durak var": the station you're at plus every one still ahead (Figma: 10 for
        // Osmangazi → Pendik at the start, while the list shows the 9 ahead)
        val stopsLeft = route.size - nextIndex + 1
        val stopsText = resources.getQuantityString(R.plurals.trip_stops_left, stopsLeft, stopsLeft)
        // Station names are Turkish: uppercase with Turkish rules (ı → I, i → İ)
        val nameText = next.name.uppercase(Locale("tr"))
        val distanceText = when {
            arrived -> getString(R.string.trip_arrived)
            distance < 0f -> getString(R.string.trip_waiting_location)
            else -> getString(R.string.trip_distance_to, formatDistance(distance))
        }
        val thenText = route.getOrNull(nextIndex + 1)?.let { getString(R.string.trip_then, it.name) }
            ?: getString(R.string.trip_final_stop)

        val passed = nextIndex - shownIndex
        if (shownIndex >= 0 && passed > 0) {
            // A station passed (user spec 2026-10-29): top to bottom, each 0.1s after the one
            // above, the old value leaves upward and the new one rises in on the slide curve;
            // then the passed rows leave the list and the rest close up, 0.1s apart
            val step = resources.getInteger(R.integer.ds_motion_station_stagger).toLong()
            val rise = 24 * resources.displayMetrics.density
            listOf(
                binding.tvStopsLeft to stopsText,
                binding.tvStationName to nameText,
                binding.tvDistance to distanceText,
                binding.tvThen to thenText
            ).forEachIndexed { i, (view, text) ->
                Motion.slideSwap(view, text, R.interpolator.ds_page_slide, R.integer.ds_motion_page, rise, i * step)
            }
            animateStationsPassed(passed, delay = 4 * step, step = step)
        } else {
            binding.tvStopsLeft.text = stopsText
            binding.tvStationName.text = nameText
            binding.tvDistance.text = distanceText
            binding.tvThen.text = thenText
            // First show, or a jump back (a resync to an earlier station)
            if (shownIndex != nextIndex) renderStations()
        }
        shownIndex = nextIndex
        renderBars()
        renderDirection()
    }

    /**
     * Figma 690:71: one segment per station of the leg (10 for Osmangazi → Pendik), the ones
     * reached so far #D9D9D9 (the origin is lit from the start), the rest #262626.
     */
    private fun renderBars() {
        val bars = binding.tripBars
        val count = route.size
        val lit = nextIndex.coerceIn(1, count)
        if (bars.childCount != count) {
            bars.removeAllViews()
            val gap = (2 * resources.displayMetrics.density).toInt()
            repeat(count) { i ->
                bars.addView(View(this), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (i > 0) marginStart = gap
                })
            }
            // Rounded ends of the whole row (Figma: 40dp corners on the 2dp strip)
            bars.clipToOutline = true
            bars.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
                }
            }
        }
        for (i in 0 until count) {
            bars.getChildAt(i).setBackgroundColor(color(if (i < lit) R.color.ds_trip_bar_on else R.color.ds_trip_bar_off))
        }
    }

    /** The first [passed] rows leave and the rest close up (list-realign curve, [step] apart). */
    private fun animateStationsPassed(passed: Int, delay: Long, step: Long) {
        if (listMoving) return // the running one rebuilds the list from nextIndex when it ends
        val container = binding.stationsContainer
        val rows = (0 until container.childCount).map { container.getChildAt(it) }
        if (passed >= rows.size || rows.size < 2) {
            renderStations()
            return
        }
        listMoving = true
        // Past the rows on screen a row adds no more delay
        val pitch = (rows[1].top - rows[0].top).coerceAtLeast(1)
        val onScreen = binding.stationsScroll.height / pitch + 1
        container.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            // The station now next turns white while the rows move up
            rowName(rows[passed])?.let { row ->
                Motion.animateColor(row, row.currentTextColor, color(R.color.ds_text_primary),
                    R.interpolator.ds_list_realign, R.integer.ds_motion_list_realign) { row.setTextColor(it) }
            }
            ListMotion.removeRows(rows, (0 until passed).toSet(), emptyList(), stagger = step, staggerCap = onScreen) {
                listMoving = false
                renderStations()
            }
        }, delay)
    }

    /**
     * Figma 523:1465: wrong direction turns the card red, swaps its text, greys the origin in the
     * title, drops the tick, sets the direction line flush left at 17sp (13sp with the tick when
     * normal) and moves the direction block and card down (direction +92 → +111, card +155 →
     * +180; the list ends up 20dp under the card instead of 31). Going wrong uses the attention
     * curve and then pulses the red; going back to normal uses the calmer selection curve
     * (user spec 2026-10-29).
     */
    private fun renderDirection() {
        val wrong = wrongDirection
        val before = shownWrong
        shownWrong = wrong
        if (before == wrong) return

        val density = resources.displayMetrics.density
        val directionTop = ((if (wrong) 111 else 92) * density).toInt()
        val cardTop = ((if (wrong) 180 else 155) * density).toInt()
        val listTop = ((if (wrong) 20 else 31) * density).toInt()
        setRouteText()
        // Size, indent and tick switch at once; the position moves on the curve below
        binding.tvDirection.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (wrong) 17f else 13f)
        binding.tvDirection.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = ((if (wrong) 0 else 31) * density).toInt() }
        binding.tvDirectionHint.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = ((if (wrong) 28 else 20) * density).toInt() }
        binding.ivDirectionTick.visibility = if (wrong) View.GONE else View.VISIBLE
        val cardColor = color(if (wrong) R.color.ds_card_alert else R.color.ds_card)
        val directionText = getString(if (wrong) R.string.trip_direction_wrong else R.string.trip_direction_ok)
        val hintText = getString(if (wrong) R.string.trip_direction_wrong_hint else R.string.trip_direction_ok_hint)
        val show = if (wrong) binding.tvWrongDirection else binding.cardNormal
        val hide = if (wrong) binding.cardNormal else binding.tvWrongDirection

        if (before == null) { // first show: no motion
            binding.tvDirection.text = directionText
            binding.tvDirectionHint.text = hintText
            binding.tvDirection.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = directionTop }
            binding.card.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = cardTop }
            binding.stationsScroll.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = listTop }
            binding.card.setBackgroundColor(cardColor)
            show.visibility = View.VISIBLE
            hide.visibility = View.GONE
            if (wrong) startPulse()
            return
        }

        stopPulse()
        val curve = if (wrong) R.interpolator.ds_attention else R.interpolator.ds_selection
        val length = if (wrong) R.integer.ds_motion_attention else R.integer.ds_motion_selection
        val currentColor = (binding.card.background as? ColorDrawable)?.color ?: cardColor
        Motion.animateColor(binding.card, currentColor, cardColor, curve, length) { binding.card.setBackgroundColor(it) }

        directionMotion?.cancel()
        val fromDirection = (binding.tvDirection.layoutParams as ViewGroup.MarginLayoutParams).topMargin
        val fromCard = (binding.card.layoutParams as ViewGroup.MarginLayoutParams).topMargin
        val fromList = (binding.stationsScroll.layoutParams as ViewGroup.MarginLayoutParams).topMargin
        directionMotion = Motion.animator(binding.card, curve, length) { f ->
            binding.tvDirection.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = (fromDirection + (directionTop - fromDirection) * f).toInt()
            }
            binding.card.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = (fromCard + (cardTop - fromCard) * f).toInt()
            }
            binding.stationsScroll.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = (fromList + (listTop - fromList) * f).toInt()
            }
        }.also { it.start() }

        val swap = 12 * density
        Motion.slideSwap(binding.tvDirection, directionText, curve, length, swap)
        Motion.slideSwap(binding.tvDirectionHint, hintText, curve, length, swap)

        // The card's content cross-fades
        val interpolator = AnimationUtils.loadInterpolator(this, curve)
        val duration = resources.getInteger(length).toLong()
        hide.animate().cancel()
        show.animate().cancel()
        show.visibility = View.VISIBLE
        show.alpha = 0f
        show.animate().alpha(1f).setInterpolator(interpolator).setDuration(duration).start()
        hide.animate().alpha(0f).setInterpolator(interpolator).setDuration(duration).withEndAction {
            hide.visibility = View.GONE
            hide.alpha = 1f
        }.start()

        if (wrong) startPulse()
    }

    /** The red pulse starts 1s after the card has turned red, and rests 1s between beats. */
    private fun startPulse() {
        handler.removeCallbacks(pulseBeat)
        val first = resources.getInteger(R.integer.ds_motion_attention) + resources.getInteger(R.integer.ds_motion_attention_rest)
        handler.postDelayed(pulseBeat, first.toLong())
    }

    private fun stopPulse() {
        handler.removeCallbacks(pulseBeat)
        if (pulse != null) {
            pulse?.cancel()
            pulse = null
            // Not left half way through a beat
            if (shownWrong == true) binding.card.setBackgroundColor(color(R.color.ds_card_alert))
        }
    }

    /** One beat (user spec): the red goes up to a brighter red and back on the attention curve. */
    private fun beat() {
        if (shownWrong != true || isFinishing) return
        val base = color(R.color.ds_card_alert)
        val bright = color(R.color.ds_card_alert_pulse)
        val up = Motion.animator(binding.card, R.interpolator.ds_attention, R.integer.ds_motion_attention) {
            binding.card.setBackgroundColor(Motion.lerpColor(base, bright, it))
        }
        val down = Motion.animator(binding.card, R.interpolator.ds_attention, R.integer.ds_motion_attention) {
            binding.card.setBackgroundColor(Motion.lerpColor(bright, base, it))
        }
        pulse = AnimatorSet().apply {
            playSequentially(up, down)
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) {
                        handler.postDelayed(pulseBeat, resources.getInteger(R.integer.ds_motion_attention_rest).toLong())
                    }
                }
            })
            start()
        }
    }

    private fun color(res: Int) = ContextCompat.getColor(this, res)

    /** A station row is its name, or (the alarm station) a frame holding the name and the badge. */
    private fun rowName(row: View): TextView? =
        row as? TextView ?: (row as? ViewGroup)?.getChildAt(0) as? TextView

    private fun renderStations() {
        val container = binding.stationsContainer
        container.removeAllViews()
        // Figma 690:93: the next station Bold white, the rest Medium #939393
        val bold = ResourcesCompat.getFont(this, R.font.haskoy_bold)
        val medium = ResourcesCompat.getFont(this, R.font.haskoy_medium)
        val density = resources.displayMetrics.density
        val remaining = route.drop(nextIndex)
        remaining.forEachIndexed { i, stop ->
            val name = TextView(this).apply {
                text = stop.name
                textSize = 15f
                // Without this Android pads each line and the rows end up ~32dp apart
                includeFontPadding = false
                typeface = if (i == 0) bold else medium
                setTextColor(ContextCompat.getColor(context, if (i == 0) R.color.ds_text_primary else R.color.ds_text_muted))
            }
            // The leg's last station is where the alarm (or the planned transfer) rings
            val row: View = if (i == remaining.lastIndex) FrameLayout(this).apply {
                addView(name, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL or Gravity.START))
                addView(alarmBadge(), FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL or Gravity.END))
            } else name
            // Figma rows are ~30dp apart (13dp gaps between the text boxes)
            container.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (i > 0) topMargin = (11 * density).toInt()
            })
        }
    }

    /** "Alarm" with the bell (Reicon notifications/bell), 12sp #A6A6A6, at the row's end. */
    private fun alarmBadge(): TextView = TextView(this).apply {
        text = getString(R.string.trip_alarm_badge)
        textSize = 12f
        includeFontPadding = false
        typeface = ResourcesCompat.getFont(context, R.font.haskoy_medium)
        setTextColor(color(R.color.ds_text_label))
        val size = (14 * resources.displayMetrics.density).toInt()
        ContextCompat.getDrawable(context, R.drawable.ic_automa_notify)?.mutate()?.let { bell ->
            bell.setBounds(0, 0, size, size)
            bell.setTint(color(R.color.ds_text_label))
            setCompoundDrawablesRelative(bell, null, null, null)
        }
        compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    // ---------------------------------------------------------------- stopwatch / timer

    // Figma 676:290: an automation's stopwatch or timer. When one starts, the panel dims and
    // blurs under the full card for a moment, then the card shrinks to the pill on the title's
    // line. Tapping the pill shows the card again; X stops it (AutomationClock.stop).
    private var clockShown: AutomationClock.Clock? = null
    private val clockTick = object : Runnable {
        override fun run() {
            updateClockText()
            handler.postDelayed(this, 250L)
        }
    }
    private val clockCollapse = Runnable { collapseClock() }
    private val clockListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        handler.post { syncClock(announce = true) }
    }

    /** Shows or hides the clock; [announce] = a new one just started (the full card, then the pill). */
    private fun syncClock(announce: Boolean) {
        val clock = AutomationClock.current(this)
        val wasShown = clockShown
        clockShown = clock
        handler.removeCallbacks(clockTick)
        if (clock == null) {
            handler.removeCallbacks(clockCollapse)
            hideClockViews()
            return
        }
        binding.tvClockLabel.setText(if (clock.kind == AutomationClock.Kind.TIMER) R.string.trip_clock_timer else R.string.trip_clock_stopwatch)
        clockTick.run()
        if (announce && clock != wasShown) showClockCard() else if (binding.clockCard.visibility != View.VISIBLE) showClockPill()
    }

    private fun updateClockText() {
        val clock = clockShown ?: return
        val now = System.currentTimeMillis()
        if (clock.kind == AutomationClock.Kind.TIMER && now >= clock.endsAt) {
            AutomationClock.clear(this) // the listener hides the views
            return
        }
        val millis = if (clock.kind == AutomationClock.Kind.TIMER) clock.endsAt - now + 999 else now - clock.startedAt
        val total = (millis / 1000).coerceAtLeast(0)
        val text = if (total >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", total / 3600, total / 60 % 60, total % 60)
        else String.format(Locale.ROOT, "%02d:%02d", total / 60, total % 60)
        binding.tvClockTime.text = text
        binding.clockPill.text = text
    }

    /** The full card over the dimmed, blurred panel; it shrinks to the pill after 3s. */
    private fun showClockCard() {
        if (clockShown == null) return
        handler.removeCallbacks(clockCollapse)
        val interpolator = AnimationUtils.loadInterpolator(this, R.interpolator.ds_sheet_in)
        val duration = resources.getInteger(R.integer.ds_motion_sheet_in).toLong()
        binding.clockPill.visibility = View.GONE
        updateRouteEnd()
        binding.clockDim.apply {
            animate().cancel()
            visibility = View.VISIBLE
            alpha = 0f
            animate().alpha(1f).setDuration(duration).start()
        }
        binding.clockCard.apply {
            animate().cancel()
            visibility = View.VISIBLE
            alpha = 0f
            translationY = -height.toFloat().coerceAtLeast(40f)
            animate().alpha(1f).translationY(0f).setInterpolator(interpolator).setDuration(duration).start()
        }
        setPanelBlur(true)
        handler.postDelayed(clockCollapse, CLOCK_CARD_MS)
    }

    private fun collapseClock() {
        val interpolator = AnimationUtils.loadInterpolator(this, R.interpolator.ds_sheet_out)
        val duration = resources.getInteger(R.integer.ds_motion_sheet_out).toLong()
        setPanelBlur(false)
        binding.clockDim.animate().alpha(0f).setDuration(duration).withEndAction { binding.clockDim.visibility = View.GONE }.start()
        binding.clockCard.animate().alpha(0f).translationY(-binding.clockCard.height.toFloat()).setInterpolator(interpolator)
            .setDuration(duration).withEndAction {
                binding.clockCard.visibility = View.GONE
                if (clockShown != null) showClockPill()
            }.start()
    }

    private fun showClockPill() {
        binding.clockPill.apply {
            if (visibility == View.VISIBLE) return
            visibility = View.VISIBLE
            alpha = 0f
            animate().alpha(1f).setDuration(resources.getInteger(R.integer.ds_motion_selection).toLong()).start()
        }
        updateRouteEnd()
    }

    private fun hideClockViews() {
        setPanelBlur(false)
        listOf(binding.clockCard, binding.clockDim, binding.clockPill).forEach {
            it.animate().cancel()
            it.visibility = View.GONE
        }
        updateRouteEnd()
    }

    /**
     * The route title's text stops short of the pill so a long name ellipsizes instead of running
     * under it. Padding, not margin: the strip, direction lines, card and list are all lined up on
     * the title's edges, so moving its margin shrank the whole panel (user, 2026-11-16).
     */
    private fun updateRouteEnd() {
        val density = resources.displayMetrics.density
        binding.clockPill.post {
            val pill = binding.clockPill
            // The pill's left edge measured from the title's right edge, plus an 8dp gap
            val overlap = if (pill.visibility == View.VISIBLE) binding.tvRoute.right - pill.left + (8 * density).toInt() else 0
            binding.tvRoute.updatePadding(right = overlap.coerceAtLeast(0))
        }
    }

    /** Figma: 4.35 blur under the card (Android 12+; older phones get the dim alone). */
    private fun setPanelBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val radius = 4.35f * resources.displayMetrics.density
        val effect = if (on) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) else null
        listOf(binding.tvRoute, binding.tvStopsLeft, binding.tripBars, binding.ivDirectionTick, binding.tvDirection,
            binding.tvDirectionHint, binding.card, binding.stationsScroll, binding.btnSos, binding.btnStop
        ).forEach { it.setRenderEffect(effect) }
    }

    private fun formatDistance(meters: Float): String =
        if (meters >= 1000f) getString(R.string.trip_distance_km, meters / 1000f)
        else getString(R.string.trip_distance_m, meters.toInt())

    // ---------------------------------------------------------------- actions

    /** Same İMDAT flow as a detected fall: cancellable countdown, then 112 + contacts. */
    private fun startSos() {
        startActivity(Intent(this, FallAlertActivity::class.java))
    }

    private fun stopJourney() {
        if (stopping) return
        stopping = true
        JourneyService.stopByUser(this)
        VoiceManager.playTripEndOnce(this)
        finish()
    }

    // ---------------------------------------------------------------- insets

    /**
     * Edge-to-edge: Figma has the route title 46dp from the top (moved below a taller
     * status bar) and the buttons 25dp above the bottom (more if the nav bar needs it).
     */
    private fun applyInsets() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.updatePadding(left = bars.left, right = bars.right)
            val routeTop = maxOf(dp(46), bars.top + dp(10))
            binding.tvRoute.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = routeTop }
            // Figma 676:299: the stopwatch card's top is 18dp above the title's
            binding.clockCard.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = routeTop - dp(18) }
            binding.btnSos.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = maxOf(dp(25), bars.bottom + dp(12))
            }
            WindowInsetsCompat.CONSUMED
        }
    }

    private companion object {
        /** How long a new stopwatch / timer shows as the full card before it shrinks to the pill. */
        const val CLOCK_CARD_MS = 3000L
    }
}
