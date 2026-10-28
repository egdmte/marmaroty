package com.avtgelt.marmaroty.ui.journey

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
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

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != JourneyService.ACTION_JOURNEY_UPDATE) return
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

        // Keep the screen on during the trip (Settings preference)
        if (getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getBoolean("pref_keep_screen_on", true)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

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
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(updateReceiver)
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
        })
    }

    // ---------------------------------------------------------------- rendering

    /** [distance] < 0 means no location fix yet. */
    private fun render(distance: Float, arrived: Boolean) {
        val next = route[nextIndex]

        // "N durak var": the station you're at plus every one still ahead (Figma: 10 for
        // Osmangazi → Pendik at the start, while the list shows the 9 ahead)
        val stopsLeft = route.size - nextIndex + 1
        binding.tvStopsLeft.text = resources.getQuantityString(R.plurals.trip_stops_left, stopsLeft, stopsLeft)

        binding.tvDirection.setText(if (wrongDirection) R.string.trip_direction_wrong else R.string.trip_direction_ok)
        binding.tvDirectionHint.setText(if (wrongDirection) R.string.trip_direction_wrong_hint else R.string.trip_direction_ok_hint)
        // Figma 523:1465 moves the direction block and card 14dp down; the list stays put
        val density = resources.displayMetrics.density
        binding.tvDirection.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = ((if (wrongDirection) 111 else 97) * density).toInt() }
        binding.stationsScroll.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = ((if (wrongDirection) 20 else 34) * density).toInt() }

        binding.card.setBackgroundColor(ContextCompat.getColor(this, if (wrongDirection) R.color.ds_card_alert else R.color.ds_card))
        binding.cardNormal.visibility = if (wrongDirection) View.GONE else View.VISIBLE
        binding.tvWrongDirection.visibility = if (wrongDirection) View.VISIBLE else View.GONE

        // Station names are Turkish: uppercase with Turkish rules (ı → I, i → İ)
        binding.tvStationName.text = next.name.uppercase(Locale("tr"))
        binding.tvDistance.text = when {
            arrived -> getString(R.string.trip_arrived)
            distance < 0f -> getString(R.string.trip_waiting_location)
            else -> getString(R.string.trip_distance_to, formatDistance(distance))
        }
        binding.tvThen.text = route.getOrNull(nextIndex + 1)?.let { getString(R.string.trip_then, it.name) }
            ?: getString(R.string.trip_final_stop)

        renderStations()
    }

    private fun renderStations() {
        val container = binding.stationsContainer
        container.removeAllViews()
        val semibold = ResourcesCompat.getFont(this, R.font.haskoy_semibold)
        val regular = ResourcesCompat.getFont(this, R.font.haskoy_regular)
        val density = resources.displayMetrics.density
        route.drop(nextIndex).forEachIndexed { i, stop ->
            container.addView(TextView(this).apply {
                text = stop.name
                textSize = 15f
                // Without this Android pads each line and the rows end up ~32dp apart
                includeFontPadding = false
                typeface = if (i == 0) semibold else regular
                setTextColor(ContextCompat.getColor(context, if (i == 0) R.color.ds_text_primary else R.color.ds_text_muted))
                // Figma rows are ~30dp apart with 19dp-tall text
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    if (i > 0) topMargin = (11 * density).toInt()
                }
            })
        }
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
