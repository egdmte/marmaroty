package com.avtgelt.marmaroty.ui.journey

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.Stop
import com.avtgelt.marmaroty.databinding.FragmentJourneyPlanBinding
import com.avtgelt.marmaroty.databinding.ItemStationRowBinding
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.main.ListMotion
import com.avtgelt.marmaroty.ui.main.bindHomeHeader
import com.avtgelt.marmaroty.ui.onboarding.RequestPermissionActivity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/**
 * "Nereye?" (Figma selectiona 523:1243), opened from "Seyahat başlat" on the main
 * screen inside the home tab. Rows open [StationPickerSheet] (selectionb). Starting
 * a trip needs the location permission (tracking uses GPS); with "Otomatik bul" the
 * start is the nearest station on the destination's line.
 */
class JourneyPlanFragment : Fragment() {

    private companion object {
        const val TARGET_FROM = "from"
        const val TARGET_TO = "to"
        const val TARGET_NEW_EXTRA = "extra_new"
        const val TARGET_EXTRA_PREFIX = "extra_"
    }

    private var _binding: FragmentJourneyPlanBinding? = null
    private val binding get() = _binding!!
    private val viewModel: JourneyPlanViewModel by viewModels()
    private var busy = false
    /** Extra stops on screen (-1 before the first render: no motion then). */
    private var shownExtras = -1
    private var locationRequest: CancellationTokenSource? = null

    // RequestPermissionActivity is the app's existing location permission screen
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && hasLocationPermission()) {
            continueStart()
        } else {
            setBusy(false)
            toast(getString(R.string.msg_location_permission_denied))
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentJourneyPlanBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindHomeHeader(view, binding.homeHeader.root)

        setupRow(binding.rowFrom, R.drawable.ic_station_start, R.string.plan_from_title)
        setupRow(binding.rowTo, R.drawable.ic_station_destination, R.string.plan_to_title)
        binding.rowFrom.root.setOnClickListener { openSheet(TARGET_FROM) }
        binding.rowTo.root.setOnClickListener { openSheet(TARGET_TO) }
        binding.btnAddStop.setOnClickListener { openSheet(TARGET_NEW_EXTRA) }
        binding.btnStartTrip.setOnClickListener { startTrip() }

        childFragmentManager.setFragmentResultListener(StationPickerSheet.REQUEST_KEY, viewLifecycleOwner) { _, result ->
            val choice = StationChoice(
                result.getString(StationPickerSheet.RESULT_STOP_ID) ?: return@setFragmentResultListener,
                result.getString(StationPickerSheet.RESULT_LINE_ID) ?: return@setFragmentResultListener
            )
            when (val target = result.getString(StationPickerSheet.RESULT_TARGET)) {
                TARGET_FROM -> viewModel.setFrom(choice)
                TARGET_TO -> viewModel.setTo(choice)
                TARGET_NEW_EXTRA -> viewModel.addExtra(choice)
                else -> target?.removePrefix(TARGET_EXTRA_PREFIX)?.toIntOrNull()?.let { viewModel.setExtra(it, choice) }
            }
        }

        viewModel.state.observe(viewLifecycleOwner) { render(it) }
    }

    override fun onDestroyView() {
        locationRequest?.cancel()
        locationRequest = null
        shownExtras = -1
        super.onDestroyView()
        _binding = null
    }

    // ---------------------------------------------------------------- rendering

    private fun setupRow(row: ItemStationRowBinding, icon: Int, title: Int) {
        row.ivIcon.setImageResource(icon)
        row.tvTitle.setText(title)
        row.tvSubtitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ds_text_hint))
    }

    private fun render(state: JourneyPlanViewModel.State) {
        binding.rowFrom.tvSubtitle.text = state.from?.let { describe(it) } ?: getString(R.string.plan_from_auto)
        binding.rowTo.tvSubtitle.text = state.to?.let { describe(it) } ?: getString(R.string.plan_to_pick)

        // An added stop comes in with the user's "add new item" curve (removal: see tvAction)
        val oldCount = shownExtras
        val before = if (oldCount >= 0) ListMotion.snapshot(extraViews((0 until oldCount).toList())) else null

        binding.extrasContainer.removeAllViews()
        state.extras.forEachIndexed { index, choice ->
            val row = ItemStationRowBinding.inflate(layoutInflater, binding.extrasContainer, false)
            setupRow(row, R.drawable.ic_station_destination, R.string.plan_extra_title)
            row.tvSubtitle.text = describe(choice)
            row.tvAction.visibility = View.VISIBLE
            row.tvAction.setText(R.string.plan_remove_stop)
            row.tvAction.setOnClickListener {
                // The stops below fill the gap one after another, then the list is rebuilt
                val rows = (0 until binding.extrasContainer.childCount).map { binding.extrasContainer.getChildAt(it) }
                ListMotion.removeRows(rows, setOf(index), listOf(binding.btnAddStop)) {
                    if (_binding != null) viewModel.removeExtra(index)
                }
            }
            row.root.setOnClickListener { openSheet(TARGET_EXTRA_PREFIX + index) }
            row.root.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(11)
            }
            binding.extrasContainer.addView(row.root)
        }
        shownExtras = state.extras.size
        if (before != null && state.extras.size == oldCount + 1) {
            ListMotion.playAdd(before, extraViews(state.extras.indices.toList()))
        }

        binding.btnStartTrip.isEnabled = state.to != null && !busy
    }

    /** Extra-stop rows keyed by [keys] (one per row, in order) plus the dashed box. */
    private fun extraViews(keys: List<Int>): Map<Any, View> {
        val views = mutableMapOf<Any, View>("add" to binding.btnAddStop)
        keys.forEachIndexed { row, key -> binding.extrasContainer.getChildAt(row)?.let { views[key] = it } }
        return views
    }

    private fun describe(choice: StationChoice): String {
        val option = choice.option ?: return getString(R.string.plan_to_pick)
        return getString(R.string.plan_station_value, option.stop.name, getString(option.pickerLine.chipLabel))
    }

    private fun openSheet(target: String) {
        // One sheet at a time (double tap)
        if (busy || childFragmentManager.findFragmentByTag(StationPickerSheet.TAG) != null) return
        val state = viewModel.state.value ?: JourneyPlanViewModel.State()
        val hint = when {
            target.startsWith(TARGET_EXTRA_PREFIX) && target != TARGET_NEW_EXTRA ->
                target.removePrefix(TARGET_EXTRA_PREFIX).toIntOrNull()?.let { state.extras.getOrNull(it)?.lineId }
            target == TARGET_FROM -> state.from?.lineId
            else -> null
        } ?: state.to?.lineId ?: state.from?.lineId
        StationPickerSheet.newInstance(target, hint).show(childFragmentManager, StationPickerSheet.TAG)
    }

    // ---------------------------------------------------------------- starting a trip

    private fun startTrip() {
        if (busy || viewModel.state.value?.to == null) return
        setBusy(true)
        if (hasLocationPermission()) {
            continueStart()
        } else {
            permissionLauncher.launch(Intent(requireContext(), RequestPermissionActivity::class.java))
        }
    }

    private fun continueStart() {
        val state = viewModel.state.value ?: return setBusy(false)
        val fromStop = state.from?.option?.stop
        if (fromStop != null) {
            launchRoute(fromStop)
            return
        }
        val toLine = state.to?.option?.line ?: return setBusy(false)
        findLocation { location ->
            val nearest = location?.let { viewModel.nearestStopOn(toLine, it) }
            when {
                location == null -> { setBusy(false); toast(getString(R.string.plan_location_unavailable)) }
                nearest == null -> { setBusy(false); toast(getString(R.string.plan_nearest_not_found)) }
                else -> launchRoute(nearest)
            }
        }
    }

    private fun launchRoute(start: Stop) {
        when (val route = viewModel.resolveRoute(start)) {
            is JourneyPlanViewModel.Route.Problem -> {
                setBusy(false)
                toast(getString(route.message, *route.args))
            }
            is JourneyPlanViewModel.Route.Ready -> {
                val targets = route.targets.map { it.name }
                toast(getString(R.string.msg_journey_starting, route.start.name, targets.joinToString(", ")))
                startActivity(Intent(requireContext(), JourneyTrackingActivity::class.java).apply {
                    putExtra(JourneyService.EXTRA_START_STATION, route.start.name)
                    putExtra(JourneyService.EXTRA_TARGET_STATION, targets.toTypedArray())
                    putExtra("EXTRA_LINE_ID", route.line.id)
                    putExtra("EXTRA_CITY_ID", AppData.getCityIdByLineId(route.line.id))
                })
                findNavController().popBackStack()
            }
        }
    }

    @SuppressLint("MissingPermission") // only called after hasLocationPermission()
    private fun findLocation(onResult: (Location?) -> Unit) {
        val client = LocationServices.getFusedLocationProviderClient(requireActivity())
        val cancel = CancellationTokenSource().also { locationRequest = it }
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cancel.token)
            .addOnSuccessListener { location -> if (_binding != null) onResult(location) }
            .addOnFailureListener { if (_binding != null) onResult(null) }
    }

    // ---------------------------------------------------------------- helpers

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** While starting (permission screen, GPS fix) the button and rows ignore taps. */
    private fun setBusy(value: Boolean) {
        busy = value
        if (_binding != null) viewModel.state.value?.let { render(it) }
    }

    private fun toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
