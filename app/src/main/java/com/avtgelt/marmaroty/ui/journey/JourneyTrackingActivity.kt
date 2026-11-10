package com.avtgelt.marmaroty.ui.journey

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AnimationUtils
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
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.emergency.FallAlertActivity
import com.avtgelt.marmaroty.ui.main.ListMotion
import com.avtgelt.marmaroty.ui.main.Motion
import com.avtgelt.marmaroty.ui.main.RailDotView
import com.avtgelt.marmaroty.ui.main.pressScale
import com.avtgelt.marmaroty.util.VoiceManager
import java.util.Locale

/**
 * Trip panel (Figma 523:1405, wrong-direction state 523:1465; laid out anew in the 2026-11-10
 * build: direction chip, rounded card, the stations as a rail). Shows the next station,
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

        binding.tvRoute.text = getString(R.string.trip_route, route.first().name, route.last().name)
        binding.btnSos.setOnClickListener { startSos() }
        binding.btnStop.setOnClickListener { stopJourney() }
        binding.btnSos.pressScale()
        binding.btnStop.pressScale()
        binding.card.background = cardShape
        binding.trainMarker.kind = RailDotView.Kind.TRAIN
        binding.passedDot.lineAbove = false
        binding.passedDot.kind = RailDotView.Kind.PASSED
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
        binding.tvRoute.text = getString(R.string.trip_route, route.first().name, route.last().name)
        render(distance = -1f, arrived = false)
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(updateReceiver)
        stopPulse()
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
    /** The card: 28dp corners, its colour animated by [setCardColor] (#0F0F0F, or the alert red). */
    private val cardShape by lazy { GradientDrawable().apply { cornerRadius = 28 * resources.displayMetrics.density } }
    private var shownCardColor = 0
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
        val nameText = next.name
        // The station just passed (or the start), shown dim above the train marker
        val passedText = route[nextIndex - 1].name
        binding.tvNextLabel.setText(if (nextIndex >= route.lastIndex) R.string.trip_last_label else R.string.trip_next_label)
        val distanceText = when {
            arrived -> getString(R.string.trip_arrived)
            distance < 0f -> getString(R.string.trip_waiting_location)
            else -> getString(R.string.trip_distance_to, formatDistance(distance))
        }
        val thenText = route.getOrNull(nextIndex + 1)?.let { getString(R.string.trip_then, it.name) }
            ?: "" // the card's label says "Son durağınız" on the last stop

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
                binding.tvThen to thenText,
                binding.tvPassed to passedText
            ).forEachIndexed { i, (view, text) ->
                Motion.slideSwap(view, text, R.interpolator.ds_digit_change, R.integer.ds_motion_digit, rise, i * step)
            }
            animateStationsPassed(passed, delay = 5 * step, step = step)
        } else {
            binding.tvStopsLeft.text = stopsText
            binding.tvStationName.text = nameText
            binding.tvDistance.text = distanceText
            binding.tvThen.text = thenText
            binding.tvPassed.text = passedText
            // First show, or a jump back (a resync to an earlier station)
            if (shownIndex != nextIndex) renderStations()
        }
        shownIndex = nextIndex
        renderDirection()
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
            rows[passed].findViewWithTag<TextView>(TAG_STATION_NAME)?.let { row ->
                Motion.animateColor(row, row.currentTextColor, color(R.color.ds_text_primary),
                    R.interpolator.ds_list_realign, R.integer.ds_motion_list_realign) { row.setTextColor(it) }
            }
            (rows[passed].findViewWithTag<View>(TAG_STATION_DOT) as? RailDotView)?.kind = RailDotView.Kind.NEXT
            ListMotion.removeRows(rows, (0 until passed).toSet(), emptyList(), stagger = step, staggerCap = onScreen) {
                listMoving = false
                renderStations()
            }
        }, delay)
    }

    /**
     * Wrong direction (Figma 523:1465, relaid 2026-11-10): the chip turns white and says "Ters yön",
     * the card turns red and its content becomes "Araç ters yönde gidiyor." with what to do. Going
     * wrong uses the attention curve and then pulses the red; going back to normal uses the calmer
     * selection curve (user spec 2026-10-29).
     */
    private fun renderDirection() {
        val wrong = wrongDirection
        val before = shownWrong
        shownWrong = wrong
        if (before == wrong) return

        val density = resources.displayMetrics.density
        val cardColor = color(if (wrong) R.color.ds_card_alert else R.color.ds_card)
        val chipText = getString(if (wrong) R.string.trip_dir_wrong_chip else R.string.trip_dir_ok_chip)
        val show = if (wrong) binding.cardWrong else binding.cardNormal
        val hide = if (wrong) binding.cardNormal else binding.cardWrong

        binding.chipDirection.setBackgroundResource(if (wrong) R.drawable.bg_ds_status_chip_alert else R.drawable.bg_ds_status_chip)
        binding.ivDirection.setImageResource(if (wrong) R.drawable.ic_ds_alert_small else R.drawable.ic_ds_check_small)
        binding.tvDirection.setTextColor(color(if (wrong) R.color.ds_alert_chip_text else R.color.ds_text_secondary))
        // The chip is two words; a screen reader gets the whole sentence
        binding.chipDirection.contentDescription = getString(if (wrong) R.string.trip_direction_wrong else R.string.trip_direction_ok) +
            " " + getString(if (wrong) R.string.trip_direction_wrong_hint else R.string.trip_direction_ok_hint)

        if (before == null) { // first show: no motion
            binding.tvDirection.text = chipText
            setCardColor(cardColor)
            show.visibility = View.VISIBLE
            hide.visibility = View.GONE
            if (wrong) startPulse()
            return
        }

        stopPulse()
        val curve = if (wrong) R.interpolator.ds_attention else R.interpolator.ds_selection
        val length = if (wrong) R.integer.ds_motion_attention else R.integer.ds_motion_selection
        Motion.animateColor(binding.card, shownCardColor, cardColor, curve, length) { setCardColor(it) }
        Motion.slideSwap(binding.tvDirection, chipText, curve, length, 12 * density)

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

    /** The card's fill; its hairline border shows only in the normal state. */
    private fun setCardColor(value: Int) {
        shownCardColor = value
        val normal = color(R.color.ds_card)
        cardShape.setColor(value)
        cardShape.setStroke(resources.displayMetrics.density.toInt().coerceAtLeast(1), if (value == normal) color(R.color.ds_border_soft) else value)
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
            if (shownWrong == true) setCardColor(color(R.color.ds_card_alert))
        }
    }

    /** One beat (user spec): the red goes up to a brighter red and back on the attention curve. */
    private fun beat() {
        if (shownWrong != true || isFinishing) return
        val base = color(R.color.ds_card_alert)
        val bright = color(R.color.ds_card_alert_pulse)
        val up = Motion.animator(binding.card, R.interpolator.ds_attention, R.integer.ds_motion_attention) {
            setCardColor(Motion.lerpColor(base, bright, it))
        }
        val down = Motion.animator(binding.card, R.interpolator.ds_attention, R.integer.ds_motion_attention) {
            setCardColor(Motion.lerpColor(bright, base, it))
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

    /**
     * The stations left as a rail (2026-11-10 build): 44dp rows, each with its cell of the line.
     * The next station is white, SemiBold and larger; the ones after it are #C8C8C8 with a grey
     * ring; every station that rings the alarm (added stops and the destination) has a white ring
     * and the "Alarm burada" tag.
     */
    private fun renderStations() {
        val container = binding.stationsContainer
        container.removeAllViews()
        val semibold = ResourcesCompat.getFont(this, R.font.haskoy_semibold)
        val regular = ResourcesCompat.getFont(this, R.font.haskoy_regular)
        val medium = ResourcesCompat.getFont(this, R.font.haskoy_medium)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val ahead = route.drop(nextIndex)
        ahead.forEachIndexed { i, stop ->
            val alarm = targetNames.any { it.equals(stop.name, ignoreCase = true) } || i == ahead.lastIndex
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
            }
            row.addView(RailDotView(this).apply {
                tag = TAG_STATION_DOT
                kind = when {
                    i == 0 -> RailDotView.Kind.NEXT
                    alarm -> RailDotView.Kind.ALARM
                    else -> RailDotView.Kind.AHEAD
                }
                lineBelow = i != ahead.lastIndex
                layoutParams = LinearLayout.LayoutParams(dp(24), LinearLayout.LayoutParams.MATCH_PARENT)
            })
            row.addView(TextView(this).apply {
                tag = TAG_STATION_NAME
                text = stop.name
                textSize = 15f
                includeFontPadding = false
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = if (i == 0) semibold else regular
                setTextColor(ContextCompat.getColor(context, if (i == 0) R.color.ds_text_primary else R.color.ds_text_body))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(16)
                    marginEnd = dp(8)
                }
            })
            if (alarm) {
                row.addView(TextView(this).apply {
                    setText(R.string.trip_alarm_here)
                    textSize = 12f
                    includeFontPadding = false
                    typeface = medium
                    gravity = Gravity.CENTER_VERTICAL
                    setTextColor(ContextCompat.getColor(context, R.color.ds_text_secondary))
                    setBackgroundResource(R.drawable.bg_ds_status_chip)
                    setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_ds_bell_small, 0, 0, 0)
                    compoundDrawablePadding = dp(6)
                    setPaddingRelative(dp(10), 0, dp(10), 0)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(28))
                })
            }
            container.addView(row)
        }
    }

    private companion object {
        const val TAG_STATION_NAME = "station_name"
        const val TAG_STATION_DOT = "station_dot"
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
            binding.tvRoute.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = maxOf(dp(46), bars.top + dp(10))
            }
            binding.btnSos.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = maxOf(dp(25), bars.bottom + dp(12))
            }
            WindowInsetsCompat.CONSUMED
        }
    }
}
