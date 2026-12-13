package com.avtgelt.marmaroty.ui.automation

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.automation.AutomationChain
import com.avtgelt.marmaroty.data.automation.AutomationEvaluator
import com.avtgelt.marmaroty.data.automation.AutomationRepository
import com.avtgelt.marmaroty.data.automation.AutomationRule
import com.avtgelt.marmaroty.data.automation.AutomationStep
import com.avtgelt.marmaroty.data.automation.StepKind
import com.avtgelt.marmaroty.databinding.ActivityAutomationEditorBinding
import com.avtgelt.marmaroty.databinding.ItemAutomationStepBinding
import com.avtgelt.marmaroty.ui.journey.StationCatalog
import com.avtgelt.marmaroty.ui.journey.StationPickerSheet
import com.avtgelt.marmaroty.ui.main.DsDialog
import com.avtgelt.marmaroty.ui.main.ListMotion
import com.avtgelt.marmaroty.ui.main.Motion
import androidx.core.animation.doOnEnd
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Automation editor (user's screenshots "Otomasyon düzenleniyor"). Works like "Nereye?":
 * the dashed box opens the step sheet, a picked block becomes a row, and a row whose setting
 * is still empty is red; tapping it picks the setting (stations use the station sheet).
 * Chain rules are in AutomationChain. "Kaydet" saves once the chain is complete and every
 * setting is filled; the phone's back button leaves without saving (as the page says).
 * Long-pressing a step removes it (not designed yet).
 */
class AutomationEditorActivity : BaseActivity() {

    companion object {
        private const val EXTRA_NAME = "name"
        private const val EXTRA_RULE_ID = "ruleId"
        private const val STATE_STEPS = "steps"
        private const val STATION_TARGET_PREFIX = "step_"
        private const val KEY_ADD_BOX = "add"

        /** A new automation named on the name page. */
        fun newAutomation(context: Context, name: String) =
            Intent(context, AutomationEditorActivity::class.java).putExtra(EXTRA_NAME, name)

        /** An existing automation ("Düzenle →" on the list). */
        fun editAutomation(context: Context, ruleId: String) =
            Intent(context, AutomationEditorActivity::class.java).putExtra(EXTRA_RULE_ID, ruleId)
    }

    private lateinit var binding: ActivityAutomationEditorBinding
    private val repository by lazy { AutomationRepository.getInstance(applicationContext) }
    private val gson = Gson()
    private var existing: AutomationRule? = null
    private var steps: List<AutomationStep> = emptyList()
    private var saving = false
    private var checking = false
    // Where the logic error found on Kaydet is: those triggers show red until the steps change
    private var conflicts: Set<Int> = emptySet()
    private var conflictsFor: List<AutomationStep>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        binding = ActivityAutomationEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyInsets()

        val ruleId = intent.getStringExtra(EXTRA_RULE_ID)
        existing = ruleId?.let { id -> repository.rules.value.firstOrNull { it.id == id } }
        if (ruleId != null && existing == null) {
            finish() // deleted meanwhile
            return
        }
        if (existing == null && intent.getStringExtra(EXTRA_NAME).isNullOrBlank()) {
            finish()
            return
        }
        steps = savedInstanceState?.getString(STATE_STEPS)?.let {
            gson.fromJson<List<AutomationStep>>(it, object : TypeToken<List<AutomationStep>>() {}.type)
        } ?: existing?.steps.orEmpty()

        supportFragmentManager.setFragmentResultListener(AutomationStepSheet.REQUEST_KEY, this) { _, result ->
            val kind = result.getString(AutomationStepSheet.RESULT_KIND)?.let { StepKind.valueOf(it) }
            val type = result.getString(AutomationStepSheet.RESULT_TYPE)
            if (kind != null && type != null && kind in AutomationChain.allowedNext(steps)) {
                // The new row comes in, the dashed box moves down (user's "add new item" curve)
                val before = ListMotion.snapshot(keyedViews(steps.indices.toList()))
                steps = steps + AutomationStep(kind, type)
                render()
                ListMotion.playAdd(before, keyedViews(steps.indices.toList()))
            }
        }
        supportFragmentManager.setFragmentResultListener(StationPickerSheet.REQUEST_KEY, this) { _, result ->
            val index = result.getString(StationPickerSheet.RESULT_TARGET)
                ?.removePrefix(STATION_TARGET_PREFIX)?.toIntOrNull() ?: return@setFragmentResultListener
            val stopId = result.getString(StationPickerSheet.RESULT_STOP_ID) ?: return@setFragmentResultListener
            val lineId = result.getString(StationPickerSheet.RESULT_LINE_ID) ?: return@setFragmentResultListener
            if (index !in steps.indices) return@setFragmentResultListener
            steps = steps.mapIndexed { i, step ->
                if (i == index) step.copy(params = step.params + mapOf(
                    AutomationBlocks.PARAM_STOP_ID to stopId,
                    AutomationBlocks.PARAM_LINE_ID to lineId
                )) else step
            }
            render()
        }

        supportFragmentManager.setFragmentResultListener(AutomationSettingSheet.REQUEST_KEY, this) { _, result ->
            val index = result.getInt(AutomationSettingSheet.RESULT_INDEX, -1)
            val picked = result.getBundle(AutomationSettingSheet.RESULT_PARAMS) ?: return@setFragmentResultListener
            if (index !in steps.indices) return@setFragmentResultListener
            val values = picked.keySet().associateWith { picked.getString(it).orEmpty() }
            steps = steps.mapIndexed { i, step -> if (i == index) step.copy(params = step.params + values) else step }
            render()
            // "Hava durumunu oku" needs its station: open the station sheet right after
            val step = steps[index]
            if (values[AutomationBlocks.PARAM_MODE] == AutomationBlocks.MODE_WEATHER &&
                step.params[AutomationBlocks.PARAM_STOP_ID].isNullOrEmpty()
            ) {
                binding.root.postDelayed({
                    if (!isFinishing && supportFragmentManager.findFragmentByTag(StationPickerSheet.TAG) == null) {
                        StationPickerSheet.newInstance(STATION_TARGET_PREFIX + index, null)
                            .show(supportFragmentManager, StationPickerSheet.TAG)
                    }
                }, resources.getInteger(R.integer.ds_motion_sheet_out).toLong())
            }
        }

        binding.btnAdd.setOnClickListener { openStepSheet() }
        binding.btnSave.setOnClickListener { save() }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_STEPS, gson.toJson(steps))
    }

    // ---------------------------------------------------------------- rendering

    private fun render() {
        if (steps != conflictsFor) conflicts = emptySet()
        val container = binding.stepsContainer
        container.removeAllViews()
        container.isVisible = steps.isNotEmpty()
        val density = resources.displayMetrics.density
        steps.forEachIndexed { index, step ->
            val row = ItemAutomationStepBinding.inflate(LayoutInflater.from(this), container, false)
            bindStep(row, index, step)
            row.root.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (index > 0) topMargin = (11 * density).toInt()
            }
            container.addView(row.root)
        }

        binding.tvAdd.setText(
            when (steps.lastOrNull()?.kind) {
                null -> R.string.automa_add_first
                StepKind.LOGIC -> R.string.automa_add_next
                else -> R.string.automa_add_connector
            }
        )
        setSaveEnabled(AutomationChain.isComplete(steps) && steps.none { AutomationBlocks.isMissingSetting(it) })
        shownAlert = steps.mapIndexed { i, step -> isAlert(i, step) }
    }

    // What the screen showed last, so only changes animate (render() rebuilds every row)
    private var shownSaveEnabled: Boolean? = null
    private var shownAlert: List<Boolean>? = null

    /** Red: a setting is missing, or the step is part of the logic error found on Kaydet. */
    private fun isAlert(index: Int, step: AutomationStep) = AutomationBlocks.isMissingSetting(step) || index in conflicts

    /** Kaydet's colours blend between disabled and enabled on the selection curve (user spec 2026-10-29). */
    private fun setSaveEnabled(enabled: Boolean) {
        val button = binding.btnSave
        val before = shownSaveEnabled
        shownSaveEnabled = enabled
        button.isEnabled = enabled
        if (before == null || before == enabled) return
        val background = ContextCompat.getColorStateList(this, R.color.ds_save_button_bg) ?: return
        val text = ContextCompat.getColorStateList(this, R.color.ds_on_save_button) ?: return
        fun ColorStateList.colorWhen(on: Boolean) =
            getColorForState(intArrayOf(if (on) android.R.attr.state_enabled else -android.R.attr.state_enabled), defaultColor)
        val fromBackground = background.colorWhen(before)
        val toBackground = background.colorWhen(enabled)
        val fromText = text.colorWhen(before)
        val toText = text.colorWhen(enabled)
        Motion.animator(button, R.interpolator.ds_selection, R.integer.ds_motion_selection) { f ->
            button.backgroundTintList = ColorStateList.valueOf(Motion.lerpColor(fromBackground, toBackground, f))
            button.setTextColor(Motion.lerpColor(fromText, toText, f))
        }.apply {
            doOnEnd {
                button.backgroundTintList = background
                button.setTextColor(text)
            }
        }.start()
    }

    private fun bindStep(row: ItemAutomationStepBinding, index: Int, step: AutomationStep) {
        val info = AutomationBlocks.of(step) ?: return
        val missing = AutomationBlocks.isMissingSetting(step)
        fun color(res: Int) = ContextCompat.getColor(this, res)

        row.ivIcon.setImageResource(info.icon)
        row.tvTitle.setText(info.title)
        row.tvSubtitle.text = when {
            info.setting == BlockSetting.STATION && missing -> getString(R.string.automa_station_missing)
            missing -> getString(R.string.automa_setting_missing)
            info.setting == BlockSetting.NONE -> getString(info.description)
            else -> settingText(info.setting, step)
        }
        // Red while a setting is missing or the step is part of a logic error. A step that turns
        // red or back (same place as before) blends its colours on the selection curve (user spec 2026-10-29)
        val circle = intArrayOf(color(R.color.ds_circle), color(R.color.ds_alert_circle))
        val title = intArrayOf(color(R.color.ds_text_body), color(R.color.ds_alert_text))
        val subtitle = intArrayOf(color(R.color.ds_text_hint), color(R.color.ds_alert_text_sub))
        val arrow = intArrayOf(color(R.color.ds_text_hint), color(R.color.ds_alert_arrow))
        fun paint(from: Int, to: Int, f: Float) {
            row.circle.backgroundTintList = ColorStateList.valueOf(Motion.lerpColor(circle[from], circle[to], f))
            row.tvTitle.setTextColor(Motion.lerpColor(title[from], title[to], f))
            row.tvSubtitle.setTextColor(Motion.lerpColor(subtitle[from], subtitle[to], f))
            ImageViewCompat.setImageTintList(row.ivArrow, ColorStateList.valueOf(Motion.lerpColor(arrow[from], arrow[to], f)))
        }
        val now = if (isAlert(index, step)) 1 else 0
        val was = shownAlert?.getOrNull(index)?.let { if (it) 1 else 0 }
        if (was != null && was != now) {
            paint(was, was, 1f)
            Motion.animator(row.root, R.interpolator.ds_selection, R.integer.ds_motion_selection) { paint(was, now, it) }.start()
        } else {
            paint(now, now, 1f)
        }
        row.ivArrow.isVisible = info.setting != BlockSetting.NONE

        // Stations use the station sheet, the rest AutomationSettingSheet; Takvim and Sesli oku
        // have no picker design yet
        when (info.setting) {
            BlockSetting.NONE, BlockSetting.UNDESIGNED -> Unit
            BlockSetting.STATION -> row.root.setOnClickListener {
                if (supportFragmentManager.findFragmentByTag(StationPickerSheet.TAG) == null) {
                    StationPickerSheet.newInstance(STATION_TARGET_PREFIX + index, step.params[AutomationBlocks.PARAM_LINE_ID])
                        .show(supportFragmentManager, StationPickerSheet.TAG)
                }
            }
            else -> row.root.setOnClickListener {
                if (supportFragmentManager.findFragmentByTag(AutomationSettingSheet.TAG) == null) {
                    AutomationSettingSheet.newInstance(index, info.setting, step.params)
                        .show(supportFragmentManager, AutomationSettingSheet.TAG)
                }
            }
        }
        row.root.setOnLongClickListener {
            // The rows below fill the gap one after another (user's "lower items aligning" curve),
            // then the list is rebuilt
            val kept = AutomationChain.keptAfterRemoving(steps, index)
            val rows = (0 until binding.stepsContainer.childCount).map { binding.stepsContainer.getChildAt(it) }
            // With no step left the list hides and the box sits 27dp under the text instead of 30
            val boxShift = if (kept.isEmpty()) binding.btnAdd.top - (binding.tvBody.bottom + (27 * resources.displayMetrics.density).toInt()) else null
            val newSteps = kept.map { steps[it] }
            ListMotion.removeRows(rows, steps.indices.toSet() - kept.toSet(), listOf(binding.btnAdd), boxShift) {
                steps = newSteps
                shownAlert = null // the rows moved: nothing to blend from
                render()
            }
            Toast.makeText(this, R.string.automa_step_removed, Toast.LENGTH_SHORT).show()
            true
        }
        row.root.contentDescription = "${row.tvTitle.text}, ${row.tvSubtitle.text}. ${getString(R.string.automa_cd_remove_hint)}"
    }

    /** Rows keyed by [keys] (one per row, in order) plus the dashed box, for ListMotion. */
    private fun keyedViews(keys: List<Int>): Map<Any, android.view.View> {
        val views = mutableMapOf<Any, android.view.View>(KEY_ADD_BOX to binding.btnAdd)
        keys.forEachIndexed { row, key -> binding.stepsContainer.getChildAt(row)?.let { views[key] = it } }
        return views
    }

    private fun stationText(step: AutomationStep): String {
        val option = StationCatalog.find(
            step.params[AutomationBlocks.PARAM_STOP_ID].orEmpty(),
            step.params[AutomationBlocks.PARAM_LINE_ID].orEmpty()
        ) ?: return getString(R.string.automa_station_missing)
        return getString(R.string.plan_station_value, option.stop.name, getString(option.pickerLine.chipLabel))
    }

    /** The chosen value under the step's name, e.g. "Son durağa 500m kala →". */
    private fun settingText(setting: BlockSetting, step: AutomationStep): String {
        val p = step.params
        val value = p[AutomationBlocks.PARAM_VALUE]?.toIntOrNull() ?: 0
        return when (setting) {
            BlockSetting.STATION -> stationText(step)
            BlockSetting.EVERY_N -> getString(R.string.automa_val_every_n, value)
            BlockSetting.DISTANCE -> getString(R.string.automa_val_distance, value)
            BlockSetting.SECONDS -> getString(R.string.automa_val_seconds, value)
            BlockSetting.SPEED -> getString(R.string.automa_val_speed, value)
            BlockSetting.STOPS_LEFT -> getString(R.string.automa_val_stops_left, value)
            BlockSetting.SIGNAL_SECONDS -> getString(R.string.automa_val_signal, value)
            BlockSetting.NOTIFY_TEXT -> getString(R.string.automa_val_text, p[AutomationBlocks.PARAM_TEXT].orEmpty())
            BlockSetting.DURATION -> getString(R.string.automa_val_plain,
                "%02d:%02d:%02d".format(Locale.ROOT, value / 3600, value / 60 % 60, value % 60))
            BlockSetting.TIME -> getString(R.string.automa_val_plain, timeText(p[AutomationBlocks.PARAM_TIME].orEmpty()))
            BlockSetting.CONTACT -> getString(R.string.automa_val_plain,
                p[AutomationBlocks.PARAM_NAME].takeUnless { it.isNullOrEmpty() } ?: p[AutomationBlocks.PARAM_PHONE].orEmpty())
            BlockSetting.WEB -> getString(R.string.automa_val_web, p[AutomationBlocks.PARAM_METHOD].orEmpty(),
                Uri.parse(p[AutomationBlocks.PARAM_URL].orEmpty()).host ?: p[AutomationBlocks.PARAM_URL].orEmpty())
            BlockSetting.CALENDAR -> getString(R.string.automa_val_event,
                dateText(p[AutomationBlocks.PARAM_DATE].orEmpty()) + " " + timeText(p[AutomationBlocks.PARAM_TIME].orEmpty()),
                p[AutomationBlocks.PARAM_TITLE].orEmpty())
            BlockSetting.READ_ALOUD -> when (p[AutomationBlocks.PARAM_MODE]) {
                AutomationBlocks.MODE_WEATHER -> getString(R.string.automa_val_weather,
                    StationCatalog.find(p[AutomationBlocks.PARAM_STOP_ID].orEmpty(), p[AutomationBlocks.PARAM_LINE_ID].orEmpty())?.stop?.name.orEmpty())
                AutomationBlocks.MODE_LAST_STATION -> getString(R.string.automa_val_last_station)
                else -> getString(R.string.automa_val_text, p[AutomationBlocks.PARAM_TEXT].orEmpty())
            }
            BlockSetting.NONE, BlockSetting.UNDESIGNED -> getString(R.string.automa_setting_missing)
        }
    }

    /** "2026-02-12" -> "12 Şubat 2026" in the app's language. */
    private fun dateText(date: String): String {
        val (y, m, d) = (date.split("-").map { it.toIntOrNull() ?: 0 } + listOf(0, 0, 0))
        val months = java.text.DateFormatSymbols.getInstance(resources.configuration.locales[0]).months
        val name = months.getOrNull(m - 1).orEmpty().replaceFirstChar { it.titlecase(resources.configuration.locales[0]) }
        return "$d $name $y"
    }

    /** "15:05" -> "ÖS 3:05" in Turkish (as the wheel reads), "3:05 PM" in English. */
    private fun timeText(time: String): String {
        val (h, m) = time.split(":").map { it.toIntOrNull() ?: 0 } + listOf(0, 0)
        val half = getString(if (h >= 12) R.string.automa_pm else R.string.automa_am)
        val clock = "%d:%02d".format(Locale.ROOT, if (h % 12 == 0) 12 else h % 12, m)
        return if (resources.configuration.locales[0].language == "tr") "$half $clock" else "$clock $half"
    }

    // ---------------------------------------------------------------- actions

    private fun openStepSheet() {
        if (supportFragmentManager.findFragmentByTag(AutomationStepSheet.TAG) != null) return
        AutomationStepSheet.newInstance(AutomationChain.allowedNext(steps), AutomationChain.canAddNot(steps))
            .show(supportFragmentManager, AutomationStepSheet.TAG)
    }

    private fun save() {
        if (saving || checking || !binding.btnSave.isEnabled) return
        // Triggers that can never be true together (e.g. two stations joined by Ve): saving stays
        // allowed, after a warning (user, 2026-11-01) that marks where the error is in red. The
        // search runs the check once per trigger, so it runs off the main thread.
        val checked = steps
        checking = true
        lifecycleScope.launch {
            val where = withContext(Dispatchers.Default) { AutomationEvaluator.conflictingTriggers(checked) }
            checking = false
            if (steps != checked) return@launch // edited meanwhile: Kaydet checks again
            if (where.isEmpty()) {
                store()
                return@launch
            }
            conflicts = where.toSet()
            conflictsFor = checked
            render()
            val place = getString(if (where.size == 1) R.string.automa_logic_error_where_one else R.string.automa_logic_error_where)
            DsDialog(this@AutomationEditorActivity)
                .title(R.string.automa_logic_error_title)
                .body(getString(R.string.automa_logic_error_body, place))
                .button(R.string.cancel)
                .button(R.string.automa_save, DsDialog.Style.PRIMARY) { store() }
                .show()
        }
    }

    private fun store() {
        if (saving) return
        saving = true
        val rule = existing?.copy(steps = steps)
            ?: AutomationRule(name = intent.getStringExtra(EXTRA_NAME).orEmpty(), steps = steps)
        repository.addOrUpdateRule(rule)
        setResult(RESULT_OK)
        finish()
    }

    // ---------------------------------------------------------------- insets

    /** Title at Figma's 92dp unless the status bar needs more; "Kaydet" 22dp above the bottom. */
    private fun applyInsets() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.updatePadding(left = bars.left, right = bars.right)
            binding.tvTitle.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = maxOf(dp(92), bars.top + dp(16))
            }
            binding.btnSave.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = maxOf(dp(22), bars.bottom + dp(12))
            }
            WindowInsetsCompat.CONSUMED
        }
    }
}
