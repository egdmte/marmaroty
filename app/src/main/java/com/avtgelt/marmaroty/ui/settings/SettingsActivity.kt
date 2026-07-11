package com.avtgelt.marmaroty.ui.settings

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.LinearLayout
import com.google.android.material.materialswitch.MaterialSwitch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.DeviceRepository
import com.avtgelt.marmaroty.data.SyncManager
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.avtgelt.marmaroty.ui.auth.LoginActivity
import com.avtgelt.marmaroty.ui.history.SavedJourneysActivity
import com.avtgelt.marmaroty.ui.main.MainActivity
import com.google.firebase.perf.FirebasePerformance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.avtgelt.marmaroty.BuildConfig
import com.avtgelt.marmaroty.R
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class SettingsActivity : BaseActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var txtAlarmDistanceSub: TextView
    private lateinit var txtFontSub: TextView
    private lateinit var txtLanguageSub: TextView

    private val avarIdRepo by lazy { AvarIdRepository(this) }
    private lateinit var syncManager: SyncManager
    private lateinit var txtAccountName: TextView
    private lateinit var txtAccountEmail: TextView
    private lateinit var layoutAccount: LinearLayout

    private val MARMAROTAY_KEY get() = BuildConfig.MARMAROTAY_KEY
    private val BASE_URL get() = BuildConfig.CHAT_BASE_URL
     
    private val signInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val user = avarIdRepo.getSavedUser()
            if (user != null) {
                updateAccountUI()
                val name = user.displayName.takeIf { it.isNotBlank() } ?: user.email
                Toast.makeText(this@SettingsActivity, getString(R.string.msg_welcome_user, name), Toast.LENGTH_SHORT).show()
            }
        }
    }
     
    private val syncConflictLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val resolutionStr = result.data?.getStringExtra("resolution")
            val resolution = SyncManager.SyncResolution.valueOf(resolutionStr!!)
            val userId = avarIdRepo.getSavedUser()?.userId
            if (userId != null) {
                launchSync(userId, resolution)
            }
        }
    }
     
    private val consentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            signInLauncher.launch(Intent(this, LoginActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // Initialize SyncManager
        val dao = AppDatabase.getDatabase(this).journeyDao()
        val journeyRepo = com.avtgelt.marmaroty.data.JourneyRepository(this)
        syncManager = SyncManager(this, dao, journeyRepo)

        val btnBack = findViewById<android.view.View>(R.id.btnBack)
        btnBack.setOnClickListener { finish() }

        prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        val editor = prefs.edit()

        val switchSound = findViewById<MaterialSwitch>(R.id.switchSound)
        val switchVibration = findViewById<MaterialSwitch>(R.id.switchVibration)
        val switchKeepScreenOn = findViewById<MaterialSwitch>(R.id.switchKeepScreenOn)
        val switchDarkMode = findViewById<MaterialSwitch>(R.id.switchDarkMode)

        val switchAnalytics = findViewById<MaterialSwitch>(R.id.switchAnalytics)
        val switchShakeToReport = findViewById<MaterialSwitch>(R.id.switchShakeToReport)
        val switchIntermediateNotify = findViewById<MaterialSwitch>(R.id.switchIntermediateNotify)
        val switchAlarmMode = findViewById<MaterialSwitch>(R.id.switchAlarmMode)
        val btnSavedJourneys = findViewById<LinearLayout>(R.id.btnSavedJourneys)
        val btnConnectedDevices = findViewById<LinearLayout>(R.id.btnConnectedDevices)
        val btnChatSync = findViewById<LinearLayout>(R.id.btnChatSync)
        val btnEmergencySettings = findViewById<LinearLayout>(R.id.btnEmergencySettings)
        val layoutAlarmDistance = findViewById<LinearLayout>(R.id.layoutAlarmDistance)
        txtAlarmDistanceSub = findViewById<TextView>(R.id.txtAlarmDistanceSub)

        // Account UI
        layoutAccount = findViewById<LinearLayout>(R.id.layoutAccount)
        txtAccountName = findViewById<TextView>(R.id.txtAccountName)
        txtAccountEmail = findViewById<TextView>(R.id.txtAccountEmail)

        // Register device if logged in
        // (No longer needed: real sessions are created server-side at login,
        // there's nothing for the client to separately "register".)

        updateAccountUI()

        layoutAccount.setOnClickListener {
            val user = avarIdRepo.getSavedUser()
            if (user != null) {
                // Open Account Activity
                startActivity(Intent(this, AccountActivity::class.java))
            } else {
                // Sign in
                if (!switchAnalytics.isChecked) {
                    // Launch the premium consent screen
                    val intent = Intent(this, com.avtgelt.marmaroty.ui.main.AnalyticsConsentActivity::class.java)
                    consentLauncher.launch(intent)
                } else {
                    signInLauncher.launch(Intent(this, LoginActivity::class.java))
                }
            }
        }

        btnConnectedDevices.setOnClickListener {
            startActivity(Intent(this, ConnectedDevicesActivity::class.java))
        }

        btnChatSync.setOnClickListener {
            handleChatSyncClick()
        }

        btnEmergencySettings.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.putExtra("navigate_to", "emergency_setup")
            startActivity(intent)
        }

        val layoutFontSelection = findViewById<LinearLayout>(R.id.layoutFontSelection)
        txtFontSub = findViewById<TextView>(R.id.txtFontSub)

        val layoutLanguageSelection = findViewById<LinearLayout>(R.id.layoutLanguageSelection)
        txtLanguageSub = findViewById<TextView>(R.id.txtLanguageSub)

        val btnAbout = findViewById<TextView>(R.id.btnAbout)

        // Load saved state
        switchSound.isChecked = prefs.getBoolean("pref_sound", true)
        switchVibration.isChecked = prefs.getBoolean("pref_vibration", true)
        switchKeepScreenOn.isChecked = prefs.getBoolean("pref_keep_screen_on", false)

        switchAnalytics.isChecked = prefs.getBoolean("analytics_consent", false)
        switchShakeToReport.isChecked = prefs.getBoolean("pref_shake_to_report", true)
        switchIntermediateNotify.isChecked = prefs.getBoolean("pref_intermediate_notify", true)
        switchAlarmMode.isChecked = prefs.getBoolean("pref_alarm_mode", true) // ENABLED by default

        val savedDistance = prefs.getInt("pref_alarm_distance", 200)
        txtAlarmDistanceSub.text = "${savedDistance}m"

        val currentFont = prefs.getString("font_preference", "haskoy")
        txtFontSub.text = if (currentFont == "roboto") "Roboto" else "Hasköy"

        val currentLanguage = prefs.getString("language_preference", "tr")
        txtLanguageSub.text = if (currentLanguage == "en") "English" else "Türkçe"

        // Listeners for font selection
        layoutFontSelection.setOnClickListener {
            val fonts = arrayOf("Hasköy", "Roboto")
            val currentFontVal = prefs.getString("font_preference", "haskoy")
            val checkedItem = if (currentFontVal == "roboto") 1 else 0

            AlertDialog.Builder(this)
                .setTitle(R.string.dialog_font_title)
                .setSingleChoiceItems(fonts, checkedItem) { dialog, which ->
                    val selectedFont = if (which == 1) "roboto" else "haskoy"
                    prefs.edit()
                        .putString("font_preference", selectedFont)
                        .putLong("prefs_timestamp", System.currentTimeMillis())
                        .apply()
                    txtFontSub.text = fonts[which]
                    dialog.dismiss()

                    val intent = Intent(applicationContext, MainActivity::class.java)
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                    finish()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        // Listeners for language selection
        layoutLanguageSelection.setOnClickListener {
            val languages = arrayOf("Türkçe", "English")
            val currentLangVal = prefs.getString("language_preference", "tr")
            val checkedItem = if (currentLangVal == "en") 1 else 0

            AlertDialog.Builder(this)
                .setTitle(R.string.dialog_language_title)
                .setSingleChoiceItems(languages, checkedItem) { dialog, which ->
                    val selectedLang = if (which == 1) "en" else "tr"
                    prefs.edit()
                        .putString("language_preference", selectedLang)
                        .putLong("prefs_timestamp", System.currentTimeMillis())
                        .apply()
                    txtLanguageSub.text = languages[which]
                    dialog.dismiss()

                    val intent = Intent(applicationContext, SubscriptionActivity::class.java)
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                    finish()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        switchSound.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("pref_sound", isChecked)
            editor.putLong("prefs_timestamp", System.currentTimeMillis())
            editor.apply()
        }

        switchVibration.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("pref_vibration", isChecked)
            editor.putLong("prefs_timestamp", System.currentTimeMillis())
            editor.apply()
        }

        switchKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("pref_keep_screen_on", isChecked)
            editor.putLong("prefs_timestamp", System.currentTimeMillis())
            editor.apply()
        }

        switchAnalytics.setOnCheckedChangeListener { buttonView, isChecked ->
            if (!isChecked && avarIdRepo.getSavedUser() != null) {
                buttonView.isChecked = true
                AlertDialog.Builder(this)
                    .setTitle(R.string.dialog_warning_title)
                    .setMessage(R.string.dialog_analytics_warning_msg)
                    .setPositiveButton(R.string.logout) { _, _ ->
                        avarIdRepo.clearAccessToken()
                        updateAccountUI()
                        Toast.makeText(this, R.string.msg_logout_success, Toast.LENGTH_SHORT).show()
                        buttonView.isChecked = false
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
                return@setOnCheckedChangeListener
            }

            editor.putBoolean("analytics_consent", isChecked)
            editor.apply()
            FirebasePerformance.getInstance().isPerformanceCollectionEnabled = isChecked
        }

        switchShakeToReport.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("pref_shake_to_report", isChecked)
            editor.putLong("prefs_timestamp", System.currentTimeMillis())
            editor.apply()
        }

        switchIntermediateNotify.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("pref_intermediate_notify", isChecked)
            editor.putLong("prefs_timestamp", System.currentTimeMillis())
            editor.apply()
        }

        switchAlarmMode.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("pref_alarm_mode", isChecked)
            editor.putLong("prefs_timestamp", System.currentTimeMillis())
            editor.apply()
        }

        btnSavedJourneys.setOnClickListener {
            startActivity(Intent(this, SavedJourneysActivity::class.java))
        }

        layoutAlarmDistance.setOnClickListener {
            showDistanceDialog(editor)
        }

        btnAbout.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.menu_about)
                .setMessage(R.string.about_text)
                .setPositiveButton(R.string.ok, null)
                .show()
        }

        switchDarkMode.isChecked = prefs.getBoolean("pref_dark_mode", false)
        updateTheme(switchDarkMode.isChecked)

        switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("pref_dark_mode", isChecked)
            editor.putLong("prefs_timestamp", System.currentTimeMillis())
            editor.apply()
            updateTheme(isChecked)
        }
    }

    private fun handleChatSyncClick() {
        val currentUser = avarIdRepo.getSavedUser()
        if (currentUser == null) {
            Toast.makeText(this, R.string.settings_login_required, Toast.LENGTH_SHORT).show()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val url = URL("$BASE_URL/integrations/marmarotay/external/${currentUser.userId}/status")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.setRequestProperty("x-marmarotay-key", MARMAROTAY_KEY)

                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(response)
                    val linked = json.optBoolean("linked", false)

                    withContext(Dispatchers.Main) {
                        if (linked) {
                            // Zaten bağlıysa doğrudan yönetim ekranını aç
                            startActivity(Intent(this@SettingsActivity, ChatManagementActivity::class.java))
                        } else {
                            // Bağlı değilse kod üretme/bağlama ekranını aç
                            startActivity(Intent(this@SettingsActivity, ChatSyncActivity::class.java))
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        // Hata durumunda varsayılan olarak yönetim ekranına yönlendir (orada da kontrol var)
                        startActivity(Intent(this@SettingsActivity, ChatManagementActivity::class.java))
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    startActivity(Intent(this@SettingsActivity, ChatManagementActivity::class.java))
                }
            }
        }
    }

    private fun launchSync(userId: String, resolution: SyncManager.SyncResolution? = null) {
        Toast.makeText(this, R.string.msg_sync_started, Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val success = syncManager.syncAll(userId, resolution)
                withContext(Dispatchers.Main) {
                    if (success) {
                        Toast.makeText(this@SettingsActivity, R.string.msg_sync_completed, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this@SettingsActivity, R.string.msg_sync_error, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: SyncManager.SyncConflictException) {
                withContext(Dispatchers.Main) {
                    val intent = Intent(this@SettingsActivity, SyncConflictActivity::class.java)
                    syncConflictLauncher.launch(intent)
                }
            }
        }
    }

    private fun updateAccountUI() {
        val user = avarIdRepo.getSavedUser()
        if (user != null) {
            txtAccountName.text = user.displayName.takeIf { it.isNotBlank() } ?: user.email
            txtAccountEmail.text = user.email
        } else {
            txtAccountName.text = getString(R.string.login_btn)
            txtAccountEmail.text = getString(R.string.msg_sync_with_google)
        }
    }

    private fun showDistanceDialog(editor: SharedPreferences.Editor) {
        val options = arrayOf("200m", "500m", "750m", "1000m")
        val values = arrayOf(200, 500, 750, 1000)

        val currentVal = prefs.getInt("pref_alarm_distance", 200)
        var selectedIndex = values.indexOf(currentVal)
        if (selectedIndex == -1) selectedIndex = 0

        AlertDialog.Builder(this)
            .setTitle(R.string.setting_alarm_distance)
            .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                val selectedDistance = values[which]
                editor.putInt("pref_alarm_distance", selectedDistance)
                editor.putLong("prefs_timestamp", System.currentTimeMillis())
                editor.apply()
                updateDistanceText(selectedDistance)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun updateDistanceText(distance: Int) {
        txtAlarmDistanceSub.text = "${distance}m"
    }

    private fun updateTheme(isDarkMode: Boolean) {
        if (isDarkMode) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        } else {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        }
    }
}
