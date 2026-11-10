package com.avtgelt.marmaroty.ui.journey

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.ColorRes
import androidx.core.animation.doOnEnd
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.data.JourneyRepository
import com.avtgelt.marmaroty.data.Line
import com.avtgelt.marmaroty.data.Stop
import com.avtgelt.marmaroty.data.automation.AutomationEvaluator
import com.avtgelt.marmaroty.data.automation.AutomationRepository
import com.avtgelt.marmaroty.data.automation.AutomationRule
import com.avtgelt.marmaroty.databinding.FragmentJourneyPlanBinding
import com.avtgelt.marmaroty.databinding.ItemStationRowBinding
import com.avtgelt.marmaroty.databinding.ViewPlanInfoBinding
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.main.DsDialog
import com.avtgelt.marmaroty.ui.main.ListMotion
import com.avtgelt.marmaroty.ui.main.Motion
import com.avtgelt.marmaroty.ui.main.bindHomeHeader
import com.avtgelt.marmaroty.ui.main.pressScale
import com.avtgelt.marmaroty.ui.onboarding.RequestPermissionActivity
import com.avtgelt.marmaroty.platform.CurrentLocation
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicatorSpec
import com.google.android.material.progressindicator.IndeterminateDrawable
import kotlin.random.Random

/**
 * "Nereye?" (Figma selectiona 523:1243), opened from "Seyahat başlat" on the main
 * screen inside the home tab. Rows open [StationPickerSheet] (selectionb). Starting
 * a trip needs the location permission (tracking uses GPS); with "Otomatik bul" the
 * start is the nearest station on the destination's line.
 *
 * When an automation can't run on the chosen route, "Seyahati başlat" first slides in the
 * warning (Figma 523:1313) and, from its "Düzenle →", that automation's settings (523:1364);
 * "Seyahati başlat" there starts the trip anyway. "Kayıtlı rotalara ekle" saves the route
 * (user, 2026-11-01: then it fades out and leaves the start button).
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
        private const val TARGET_NEW_TRANSFER = "transfer_new"
        private const val TARGET_TRANSFER_PREFIX = "transfer_"
        // "Otomatik bul": the longest wait for a new fix, and how old a known fix may be
        private const val LOCATION_TIMEOUT_MS = 15_000L
        private const val LOCATION_MAX_AGE_MS = 60_000L
        // How long the saved check (and then the grey pill) stays before the next step
        private const val SAVE_HOLD_MS = 400L
    }

    private var _binding: FragmentJourneyPlanBinding? = null
    private val binding get() = _binding!!
    private val viewModel: JourneyPlanViewModel by viewModels()
    private var busy = false
    /** Extra stops on screen (-1 before the first render: no motion then). */
    private var shownExtras = -1
    private var shownTransfers = -1
    /** Cancels the "Otomatik bul" position request still running. */
    private var locationRequest: (() -> Unit)? = null
    private var pendingPop = false
    private var detecting = false

    /** What shows above the buttons: the plan, the automation warning, or one automation's settings. */
    private enum class Page { PLAN, WARNING, SETTINGS }
    private var page = Page.PLAN
    /** The route "Seyahati başlat" resolved while the warning pages are open; they start or save it. */
    private var pendingRoute: JourneyPlanViewModel.Route.Ready? = null
    private var unsupported: List<AutomationRule> = emptyList()
    /** The warning page on screen (one of two, so the next one can slide in); null on the plan. */
    private var shownInfo: ViewPlanInfoBinding? = null
    /** "Kayıtlı rotalara ekle" is playing its save animation (taps ignored until it ends). */
    private var saving = false
    /** The plan saved with "Otomatik bul" (no start to compare), so the button stays hidden for it. */
    private var savedPlan: JourneyPlanViewModel.State? = null
    /** Continues a save that had to ask for the location permission first. */
    private var afterSavePermission: ((Boolean) -> Unit)? = null

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (page == Page.SETTINGS) showWarning(back = true) else showPlan()
        }
    }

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
            warn(getString(R.string.msg_location_permission_denied))
        }
    }

    private val savePermissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val next = afterSavePermission ?: return@registerForActivityResult
        afterSavePermission = null
        next(result.resultCode == Activity.RESULT_OK && hasLocationPermission())
    }

    // Android 13+: the arrival alarm reaches a locked phone only through a notification, and
    // until now only the emergency setup asked for this permission. The trip starts either way.
    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (_binding == null) return@registerForActivityResult
        warnIfAlarmCantWake { continueStart() }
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
        binding.btnAddStop.setOnClickListener { openAddSheet() }
        childFragmentManager.setFragmentResultListener(AddStopSheet.REQUEST_KEY, viewLifecycleOwner) { _, result ->
            when (result.getString(AddStopSheet.RESULT_KIND)) {
                AddStopSheet.KIND_STOP -> openSheet(TARGET_NEW_EXTRA)
                AddStopSheet.KIND_TRANSFER -> openTransferSheet(TARGET_NEW_TRANSFER, viewModel.state.value?.transfers?.size ?: 0)
            }
        }
        binding.btnStartTrip.setOnClickListener { onStartClicked() }
        binding.btnSaveRoute.setOnClickListener { saveRoute() }
        binding.btnStartTrip.pressScale()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)

        childFragmentManager.setFragmentResultListener(StationPickerSheet.REQUEST_KEY, viewLifecycleOwner) { _, result ->
            val choice = StationChoice(
                result.getString(StationPickerSheet.RESULT_STOP_ID) ?: return@setFragmentResultListener,
                result.getString(StationPickerSheet.RESULT_LINE_ID) ?: return@setFragmentResultListener
            )
            when (val target = result.getString(StationPickerSheet.RESULT_TARGET)) {
                TARGET_FROM -> viewModel.setFrom(choice)
                TARGET_TO -> viewModel.setTo(choice)
                TARGET_NEW_EXTRA -> viewModel.addExtra(choice)
                TARGET_NEW_TRANSFER -> viewModel.addTransfer(choice)
                else -> when {
                    target?.startsWith(TARGET_TRANSFER_PREFIX) == true ->
                        target.removePrefix(TARGET_TRANSFER_PREFIX).toIntOrNull()?.let { viewModel.setTransfer(it, choice) }
                    else -> target?.removePrefix(TARGET_EXTRA_PREFIX)?.toIntOrNull()?.let { viewModel.setExtra(it, choice) }
                }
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
        locationRequest?.invoke()
        locationRequest = null
        shownExtras = -1
        shownTransfers = -1
        page = Page.PLAN
        pendingRoute = null
        shownInfo = null
        saving = false
        afterSavePermission = null
        super.onDestroyView()
        _binding = null
    }

    // ---------------------------------------------------------------- rendering

    private fun setupRow(row: ItemStationRowBinding, icon: Int, title: Int) {
        row.ivIcon.setImageResource(icon)
        row.tvTitle.setText(title)
        // 2026-11-10 build: on this screen the row's first line is a small label and the second
        // the value, so the sizes flip (the shared row is 15sp Medium over 13sp Regular)
        val context = requireContext()
        row.tvTitle.textSize = 13f
        row.tvTitle.typeface = ResourcesCompat.getFont(context, R.font.haskoy_regular)
        row.tvTitle.setTextColor(ContextCompat.getColor(context, R.color.ds_text_label))
        row.tvSubtitle.textSize = 15f
        row.tvSubtitle.typeface = ResourcesCompat.getFont(context, R.font.haskoy_medium)
        row.tvSubtitle.maxLines = 1
        row.tvSubtitle.setTextColor(ContextCompat.getColor(context, R.color.ds_text_hint))
    }

    /** A chosen station is white ("Bostancı · Marmaray"); the placeholder stays the hint grey. */
    private fun bindValue(row: ItemStationRowBinding, choice: StationChoice?, placeholder: Int) {
        val option = choice?.option
        row.tvSubtitle.text = if (option != null) {
            getString(R.string.plan_station_short, option.stop.name, getString(option.pickerLine.chipLabel))
        } else getString(placeholder)
        row.tvSubtitle.setTextColor(
            ContextCompat.getColor(requireContext(), if (option != null) R.color.ds_text_primary else R.color.ds_text_hint)
        )
    }

    /** "Marmaray · 9 durak · alarm Yenikapı durağında" under the two rows, once a destination is chosen. */
    private fun renderSummary(state: JourneyPlanViewModel.State) {
        val to = state.to?.option
        if (to == null) {
            binding.tvPlanSummary.visibility = View.INVISIBLE
            return
        }
        val lineName = getString(to.pickerLine.chipLabel)
        val from = state.from?.option
        val stops = if (from != null && from.line.id == to.line.id) {
            val a = to.line.stops.indexOfFirst { it.id == from.stop.id }
            val b = to.line.stops.indexOfFirst { it.id == to.stop.id }
            if (a >= 0 && b >= 0 && a != b) kotlin.math.abs(a - b) else 0
        } else 0
        // The line's name is already on both rows: with a stop count, the count alone
        val first = if (stops > 0) resources.getQuantityString(R.plurals.route_stops, stops, stops) else lineName
        val text = getString(R.string.plan_summary, first, to.stop.name)
        val summary = binding.tvPlanSummary
        if (summary.visibility != View.VISIBLE) {
            summary.text = text
            summary.visibility = View.VISIBLE
            summary.alpha = 0f
            Motion.animator(summary, R.interpolator.ds_selection, R.integer.ds_motion_selection) { summary.alpha = it.coerceIn(0f, 1f) }.start()
        } else {
            Motion.slideSwap(summary, text, R.interpolator.ds_digit_change, R.integer.ds_motion_digit, dp(12).toFloat())
        }
    }

    private fun render(state: JourneyPlanViewModel.State) {
        bindValue(binding.rowFrom, state.from, R.string.plan_from_auto)
        bindValue(binding.rowTo, state.to, R.string.plan_to_pick)
        // The rail between the two circles is drawn once a destination is chosen (not on the first show)
        binding.railFromTo.setLinked(state.to?.option != null, animate = shownExtras >= 0)
        renderSummary(state)

        // An added stop comes in with the user's "add new item" curve (removal: see tvAction)
        val oldCount = shownExtras
        val before = if (oldCount >= 0) ListMotion.snapshot(extraViews((0 until oldCount).toList())) else null

        binding.extrasContainer.removeAllViews()
        state.extras.forEachIndexed { index, choice ->
            val row = ItemStationRowBinding.inflate(layoutInflater, binding.extrasContainer, false)
            setupRow(row, R.drawable.ic_station_destination, R.string.plan_extra_title)
            row.tvSubtitle.text = describe(choice)
            row.tvSubtitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ds_text_primary))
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
        renderTransfers(state)

        // Detecting the start station keeps the button lit (loading state); taps check busy
        binding.btnStartTrip.isEnabled = state.to != null && (!busy || detecting)
        renderSave()
    }

    /**
     * Planned transfers: the station after each change of trains, with the transfer icon (user,
     * 2026-11-01: "their station will be theoretically their station after transfers").
     */
    private fun renderTransfers(state: JourneyPlanViewModel.State) {
        val oldCount = shownTransfers
        val before = if (oldCount >= 0) ListMotion.snapshot(transferViews((0 until oldCount).toList())) else null
        binding.transfersContainer.removeAllViews()
        state.transfers.forEachIndexed { index, choice ->
            val row = ItemStationRowBinding.inflate(layoutInflater, binding.transfersContainer, false)
            setupRow(row, R.drawable.ic_transfer_leg, R.string.plan_transfer_title)
            row.tvSubtitle.text = describe(choice)
            row.tvSubtitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ds_text_primary))
            row.tvAction.visibility = View.VISIBLE
            row.tvAction.setText(R.string.plan_remove_stop)
            row.tvAction.setOnClickListener {
                val rows = (0 until binding.transfersContainer.childCount).map { binding.transfersContainer.getChildAt(it) }
                ListMotion.removeRows(rows, setOf(index), listOf(binding.btnAddStop)) {
                    if (_binding != null) viewModel.removeTransfer(index)
                }
            }
            row.root.setOnClickListener { openTransferSheet(TARGET_TRANSFER_PREFIX + index, index) }
            row.root.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(11)
            }
            binding.transfersContainer.addView(row.root)
        }
        shownTransfers = state.transfers.size
        if (before != null && state.transfers.size == oldCount + 1) {
            ListMotion.playAdd(before, transferViews(state.transfers.indices.toList()))
        }
    }

    private fun transferViews(keys: List<Int>): Map<Any, View> {
        val views = mutableMapOf<Any, View>("add" to binding.btnAddStop)
        keys.forEachIndexed { row, key -> binding.transfersContainer.getChildAt(row)?.let { views[key] = it } }
        return views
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

    private fun openAddSheet() {
        if (busy || childFragmentManager.findFragmentByTag(AddStopSheet.TAG) != null ||
            childFragmentManager.findFragmentByTag(StationPickerSheet.TAG) != null) return
        AddStopSheet().show(childFragmentManager, AddStopSheet.TAG)
    }

    /**
     * The station sheet for planned transfer [index]: only the lines that stop where the
     * previous leg ends. Needs that station first, and says so when no other line stops there.
     */
    private fun openTransferSheet(target: String, index: Int) {
        if (busy || childFragmentManager.findFragmentByTag(StationPickerSheet.TAG) != null) return
        val point = viewModel.transferPoint(index)?.option
            ?: return warn(getString(R.string.plan_transfer_needs_destination))
        if (StationCatalog.transferOptions(point.stop.name, point.line.id).isEmpty()) {
            return warn(getString(R.string.plan_transfer_none, point.stop.name))
        }
        val hint = viewModel.state.value?.transfers?.getOrNull(index)?.lineId
        StationPickerSheet.newTransfer(target, point.stop.name, point.line.id, hint).show(childFragmentManager, StationPickerSheet.TAG)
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

    private fun onStartClicked() {
        // A save in progress may be finding the location too; let it finish first
        if (saving) return
        val route = pendingRoute
        if (page == Page.PLAN || route == null) {
            startTrip()
        } else if (!busy) {
            // The warning was seen: start the resolved route as it is
            setBusy(true)
            go(route)
        }
    }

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
        warnIfAlarmCantWake { continueStart() }
    }

    /**
     * Without notifications, the arrival alarm and stop notices can't show on a locked phone (the
     * service's direct activity start is blocked from the background); on Android 14+ the alarm
     * also needs the full-screen permission. Says so, so nobody counts on an alarm that can't ring.
     * A dialog now (it was a toast that flashed as the trip panel opened); the trip starts with its
     * "Tamam" ([then]).
     */
    private fun warnIfAlarmCantWake(then: () -> Unit) {
        val context = requireContext()
        val alarmMode = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getBoolean("pref_alarm_mode", true)
        val problem = when {
            !NotificationManagerCompat.from(context).areNotificationsEnabled() -> R.string.plan_alarm_notifications_off
            alarmMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                !context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent() -> R.string.plan_alarm_full_screen_off
            else -> return then()
        }
        warn(getString(problem)) { if (_binding != null) then() }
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
                location == null -> { setBusy(false); warn(getString(R.string.plan_location_unavailable)) }
                nearest == null -> { setBusy(false); warn(getString(R.string.plan_nearest_not_found)) }
                else -> launchRoute(nearest)
            }
        }
    }

    private fun launchRoute(start: Stop) {
        when (val route = viewModel.resolveRoute(start)) {
            is JourneyPlanViewModel.Route.Problem -> {
                setBusy(false)
                warn(getString(route.message, *route.args))
            }
            is JourneyPlanViewModel.Route.Ready -> {
                val rules = AutomationRepository.getInstance(requireContext()).rules.value
                unsupported = AutomationEvaluator.unsupportedOn(rules, legsToCheck(route))
                if (unsupported.isEmpty()) {
                    go(route)
                } else {
                    setBusy(false)
                    pendingRoute = route
                    showWarning(back = false)
                }
            }
        }
    }

    private fun go(route: JourneyPlanViewModel.Route.Ready) {
        val targets = route.targets.map { it.name }
        val shown = targets + route.legs.map { it.target.name }
        toast(getString(R.string.msg_journey_starting, route.start.name, shown.joinToString(", ")))
        startActivity(Intent(requireContext(), JourneyTrackingActivity::class.java).apply {
            putExtra(JourneyService.EXTRA_START_STATION, route.start.name)
            putExtra(JourneyService.EXTRA_TARGET_STATION, targets.toTypedArray())
            putExtra("EXTRA_LINE_ID", route.line.id)
            putExtra("EXTRA_CITY_ID", AppData.getCityIdByLineId(route.line.id))
            if (route.legs.isNotEmpty()) {
                putExtra(JourneyService.EXTRA_NEXT_LEGS, route.legs.map { "${it.line.id}\t${it.start.name}\t${it.target.name}" }.toTypedArray())
            }
        })
        // Back to home only once the trip panel has risen over this page: popping at once
        // played the page slide under the rising panel (seen on the device)
        pendingPop = true
        view?.postDelayed({ popIfPending() }, resources.getInteger(R.integer.ds_motion_sheet_in).toLong())
    }

    /** Every leg of the journey, as the automation check needs them. */
    private fun legsToCheck(route: JourneyPlanViewModel.Route.Ready): List<AutomationEvaluator.Leg> {
        val legs = listOf(Triple(route.line, route.start, route.targets.last())) +
            route.legs.map { Triple(it.line, it.start, it.target) }
        return legs.mapIndexed { i, (line, start, end) ->
            AutomationEvaluator.Leg(
                stopIds(line, start, end),
                line.stops.filter { it.transferLines.isNotEmpty() }.map { it.id }.toSet(),
                endsInTransfer = i < legs.lastIndex
            )
        }
    }

    /** The stops a leg passes, start first: the same slice of the line JourneyService takes. */
    private fun stopIds(line: Line, start: Stop, end: Stop): List<String> {
        val ids = line.stops.map { it.id }
        val from = ids.indexOf(start.id)
        val to = ids.indexOf(end.id)
        if (from < 0 || to < 0) return emptyList()
        return if (from <= to) ids.subList(from, to + 1) else ids.subList(to, from + 1).reversed()
    }

    // ---------------------------------------------------------------- automation warning

    private fun showWarning(back: Boolean) {
        val info = nextInfo()
        page = Page.WARNING
        info.tvInfoTitle.setText(R.string.automa_list_title)
        info.tvInfoDescription.setText(R.string.automa_unsupported_desc)
        info.infoRows.removeAllViews()
        unsupported.forEachIndexed { index, rule ->
            // The same row as the Automations tab list
            val row = ItemStationRowBinding.inflate(layoutInflater, info.infoRows, false)
            row.ivIcon.setImageResource(R.drawable.ic_automations)
            row.tvTitle.text = rule.name
            row.tvSubtitle.setText(R.string.automa_list_edit)
            row.root.setOnClickListener { showSettings(rule.id) }
            row.root.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (index > 0) topMargin = dp(11)
            }
            info.infoRows.addView(row.root)
        }
        slideTo(info, forward = !back)
    }

    private fun showSettings(ruleId: String) {
        // A tap on a row that is already sliding away does nothing
        if (page != Page.WARNING) return
        val rule = AutomationRepository.getInstance(requireContext()).rules.value.firstOrNull { it.id == ruleId } ?: return
        val info = nextInfo()
        page = Page.SETTINGS
        info.tvInfoTitle.text = getString(R.string.automa_rule_settings_title, rule.name)
        info.tvInfoDescription.setText(R.string.automa_rule_settings_desc)
        info.infoRows.removeAllViews()
        // 523:1364 draws the setting as a row without the circle
        val row = ItemStationRowBinding.inflate(layoutInflater, info.infoRows, false)
        row.circle.visibility = View.GONE
        (row.tvTitle.layoutParams as ViewGroup.MarginLayoutParams).marginStart = 0
        row.tvTitle.setText(R.string.automa_report_unsupported)
        bindReportRow(row, rule)
        // 523:1364 sets it 3dp lower under the text than 523:1313 sets its rows (measured on the phone)
        row.root.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(3)
        }
        info.infoRows.addView(row.root)
        slideTo(info, forward = true)
    }

    /** "Kapat →" turns the warning off for this automation, "Aç →" back on (saved at once). */
    private fun bindReportRow(row: ItemStationRowBinding, rule: AutomationRule) {
        row.tvSubtitle.setText(if (rule.reportsUnsupported) R.string.automa_setting_turn_off else R.string.automa_setting_turn_on)
        row.root.setOnClickListener {
            val repo = AutomationRepository.getInstance(requireContext())
            val current = repo.rules.value.firstOrNull { it.id == rule.id } ?: return@setOnClickListener
            val updated = current.copy(reportUnsupported = !current.reportsUnsupported)
            repo.addOrUpdateRule(updated)
            bindReportRow(row, updated)
        }
    }

    private fun showPlan() {
        if (page == Page.PLAN) return
        page = Page.PLAN
        pendingRoute = null
        unsupported = emptyList()
        val leaving = shownInfo?.root
        shownInfo = null
        backCallback.isEnabled = false
        if (leaving != null) slide(leaving, binding.scroll, forward = false)
        renderSave()
    }

    private fun nextInfo(): ViewPlanInfoBinding =
        if (shownInfo === binding.infoPageA) binding.infoPageB else binding.infoPageA

    private fun slideTo(info: ViewPlanInfoBinding, forward: Boolean) {
        val leaving = shownInfo?.root ?: binding.scroll
        shownInfo = info
        backCallback.isEnabled = true
        info.root.scrollTo(0, 0)
        slide(leaving, info.root, forward)
        renderSave()
    }

    /** The page slide the nav bar tabs use: [entering] comes in from the right when [forward]. */
    private fun slide(leaving: View, entering: View, forward: Boolean) {
        val context = requireContext()
        leaving.clearAnimation()
        entering.clearAnimation()
        entering.visibility = View.VISIBLE
        entering.startAnimation(AnimationUtils.loadAnimation(context,
            if (forward) R.anim.ds_page_enter_from_right else R.anim.ds_page_enter_from_left))
        leaving.startAnimation(AnimationUtils.loadAnimation(context,
            if (forward) R.anim.ds_page_exit_to_left else R.anim.ds_page_exit_to_right).apply {
            setAnimationListener(object : Animation.AnimationListener {
                override fun onAnimationStart(animation: Animation) {}
                override fun onAnimationRepeat(animation: Animation) {}
                override fun onAnimationEnd(animation: Animation) {
                    // Unless a quick back/forward brought it back in the meantime
                    if (_binding != null && leaving !== (shownInfo?.root ?: binding.scroll)) leaving.visibility = View.GONE
                }
            })
        })
    }

    // ---------------------------------------------------------------- saving the route

    /**
     * Shown once a destination is picked (user, 2026-11-01: on the selection page too, not only the
     * warning pages) and hidden for a route that is already saved. With "Otomatik bul" the start is
     * only known after a location fix, so there it hides once this plan was saved here.
     */
    private fun renderSave() {
        val box = _binding?.saveRouteBox ?: return
        if (saving) return
        val show = when (val route = pendingRoute) {
            null -> {
                val state = viewModel.state.value
                val start = state?.from?.option?.stop
                when {
                    state?.to?.option == null -> false
                    // Saved routes are one line; a journey with transfers isn't saved
                    state.transfers.isNotEmpty() -> false
                    start == null -> state != savedPlan
                    else -> (viewModel.resolveRoute(start) as? JourneyPlanViewModel.Route.Ready)?.let { !isSaved(it) } ?: false
                }
            }
            else -> route.legs.isEmpty() && !isSaved(route)
        }
        val shown = box.visibility == View.VISIBLE
        if (show && !shown) {
            resetSaveBox()
            box.visibility = View.VISIBLE
            box.alpha = 0f
            Motion.animator(box, R.interpolator.ds_selection, R.integer.ds_motion_selection) { box.alpha = it.coerceIn(0f, 1f) }.start()
        } else if (!show && shown) {
            box.visibility = View.GONE
        }
    }

    private fun isSaved(route: JourneyPlanViewModel.Route.Ready): Boolean {
        val targets = route.targets.map { it.name }
        return JourneyRepository(requireContext()).isSaved(route.start.name, targets.last(), targets.dropLast(1))
    }

    /**
     * The user's frames: the label leaves, the spinner turns for 1-2 s (the save itself is instant;
     * the wait reads as work being done, user's request), then the check, then the pill greys out
     * and fades away. A failed save (free limit, no location) brings the label back instead.
     */
    private fun saveRoute() {
        if (busy || saving) return
        val plan = viewModel.state.value ?: return
        if (pendingRoute == null && plan.to?.option == null) return
        saving = true
        playSaveStart()
        val spinUntil = SystemClock.uptimeMillis() + Random.nextLong(1_000L, 2_001L)
        routeToSave { route, problem ->
            if (_binding == null) return@routeToSave
            val result = route?.let { store(it) }
            binding.saveRouteBox.postDelayed({
                if (_binding == null) return@postDelayed
                when (result) {
                    JourneyRepository.SaveJourneyResult.SAVED, JourneyRepository.SaveJourneyResult.DUPLICATE -> {
                        if (pendingRoute == null && plan.from == null) savedPlan = plan
                        playSaveDone()
                    }
                    JourneyRepository.SaveJourneyResult.LIMIT_REACHED -> {
                        warn(getString(R.string.msg_saved_journey_limit_reached, JourneyRepository.MAX_FREE_SAVED_JOURNEYS.toString()))
                        playSaveUndo()
                    }
                    null -> {
                        problem?.let { warn(it) }
                        playSaveUndo()
                    }
                }
            }, (spinUntil - SystemClock.uptimeMillis()).coerceAtLeast(0L))
        }
    }

    /** The route to save: the resolved one on the warning pages, else the plan's (finding the start for "Otomatik bul"). */
    private fun routeToSave(onResult: (JourneyPlanViewModel.Route.Ready?, String?) -> Unit) {
        pendingRoute?.let { return onResult(it, null) }
        val state = viewModel.state.value ?: return onResult(null, null)
        fun resolve(start: Stop) = when (val route = viewModel.resolveRoute(start)) {
            is JourneyPlanViewModel.Route.Ready -> onResult(route, null)
            is JourneyPlanViewModel.Route.Problem -> onResult(null, getString(route.message, *route.args))
        }
        state.from?.option?.stop?.let { return resolve(it) }
        val toLine = state.to?.option?.line ?: return onResult(null, null)
        fun locate() = findLocation { location ->
            val nearest = location?.let { viewModel.nearestStopOn(toLine, it) }
            when {
                location == null -> onResult(null, getString(R.string.plan_location_unavailable))
                nearest == null -> onResult(null, getString(R.string.plan_nearest_not_found))
                else -> resolve(nearest)
            }
        }
        if (hasLocationPermission()) {
            locate()
        } else {
            afterSavePermission = { granted ->
                if (granted) locate() else onResult(null, getString(R.string.msg_location_permission_denied))
            }
            savePermissionLauncher.launch(Intent(requireContext(), RequestPermissionActivity::class.java))
        }
    }

    private fun store(route: JourneyPlanViewModel.Route.Ready): JourneyRepository.SaveJourneyResult {
        val context = requireContext()
        val targets = route.targets.map { it.name }
        val isPro = runCatching { BillingRepository(context).getLocalPlan() != "free" }.getOrDefault(false)
        return JourneyRepository(context).saveJourney(route.start.name, targets.last(), targets.dropLast(1), route.line.id, isPro)
    }

    /** Frames 1-3: the label slides right and fades while the spinner comes in from beyond the left edge. */
    private fun playSaveStart() {
        val label = binding.tvSaveLabel
        val spinner = binding.ivSaveSpinner
        spinner.setImageDrawable(detectionSpinner(R.color.ds_on_button_quiet))
        spinner.visibility = View.VISIBLE
        // Measured on the frames: when the label is 19dp right of centre the spinner is 102dp left
        val labelTravel = dp(40).toFloat()
        val spinnerTravel = dp(195).toFloat()
        Motion.animator(label, R.interpolator.ds_page_slide, R.integer.ds_motion_page) { f ->
            label.translationX = labelTravel * f
            label.alpha = (1f - f).coerceIn(0f, 1f)
            spinner.translationX = -spinnerTravel * (1f - f)
            spinner.alpha = f.coerceIn(0f, 1f)
        }.start()
    }

    /** The save didn't happen: the same move backwards. */
    private fun playSaveUndo() {
        val label = binding.tvSaveLabel
        val spinner = binding.ivSaveSpinner
        val labelTravel = dp(40).toFloat()
        val spinnerTravel = dp(195).toFloat()
        Motion.animator(label, R.interpolator.ds_page_slide, R.integer.ds_motion_page) { f ->
            label.translationX = labelTravel * (1f - f)
            label.alpha = f.coerceIn(0f, 1f)
            spinner.translationX = -spinnerTravel * f
            spinner.alpha = (1f - f).coerceIn(0f, 1f)
        }.apply {
            doOnEnd {
                if (_binding == null) return@doOnEnd
                resetSaveBox()
                saving = false
            }
        }.start()
    }

    /**
     * Frames 4-6: the spinner leaves upward as the check rises in (the departure-board swap), then
     * the pill turns #3D3D3D with the check sinking into it, and the pill fades away.
     */
    private fun playSaveDone() {
        val box = binding.saveRouteBox
        val spinner = binding.ivSaveSpinner
        val check = binding.ivSaveCheck
        val pill = binding.btnSaveRoute
        val context = requireContext()
        val rise = dp(20).toFloat()
        check.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.ds_on_button_quiet))
        check.visibility = View.VISIBLE
        val swap = Motion.animator(check, R.interpolator.ds_digit_change, R.integer.ds_motion_digit) { f ->
            spinner.translationY = -rise * f
            spinner.alpha = (1f - f).coerceIn(0f, 1f)
            check.translationY = rise * (1f - f)
            check.alpha = f.coerceIn(0f, 1f)
        }
        swap.doOnEnd {
            if (_binding == null) return@doOnEnd
            spinner.visibility = View.INVISIBLE
            // Named for the old white pill; since 2026-11-10 it starts quiet (#1F1F1F) with light content
            val white = ContextCompat.getColor(context, R.color.ds_button_quiet)
            val grey = ContextCompat.getColor(context, R.color.ds_route_saved_bg)
            val black = ContextCompat.getColor(context, R.color.ds_on_button_quiet)
            val sunk = ContextCompat.getColor(context, R.color.ds_on_route_saved)
            box.postDelayed({
                if (_binding == null) return@postDelayed
                Motion.animator(pill, R.interpolator.ds_selection, R.integer.ds_motion_selection) { f ->
                    pill.backgroundTintList = ColorStateList.valueOf(Motion.lerpColor(white, grey, f))
                    check.imageTintList = ColorStateList.valueOf(Motion.lerpColor(black, sunk, f))
                }.apply {
                    doOnEnd {
                        if (_binding == null) return@doOnEnd
                        Motion.animator(box, R.interpolator.ds_selection, R.integer.ds_motion_selection, delay = SAVE_HOLD_MS) { f ->
                            box.alpha = (1f - f).coerceIn(0f, 1f)
                        }.apply {
                            doOnEnd {
                                if (_binding == null) return@doOnEnd
                                box.visibility = View.GONE
                                saving = false
                                renderSave()
                            }
                        }.start()
                    }
                }.start()
            }, SAVE_HOLD_MS)
        }
        swap.start()
    }

    /** Back to the plain pill with its label (before it shows again). */
    private fun resetSaveBox() {
        val b = _binding ?: return
        b.saveRouteBox.alpha = 1f
        b.btnSaveRoute.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.ds_button_quiet))
        b.tvSaveLabel.translationX = 0f
        b.tvSaveLabel.alpha = 1f
        b.ivSaveSpinner.visibility = View.INVISIBLE
        b.ivSaveSpinner.setImageDrawable(null)
        b.ivSaveSpinner.translationX = 0f
        b.ivSaveSpinner.translationY = 0f
        b.ivSaveCheck.visibility = View.INVISIBLE
        b.ivSaveCheck.translationY = 0f
    }

    /**
     * Material's indeterminate spinner, 16dp with a 2dp line: the "Otomatik istasyon tespiti" one, which
     * the save uses too (user, 2026-11-01). [color] is the text colour of the button it sits on.
     */
    private fun detectionSpinner(@ColorRes color: Int): IndeterminateDrawable<*> {
        val context = requireContext()
        val spec = CircularProgressIndicatorSpec(context, null).apply {
            indicatorSize = dp(16)
            trackThickness = dp(2)
            indicatorInset = 0
            indicatorColors = intArrayOf(ContextCompat.getColor(context, color))
        }
        return IndeterminateDrawable.createCircularDrawable(context, spec)
    }

    /**
     * One position for "Otomatik bul". It used to wait for a fresh high-accuracy fix with no time
     * limit, so indoors or underground the start button could hang for good. Now a fix up to a
     * minute old is used at once, a new one is waited for at most [LOCATION_TIMEOUT_MS], and a
     * local timer makes sure [onResult] runs (null: "Konumunuz alınamadı") even if the location
     * provider never answers.
     */
    @SuppressLint("MissingPermission") // only called after hasLocationPermission()
    private fun findLocation(onResult: (Location?) -> Unit) {
        var answered = false
        fun answer(location: Location?) {
            if (answered) return
            answered = true
            if (_binding != null) onResult(location)
        }
        val cancel = CurrentLocation.find(requireActivity(), LOCATION_TIMEOUT_MS, LOCATION_MAX_AGE_MS) { answer(it) }
        locationRequest = cancel
        view?.postDelayed({
            if (!answered) {
                cancel()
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
            button.icon = detectionSpinner(R.color.ds_on_button_primary)
            button.iconTint = null
            button.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            button.iconPadding = dp(8)
            button.setText(R.string.plan_detecting_station)
        } else {
            button.icon = null
            button.setText(R.string.plan_start_trip)
        }
        viewModel.state.value?.let { render(it) }
    }

    private fun toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

    /** Problems with the plan (location, route, free limit) are dialogs, not toasts (user, 2026-11-01). */
    private fun warn(text: String, then: (() -> Unit)? = null) =
        DsDialog.notice(requireContext(), text, warning = true, onClose = then)

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
