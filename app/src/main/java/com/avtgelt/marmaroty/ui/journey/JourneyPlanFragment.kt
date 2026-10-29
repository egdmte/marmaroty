package com.avtgelt.marmaroty.ui.journey

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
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
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicatorSpec
import com.google.android.material.progressindicator.IndeterminateDrawable

/**
 * "Nereye?" (Figma selectiona 523:1243), opened from "Seyahat başlat" on the main
 * screen inside the home tab. Rows open [StationPickerSheet] (selectionb). Starting
 * a trip needs the location permission (tracking uses GPS); with "Otomatik bul" the
 * start is the nearest station on the destination's line.
 */
class JourneyPlanFragment : Fragment() {

    companion object {
        /** Prefill from the chat bot's "start_journey" push (station names, optional line id). */
        const val ARG_PREFILL_START = "prefill_start"
        const val ARG_PREFILL_TARGET = "prefill_target"
        const val ARG_PREFILL_LINE_ID = "prefill_line_id"

        private const val TARGET_FROM = "from"
        private const val TARGET_TO = "to"
        private const val TARGET_NEW_EXTRA = "extra_new"
        private const val TARGET_EXTRA_PREFIX = "extra_"
        // "Otomatik bul": the longest wait for a new fix, and how old a known fix may be
        private const val LOCATION_TIMEOUT_MS = 15_000L
        private const val LOCATION_MAX_AGE_MS = 60_000L
    }

    private var _binding: FragmentJourneyPlanBinding? = null
    private val binding get() = _binding!!
    private val viewModel: JourneyPlanViewModel by viewModels()
    private var busy = false
    /** Extra stops on screen (-1 before the first render: no motion then). */
    private var shownExtras = -1
    private var locationRequest: CancellationTokenSource? = null
    private var pendingPop = false
    private var detecting = false

    override fun onResume() {
        super.onResume()
        popIfPending() // the trip panel came back before the delayed pop could run
    }

    private fun popIfPending() {
        if (!pendingPop || !isAdded || parentFragmentManager.isStateSaved) return
        pendingPop = false
        findNavController().popBackStack()
    }

    // RequestPermissionActivity is the app's existing location permission screen
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && hasLocationPermission()) {
            startWithAlarmChecks()
        } else {
            setBusy(false)
            toast(getString(R.string.msg_location_permission_denied))
        }
    }

    // Android 13+: the arrival alarm reaches a locked phone only through a notification, and
    // until now only the emergency setup asked for this permission. The trip starts either way.
    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (_binding == null) return@registerForActivityResult
        warnIfAlarmCantWake()
        continueStart()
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

        applyPrefill()
        viewModel.state.observe(viewLifecycleOwner) { render(it) }
    }

    /**
     * The chat bot's push names a start and a destination (and usually the line): fill both rows
     * once. Names that don't match a station on that line are left for the user to pick.
     */
    private fun applyPrefill() {
        val args = arguments ?: return
        val start = args.getString(ARG_PREFILL_START)
        val target = args.getString(ARG_PREFILL_TARGET)
        val lineId = args.getString(ARG_PREFILL_LINE_ID)
        // Once only: a recreated view (rotation) keeps the user's own changes
        listOf(ARG_PREFILL_START, ARG_PREFILL_TARGET, ARG_PREFILL_LINE_ID).forEach { args.remove(it) }
        if (start.isNullOrBlank() || target.isNullOrBlank()) return
        val line = AppData.getLineById(lineId)
            ?: AppData.findLineByStopNames(start.trim(), target.trim()) ?: return
        fun choice(name: String) = line.stops.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
            ?.let { StationChoice(it.id, line.id) }
            ?.takeIf { it.option != null } // only lines the picker offers
        choice(start)?.let { viewModel.setFrom(it) }
        choice(target)?.let { viewModel.setTo(it) }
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

        // Detecting the start station keeps the button white (loading state); taps check busy
        binding.btnStartTrip.isEnabled = state.to != null && (!busy || detecting)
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
            startWithAlarmChecks()
        } else {
            permissionLauncher.launch(Intent(requireContext(), RequestPermissionActivity::class.java))
        }
    }

    /** Asks for notifications when Android allows asking, then starts the trip. */
    private fun startWithAlarmChecks() {
        val notificationsOn = NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()
        if (!notificationsOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        warnIfAlarmCantWake()
        continueStart()
    }

    /**
     * Without notifications, the arrival alarm and stop notices can't show on a locked phone (the
     * service's direct activity start is blocked from the background); on Android 14+ the alarm
     * also needs the full-screen permission. Says so, so nobody counts on an alarm that can't ring.
     */
    private fun warnIfAlarmCantWake() {
        val context = requireContext()
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            toast(getString(R.string.plan_alarm_notifications_off), long = true)
            return
        }
        val alarmMode = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getBoolean("pref_alarm_mode", true)
        if (alarmMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            !context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        ) {
            toast(getString(R.string.plan_alarm_full_screen_off), long = true)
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
        setDetecting(true)
        findLocation { location ->
            setDetecting(false)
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
                // Back to home only once the trip panel has risen over this page: popping at once
                // played the page slide under the rising panel (seen on the device)
                pendingPop = true
                view?.postDelayed({ popIfPending() }, resources.getInteger(R.integer.ds_motion_sheet_in).toLong())
            }
        }
    }

    /**
     * One position for "Otomatik bul". It used to wait for a fresh high-accuracy fix with no time
     * limit, so indoors or underground the start button could hang for good. Now a fix up to a
     * minute old is used at once, a new one is waited for at most [LOCATION_TIMEOUT_MS], and a
     * local timer makes sure [onResult] runs (null: "Konumunuz alınamadı") even if Play services
     * never answers.
     */
    @SuppressLint("MissingPermission") // only called after hasLocationPermission()
    private fun findLocation(onResult: (Location?) -> Unit) {
        val client = LocationServices.getFusedLocationProviderClient(requireActivity())
        val cancel = CancellationTokenSource().also { locationRequest = it }
        var answered = false
        fun answer(location: Location?) {
            if (answered) return
            answered = true
            if (_binding != null) onResult(location)
        }
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setDurationMillis(LOCATION_TIMEOUT_MS)
            .setMaxUpdateAgeMillis(LOCATION_MAX_AGE_MS)
            .build()
        client.getCurrentLocation(request, cancel.token)
            .addOnSuccessListener { answer(it) }
            .addOnFailureListener { answer(null) }
        view?.postDelayed({
            if (!answered) {
                cancel.cancel()
                answer(null)
            }
        }, LOCATION_TIMEOUT_MS + 1_000L)
    }

    // ---------------------------------------------------------------- helpers

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** While starting (permission screen, GPS fix) the button and rows ignore taps. */
    private fun setBusy(value: Boolean) {
        busy = value
        if (_binding != null) viewModel.state.value?.let { render(it) }
    }

    /**
     * Loading state while "Otomatik bul" looks for the nearest station (user request 2026-10-29):
     * the button stays white and shows a spinner and "Otomatik istasyon tespiti" instead of
     * turning grey with no explanation. Taps are still ignored ([busy]).
     */
    private fun setDetecting(value: Boolean) {
        detecting = value
        val button = _binding?.btnStartTrip ?: return
        if (value) {
            val spec = CircularProgressIndicatorSpec(requireContext(), null).apply {
                indicatorSize = dp(16)
                trackThickness = dp(2)
                indicatorInset = 0
                indicatorColors = intArrayOf(ContextCompat.getColor(requireContext(), R.color.ds_on_button_primary))
            }
            button.icon = IndeterminateDrawable.createCircularDrawable(requireContext(), spec)
            button.iconTint = null
            button.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            button.iconPadding = dp(8)
            button.setText(R.string.plan_detecting_station)
        } else {
            button.icon = null
            button.setText(R.string.main_start_trip)
        }
        viewModel.state.value?.let { render(it) }
    }

    private fun toast(text: String, long: Boolean = false) =
        Toast.makeText(requireContext(), text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
