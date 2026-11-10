package com.avtgelt.marmaroty.ui.main

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.TextView
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.SavedJourneyAdapter
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.SavedJourney
import com.avtgelt.marmaroty.data.Stop
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.journey.JourneyPlanFragment
import com.avtgelt.marmaroty.ui.journey.JourneyTrackingActivity
import com.google.android.material.button.MaterialButton

/**
 * Home tab. Three states since the 2026-11-10 build: saved routes as rows, the empty state,
 * and a live card while a trip runs (next station, distance, how far along), fed by the same
 * ACTION_JOURNEY_UPDATE broadcasts as the trip panel.
 */
class MainFragment : Fragment() {

    companion object {
        /** Settings → "Kayıtlı rotaya dokununca": start the trip at once, or open "Nereye?" filled in. */
        const val PREF_ROUTE_TAP = "pref_saved_route_tap"
        const val ROUTE_TAP_START = "start"
        const val ROUTE_TAP_PLAN = "plan"

        /** The rows rise in only on the first open after launch, not when coming back from a page. */
        private var routesArrived = false
    }

    private lateinit var viewModel: MainViewModel
    private lateinit var adapter: SavedJourneyAdapter

    private var hasRoutes = false
    private var tripRoute: List<Stop> = emptyList()
    private var tripNextIndex = 1
    private var tripShown = false

    private val tripReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != JourneyService.ACTION_JOURNEY_UPDATE || view == null) return
            if (intent.getBooleanExtra(JourneyService.EXTRA_TRIP_ENDED, false)) {
                tripRoute = emptyList()
                renderState()
                return
            }
            if (intent.getBooleanExtra(JourneyService.EXTRA_LEG_CHANGED, false) || tripRoute.isEmpty()) loadTrip()
            val nextName = intent.getStringExtra(JourneyService.EXTRA_NEXT_STATION)
            if (nextName != null) {
                tripRoute.indexOfFirst { it.name.equals(nextName, ignoreCase = true) }.takeIf { it >= 1 }?.let { tripNextIndex = it }
            }
            renderState()
            renderTrip(intent.getFloatExtra(JourneyService.EXTRA_REMAINING_DISTANCE, -1f), animate = true)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_main, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]
        tripShown = false
        setupUI(view)
        setupObservers(view)
        checkNavigation()
    }

    private fun checkNavigation() {
        val navigateTo = activity?.intent?.getStringExtra("navigate_to")
        if (navigateTo == "emergency_setup") {
            activity?.intent?.removeExtra("navigate_to")
            findNavController().navigate(R.id.emergencySetupFragment)
        }
        // The chat bot's "start_journey" push: "Nereye?" with both stations filled in
        if (navigateTo == "journey_plan") {
            val intent = activity?.intent ?: return
            val keys = listOf(JourneyPlanFragment.ARG_PREFILL_START, JourneyPlanFragment.ARG_PREFILL_TARGET, JourneyPlanFragment.ARG_PREFILL_LINE_ID)
            val args = bundleOf(*keys.map { it to intent.getStringExtra(it) }.toTypedArray())
            intent.removeExtra("navigate_to")
            keys.forEach { intent.removeExtra(it) }
            findNavController().slideTo(R.id.journeyPlanFragment, args = args)
        }
    }

    private fun setupUI(view: View) {
        bindHomeHeader(view, view.findViewById(R.id.homeHeader))

        adapter = SavedJourneyAdapter { journey -> onRouteTapped(journey) }

        view.findViewById<RecyclerView>(R.id.recyclerSavedJourneys)?.let {
            it.layoutManager = LinearLayoutManager(requireContext())
            it.adapter = adapter
        }

        view.findViewById<MaterialButton>(R.id.btnStartTrip)?.let { button ->
            button.pressScale()
            button.setOnClickListener {
                // While a trip runs the button goes back to it instead of planning a second one
                if (tripRoute.isNotEmpty()) openTripPanel() else viewModel.onActionButtonClick()
            }
        }
        view.findViewById<View>(R.id.tripCard)?.let { card ->
            card.pressScale()
            card.setOnClickListener { openTripPanel() }
        }
    }

    private fun setupObservers(view: View) {
        viewModel.greetingText.observe(viewLifecycleOwner) { greeting ->
            view.findViewById<TextView>(R.id.tvGreeting)?.text = greeting
        }

        viewModel.savedJourneys.observe(viewLifecycleOwner) { journeys ->
            hasRoutes = !journeys.isNullOrEmpty()
            adapter.submitList(journeys) { if (hasRoutes) playRoutesArrive() }
            renderState()
        }

        viewModel.journeyActive.observe(viewLifecycleOwner) { active ->
            if (!active) {
                stopTrackingService()
                Toast.makeText(requireContext(), getString(R.string.msg_journey_stopped), Toast.LENGTH_SHORT).show()
            }
        }

        viewModel.navigateToCreateJourney.observe(viewLifecycleOwner) { navigate ->
            if (navigate) {
                // The redesigned "Nereye?" screen lives in the home tab (the chat bot's
                // "start_journey" push opens it too, through navigate_to=journey_plan).
                viewModel.onCreateJourneyNavigated()
                if (findNavController().currentDestination?.id == R.id.mainFragment) {
                    findNavController().slideTo(R.id.journeyPlanFragment)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadJourneys()
        val filter = IntentFilter(JourneyService.ACTION_JOURNEY_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(tripReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            requireContext().registerReceiver(tripReceiver, filter)
        }
        loadTrip()
        renderState()
        if (tripRoute.isNotEmpty()) renderTrip(distance = -1f, animate = false)
    }

    override fun onPause() {
        super.onPause()
        requireContext().unregisterReceiver(tripReceiver)
    }

    // ---------------------------------------------------------------- states

    /** Which of the three home states shows; the trip card wins over the routes. */
    private fun renderState() {
        val root = view ?: return
        val trip = tripRoute.isNotEmpty()
        root.findViewById<View>(R.id.tripCard)?.visibility = if (trip) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.tvRoutesTitle)?.visibility = if (!trip && hasRoutes) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.recyclerSavedJourneys)?.visibility = if (!trip && hasRoutes) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.layoutEmptyState)?.visibility = if (!trip && !hasRoutes) View.VISIBLE else View.GONE
        root.findViewById<TextView>(R.id.tvDescription)?.setText(
            when {
                trip -> R.string.home_trip_desc
                hasRoutes -> R.string.home_routes_desc
                else -> R.string.home_empty_desc
            }
        )
        root.findViewById<MaterialButton>(R.id.btnStartTrip)?.setText(if (trip) R.string.home_trip_back else R.string.main_start_trip)
        if (!trip) tripShown = false
    }

    /**
     * The running trip's route, rebuilt from JourneyService's saved "journey_state" (the same
     * keys the trip panel reads). Empty when no trip runs: the service clears the state.
     */
    private fun loadTrip() {
        tripRoute = emptyList()
        val state = requireContext().getSharedPreferences("journey_state", Context.MODE_PRIVATE)
        val startName = state.getString("start_station", null) ?: return
        val destination = state.getString("target_stations", null)?.split(",")?.lastOrNull()?.trim() ?: return
        val line = AppData.getLineById(state.getString("line_id", null))
            ?: AppData.findLineByStopNames(startName, destination) ?: return
        val startIndex = line.stops.indexOfFirst { it.name.equals(startName, ignoreCase = true) }
        val endIndex = line.stops.indexOfFirst { it.name.equals(destination, ignoreCase = true) }
        if (startIndex == -1 || endIndex == -1 || startIndex == endIndex) return
        tripRoute = if (startIndex < endIndex) line.stops.subList(startIndex, endIndex + 1)
        else line.stops.subList(endIndex, startIndex + 1).reversed()
        tripNextIndex = state.getInt("next_index", 1).coerceIn(1, tripRoute.lastIndex)
    }

    /** [distance] < 0: not known yet (no update since this screen opened). */
    private fun renderTrip(distance: Float, animate: Boolean) {
        val root = view ?: return
        if (tripRoute.isEmpty()) return
        val next = tripRoute[tripNextIndex.coerceIn(1, tripRoute.lastIndex)]
        val last = tripNextIndex >= tripRoute.lastIndex
        root.findViewById<TextView>(R.id.tvTripRoute)?.text =
            getString(R.string.trip_route, tripRoute.first().name, tripRoute.last().name)
        root.findViewById<TextView>(R.id.tvTripLabel)?.setText(if (last) R.string.trip_last_label else R.string.trip_next_label)

        // Counted like the trip panel: the station you're at plus every one still ahead
        val stopsLeft = tripRoute.size - tripNextIndex + 1
        val stopsText = resources.getQuantityString(R.plurals.trip_stops_left, stopsLeft, stopsLeft)
        val progressText = if (distance >= 0f) {
            val distanceText = if (distance >= 1000f) getString(R.string.trip_distance_km, distance / 1000f)
            else getString(R.string.trip_distance_m, distance.toInt())
            getString(R.string.home_trip_progress, distanceText, stopsText)
        } else stopsText

        val station = root.findViewById<TextView>(R.id.tvTripStation) ?: return
        val progress = root.findViewById<TextView>(R.id.tvTripProgress) ?: return
        val stationChanged = tripShown && station.text.toString() != next.name
        if (animate && stationChanged) {
            // A station passed: the departure-board swap, 0.1 s apart (as on the trip panel)
            val rise = 18 * resources.displayMetrics.density
            val step = resources.getInteger(R.integer.ds_motion_station_stagger).toLong()
            Motion.slideSwap(station, next.name, R.interpolator.ds_digit_change, R.integer.ds_motion_digit, rise)
            Motion.slideSwap(progress, progressText, R.interpolator.ds_digit_change, R.integer.ds_motion_digit, rise, step)
        } else {
            station.text = next.name
            progress.text = progressText
        }
        // The marker sits at the last station passed
        val fraction = (tripNextIndex - 1).toFloat() / (tripRoute.size - 1).coerceAtLeast(1)
        root.findViewById<TripProgressView>(R.id.tripProgress)?.setFraction(fraction, animate && tripShown)
        tripShown = true
    }

    /** Routes rise 14dp and fade in, 60 ms apart (ds_item_add), at most five of them. */
    private fun playRoutesArrive() {
        if (routesArrived) return
        val list = view?.findViewById<RecyclerView>(R.id.recyclerSavedJourneys) ?: return
        if (list.visibility != View.VISIBLE) return
        routesArrived = true
        list.doOnPreDraw {
            val curve = AnimationUtils.loadInterpolator(list.context, R.interpolator.ds_item_add)
            val length = resources.getInteger(R.integer.ds_motion_item_add).toLong()
            val step = resources.getInteger(R.integer.ds_motion_row_stagger).toLong()
            val rise = 14 * resources.displayMetrics.density
            for (i in 0 until minOf(list.childCount, 5)) {
                val row = list.getChildAt(i)
                row.alpha = 0f
                row.translationY = rise
                row.animate().alpha(1f).translationY(0f).setStartDelay(i * step).setInterpolator(curve).setDuration(length).start()
            }
        }
    }

    // ---------------------------------------------------------------- actions

    private fun onRouteTapped(journey: SavedJourney) {
        val prefs = requireContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (prefs.getString(PREF_ROUTE_TAP, ROUTE_TAP_START) == ROUTE_TAP_PLAN) {
            // "Nereye?" with the route's two stations filled in (added stops are picked there)
            if (findNavController().currentDestination?.id != R.id.mainFragment) return
            findNavController().slideTo(
                R.id.journeyPlanFragment,
                args = bundleOf(
                    JourneyPlanFragment.ARG_PREFILL_START to journey.startStation,
                    JourneyPlanFragment.ARG_PREFILL_TARGET to journey.endStation,
                    JourneyPlanFragment.ARG_PREFILL_LINE_ID to journey.lineId
                )
            )
        } else {
            startSavedJourney(journey)
        }
    }

    private fun openTripPanel() {
        // Without route extras the panel rebuilds the trip from the service's saved state
        startActivity(Intent(requireContext(), JourneyTrackingActivity::class.java))
    }

    private fun startSavedJourney(journey: SavedJourney) {
        val intent = Intent(requireContext(), JourneyTrackingActivity::class.java).apply {
            putExtra(JourneyService.EXTRA_START_STATION, journey.startStation)
            val allTargets = mutableListOf<String>()
            allTargets.addAll(journey.extraStops)
            allTargets.add(journey.endStation)
            putExtra(JourneyService.EXTRA_TARGET_STATION, allTargets.toTypedArray())
            putExtra("EXTRA_LINE_ID", journey.lineId)
            putExtra("EXTRA_CITY_ID", AppData.getCityIdByLineId(journey.lineId))
        }
        startActivity(intent)
    }

    private fun stopTrackingService() {
        JourneyService.stopByUser(requireContext())
    }
}
