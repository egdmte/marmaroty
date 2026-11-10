package com.avtgelt.marmaroty.ui.settings

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.BuildConfig
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.DataSharing
import com.avtgelt.marmaroty.platform.Telemetry
import androidx.core.view.isVisible
import com.avtgelt.marmaroty.databinding.ActivitySettingsBinding
import com.avtgelt.marmaroty.ui.alarm.ArrivalAlarmPlayer
import com.avtgelt.marmaroty.ui.alarm.ArrivalAlarmSound
import com.avtgelt.marmaroty.ui.auth.LoginActivity
import com.avtgelt.marmaroty.ui.history.SavedJourneysActivity
import com.avtgelt.marmaroty.ui.main.MainActivity
import com.avtgelt.marmaroty.ui.main.MainFragment
import com.avtgelt.marmaroty.ui.main.DsDialog
import com.avtgelt.marmaroty.ui.main.Motion
import com.avtgelt.marmaroty.data.sync.CloudSync
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Settings (user's design, 2026-10-29). Rows show "Açık"/"Kapalı" and toggle on tap; the keys are
 * the ones the rest of the app reads (JourneyService, AlarmActivity, VoiceManager).
 * Changes from the old page (user decisions):
 * - "Ekranı Açık Tut" is gone: trips always keep the screen on. "Sallayarak Raporla" is gone:
 *   shake feedback is off.
 * - "Sohbet Eşitleme" became "Marmarotay Web Ayarları", a separate feature with no backend yet.
 * - The one data switch is split: diagnostics (Crashlytics + Performance, the old
 *   "analytics_consent") and analytics (Firebase Analytics, which the old switch never covered).
 * - Language and font apply after a restart (the section says so); the old page restarted the app.
 * The footer shows the real version and which build this is (Play "de-sanitize" / F-Droid).
 */
class SettingsActivity : BaseActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: SharedPreferences
    private val avarIdRepo by lazy { AvarIdRepository(this) }

    /** Rows whose value text changes elsewhere (alarm distance page, language/font sheets). */
    private var distanceValue: TextView? = null
    private var alarmSoundValue: TextView? = null
    private var routeTapValue: TextView? = null
    private val previewPlayer by lazy { ArrivalAlarmPlayer(this, preview = true) }
    private val handler = Handler(Looper.getMainLooper())
    private val stopPreviewLater = Runnable { previewPlayer.stop() }
    private var languageValue: TextView? = null
    private var fontValue: TextView? = null
    private val toggleRows = mutableListOf<Pair<TextView, () -> Boolean>>()
    /** The sign-in state the rows were built for (the links need an account). */
    private var builtLoggedIn: Boolean? = null

    private val signInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val user = avarIdRepo.getSavedUser() ?: return@registerForActivityResult
            renderAccount()
            val name = user.displayName.takeIf { it.isNotBlank() } ?: user.email
            Toast.makeText(this, getString(R.string.msg_welcome_user, name), Toast.LENGTH_SHORT).show()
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
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        applyInsets()

        binding.cardAccount.setOnClickListener {
            if (avarIdRepo.getSavedUser() != null) startActivity(Intent(this, AccountActivity::class.java))
            else signInLauncher.launch(Intent(this, LoginActivity::class.java))
        }
        binding.tvVersion.text = getString(R.string.stg_version, BuildConfig.VERSION_NAME)
        binding.tvBuild.setText(if (BuildConfig.DISTRIBUTION == "fdroid") R.string.stg_build_fdroid else R.string.stg_build_play)

        supportFragmentManager.setFragmentResultListener(SettingsChoiceSheet.REQUEST_KEY, this) { _, result ->
            val key = result.getString(SettingsChoiceSheet.RESULT_KEY) ?: return@setFragmentResultListener
            val value = result.getString(SettingsChoiceSheet.RESULT_VALUE) ?: return@setFragmentResultListener
            prefs.edit().putString(key, value).apply()
            renderChoices()
            if (key == ArrivalAlarmSound.PREF_KEY) startPreview(ArrivalAlarmSound.fromPref(value))
        }
        supportFragmentManager.setFragmentResultListener(SettingsChoiceSheet.REQUEST_CLOSED_KEY, this) { _, _ -> stopPreview() }
    }

    override fun onPause() {
        super.onPause()
        stopPreview()
    }

    /** The alarm style just picked, at media volume, for at most [PREVIEW_MS]. */
    private fun startPreview(sound: ArrivalAlarmSound) {
        handler.removeCallbacks(stopPreviewLater)
        if (previewPlayer.start(sound)) handler.postDelayed(stopPreviewLater, PREVIEW_MS)
    }

    private fun stopPreview() {
        handler.removeCallbacks(stopPreviewLater)
        previewPlayer.stop()
    }

    override fun onResume() {
        super.onResume()
        renderAccount()
        renderValues()
    }

    // ---------------------------------------------------------------- rows

    private fun buildRows(loggedIn: Boolean) {
        listOf(binding.cardLinks, binding.cardNotifications, binding.cardTrip, binding.cardData, binding.cardGeneral)
            .forEach { it.removeAllViews() }
        toggleRows.clear()
        builtLoggedIn = loggedIn
        // Without an account these need one: drawn dimmed (design) and not tappable
        linkRow(binding.cardLinks, R.string.stg_devices, enabled = loggedIn) {
            startActivity(Intent(this, ConnectedDevicesActivity::class.java))
        }
        linkRow(binding.cardLinks, R.string.stg_history, enabled = loggedIn) {
            startActivity(Intent(this, SavedJourneysActivity::class.java))
        }
        syncRow(binding.cardLinks, enabled = loggedIn)
        linkRow(binding.cardLinks, R.string.stg_web, enabled = loggedIn) {
            Toast.makeText(this, R.string.stg_web_soon, Toast.LENGTH_SHORT).show()
        }

        toggleRow(binding.cardNotifications, R.string.stg_sound, "pref_sound", default = true)
        toggleRow(binding.cardNotifications, R.string.stg_vibration, "pref_vibration", default = true)

        toggleRow(binding.cardTrip, R.string.stg_intermediate, "pref_intermediate_notify", default = true)
        toggleRow(binding.cardTrip, R.string.stg_fullscreen_alarm, "pref_alarm_mode", default = true)
        distanceValue = valueRow(binding.cardTrip, R.string.stg_alarm_distance, R.color.ds_settings_value_dim) {
            startActivity(Intent(this, AlarmDistanceActivity::class.java))
        }
        alarmSoundValue = valueRow(binding.cardTrip, R.string.stg_alarm_flavor, R.color.ds_settings_value_dim) {
            showChoice(R.string.stg_alarm_flavor, ArrivalAlarmSound.PREF_KEY, alarmSounds(), currentAlarmSound().prefValue, preview = true)
        }
        // What a tap on a saved route does on Home (user decision 2026-11-10: a setting)
        routeTapValue = valueRow(binding.cardTrip, R.string.stg_route_tap, R.color.ds_settings_value_dim) {
            showChoice(R.string.stg_route_tap, MainFragment.PREF_ROUTE_TAP, routeTaps(), currentRouteTap())
        }

        // The F-Droid build collects no diagnostics or usage data: nothing to choose
        if (Telemetry.AVAILABLE) {
            toggleRow(binding.cardData, R.string.stg_diagnostics, read = { DataSharing.diagnostics(this) }) {
                DataSharing.setDiagnostics(this, it)
            }
            toggleRow(binding.cardData, R.string.stg_analytics, read = { DataSharing.analytics(this) }) {
                DataSharing.setAnalytics(this, it)
            }
            actionRow(binding.cardData, R.string.stg_exempt) {
                DataSharing.exemptDevice(this)
                renderValues()
                Toast.makeText(this, R.string.stg_exempt_done, Toast.LENGTH_SHORT).show()
            }
        } else {
            binding.tvDataHeader.isVisible = false
            binding.cardData.isVisible = false
        }

        languageValue = valueRow(binding.cardGeneral, R.string.stg_language, R.color.ds_text_primary) {
            showChoice(R.string.stg_language, "language_preference", LANGUAGES, prefs.getString("language_preference", "tr"))
        }
        fontValue = valueRow(binding.cardGeneral, R.string.stg_font, R.color.ds_text_primary) {
            showChoice(R.string.stg_font, "font_preference", FONTS, prefs.getString("font_preference", "haskoy"))
        }
        actionRow(binding.cardGeneral, R.string.stg_emergency) {
            startActivity(Intent(this, MainActivity::class.java).putExtra("navigate_to", "emergency_setup"))
        }
        renderChoices()
    }

    /** "label →" row, 45dp (the link card). */
    private fun linkRow(card: LinearLayout, @StringRes label: Int, enabled: Boolean, onClick: () -> Unit) {
        val color = if (enabled) R.color.ds_settings_row else R.color.ds_text_quaternary
        row(card, label, 45, color) { addValue("→", color) }.apply {
            isEnabled = enabled
            if (enabled) setOnClickListener { onClick() }
        }
    }

    /** "label   Açık/Kapalı" row stored in app_prefs[key]; tapping flips it. */
    private fun toggleRow(card: LinearLayout, @StringRes label: Int, key: String, default: Boolean) =
        toggleRow(card, label, read = { prefs.getBoolean(key, default) }) { prefs.edit().putBoolean(key, it).apply() }

    private fun toggleRow(card: LinearLayout, @StringRes label: Int, read: () -> Boolean, write: (Boolean) -> Unit) {
        lateinit var value: TextView
        row(card, label, 40, R.color.ds_settings_row) { value = addValue("", R.color.ds_text_primary) }.apply {
            setOnClickListener {
                write(!read())
                renderValues()
            }
        }
        toggleRows += value to read
    }

    /**
     * "Cihazlar arası senkronizasyon   Açık/Kapalı" (CloudSync; user, 2026-11-02: a settings row,
     * no new design). Turning it on first says what gets backed up; turning it off asks what
     * happens to the copy in the account. Dimmed and inert without an account, like the links.
     */
    private fun syncRow(card: LinearLayout, enabled: Boolean) {
        lateinit var value: TextView
        val color = if (enabled) R.color.ds_settings_row else R.color.ds_text_quaternary
        row(card, R.string.stg_sync, 40, color) {
            value = addValue("", if (enabled) R.color.ds_text_primary else R.color.ds_text_quaternary)
        }.apply {
            isEnabled = enabled
            if (enabled) setOnClickListener { if (CloudSync.isEnabled(context)) confirmSyncOff() else confirmSyncOn() }
        }
        toggleRows += value to { CloudSync.isEnabled(this) }
    }

    private fun confirmSyncOn() {
        DsDialog(this)
            .title(R.string.stg_sync_on_title)
            .body(R.string.stg_sync_on_body)
            .button(R.string.cancel)
            .button(R.string.stg_sync_on_confirm, DsDialog.Style.PRIMARY) { changeSync(on = true) }
            .show()
    }

    private fun confirmSyncOff() {
        DsDialog(this)
            .title(R.string.stg_sync_off_title)
            .body(R.string.stg_sync_off_body)
            .button(R.string.cancel)
            .button(R.string.stg_sync_off_delete, DsDialog.Style.DANGER) { changeSync(on = false, deleteServerCopy = true) }
            .button(R.string.stg_sync_off_keep, DsDialog.Style.PRIMARY) { changeSync(on = false) }
            .show()
    }

    private fun changeSync(on: Boolean, deleteServerCopy: Boolean = false) {
        lifecycleScope.launch {
            val ok = CloudSync.setEnabled(this@SettingsActivity, on, deleteServerCopy)
            renderValues()
            if (!ok) DsDialog.notice(this@SettingsActivity, R.string.stg_sync_failed, warning = true)
        }
    }

    private fun valueRow(card: LinearLayout, @StringRes label: Int, @ColorRes valueColor: Int, onClick: () -> Unit): TextView {
        lateinit var value: TextView
        row(card, label, 40, R.color.ds_settings_row) { value = addValue("", valueColor) }.setOnClickListener { onClick() }
        return value
    }

    /** Red action row ("Veri paylaşımından bu cihazı muaf tut", "Acil durum paylaşımı ayarları"). */
    private fun actionRow(card: LinearLayout, @StringRes label: Int, onClick: () -> Unit) {
        row(card, label, 40, R.color.ds_settings_danger) {}.setOnClickListener { onClick() }
    }

    /** One row: 13dp side padding, 15sp label, a 1dp #383838 line above every row but the first. */
    private fun row(card: LinearLayout, @StringRes label: Int, heightDp: Int, @ColorRes labelColor: Int, trailing: LinearLayout.() -> Unit): LinearLayout {
        if (card.childCount > 0) {
            card.addView(View(this).apply { setBackgroundColor(ContextCompat.getColor(context, R.color.ds_settings_line)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(heightDp)
            setPadding(dp(13), 0, dp(13), 0)
            foreground = selectable()
            addView(text(getString(label), labelColor), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                topMargin = dp(10); bottomMargin = dp(10)
            })
            trailing()
        }
        card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return row
    }

    private fun LinearLayout.addValue(value: String, @ColorRes color: Int): TextView =
        text(value, color).also { addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) }) }

    private fun text(value: String, @ColorRes color: Int) = TextView(this).apply {
        text = value
        typeface = ResourcesCompat.getFont(context, R.font.haskoy_regular)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(ContextCompat.getColor(context, color))
    }

    private fun selectable() = TypedValue().let {
        theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
        ContextCompat.getDrawable(this, it.resourceId)
    }

    // ---------------------------------------------------------------- state

    private fun renderAccount() {
        val user = avarIdRepo.getSavedUser()
        if (user != null) {
            binding.tvAccountTitle.text = user.displayName.takeIf { it.isNotBlank() } ?: user.email
            binding.tvAccountBody.text = user.email
        } else {
            binding.tvAccountTitle.setText(R.string.stg_logged_out_title)
            binding.tvAccountBody.setText(R.string.stg_logged_out_body)
        }
        // First show, or signed in / out on another page since: the links depend on it
        if (builtLoggedIn != (user != null)) buildRows(user != null)
    }

    private fun renderValues() {
        // Açık ↔ Kapalı slides on the selection curve (user spec 2026-10-29); unchanged rows stay
        toggleRows.forEach { (view, read) ->
            Motion.slideSwap(view, getString(if (read()) R.string.stg_on else R.string.stg_off),
                R.interpolator.ds_selection, R.integer.ds_motion_selection, distance = dp(10).toFloat())
        }
        val distance = prefs.getInt("pref_alarm_distance", RECOMMENDED_DISTANCE)
        distanceValue?.text = getString(
            if (distance == RECOMMENDED_DISTANCE) R.string.stg_distance_recommended else R.string.stg_distance, distance
        )
    }

    private fun renderChoices() {
        languageValue?.text = LANGUAGES.firstOrNull { it.first == prefs.getString("language_preference", "tr") }?.second ?: LANGUAGES.first().second
        fontValue?.text = FONTS.firstOrNull { it.first == prefs.getString("font_preference", "haskoy") }?.second ?: FONTS.first().second
        alarmSoundValue?.setText(currentAlarmSound().label)
        routeTapValue?.text = routeTaps().first { it.first == currentRouteTap() }.second
    }

    /** Home's saved routes: start the trip at once (default, as before), or open "Nereye?" filled in. */
    private fun routeTaps() = listOf(
        MainFragment.ROUTE_TAP_START to getString(R.string.stg_route_tap_start),
        MainFragment.ROUTE_TAP_PLAN to getString(R.string.stg_route_tap_plan)
    )

    private fun currentRouteTap() =
        if (prefs.getString(MainFragment.PREF_ROUTE_TAP, null) == MainFragment.ROUTE_TAP_PLAN) MainFragment.ROUTE_TAP_PLAN
        else MainFragment.ROUTE_TAP_START

    private fun currentAlarmSound() = ArrivalAlarmSound.fromPref(prefs.getString(ArrivalAlarmSound.PREF_KEY, null))

    private fun alarmSounds() = ArrivalAlarmSound.entries.map { it.prefValue to getString(it.label) }

    private fun showChoice(@StringRes title: Int, key: String, options: List<Pair<String, String>>, current: String?, preview: Boolean = false) {
        if (supportFragmentManager.findFragmentByTag(SettingsChoiceSheet.TAG) != null) return
        SettingsChoiceSheet.newInstance(getString(title), key, options, current, preview)
            .show(supportFragmentManager, SettingsChoiceSheet.TAG)
    }

    // ---------------------------------------------------------------- insets

    /** Title at Figma's 44dp unless the status bar needs more; the footer clears the nav bar. */
    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.tvTitle.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = maxOf(dp(44), bars.top + dp(12)) }
            binding.content.updatePadding(bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        /** AlarmDistanceActivity's default; the design marks it "(Önerilen)". */
        private const val RECOMMENDED_DISTANCE = 200
        /** Longest preview of an alarm style; flavour 2's violin enters at 13s. */
        private const val PREVIEW_MS = 30_000L
        private val LANGUAGES = listOf("tr" to "Türkçe", "en" to "English")
        private val FONTS = listOf("haskoy" to "Hasköy", "roboto" to "Roboto")
    }
}
