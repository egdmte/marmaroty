package com.avtgelt.marmaroty

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.Window
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.avtgelt.marmaroty.util.ShakeDetector
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import java.util.Locale

open class BaseActivity : AppCompatActivity() {

    private var shakeDetector: ShakeDetector? = null
    private var isShakeEnabled = true

    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val language = prefs.getString("language_preference", "tr") ?: "tr"
        val localeToSwitchTo = Locale(language)
        val context = LocaleHelper.updateLocale(newBase, localeToSwitchTo)
        super.attachBaseContext(context)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply theme before super.onCreate()
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

        // The app is dark-only now; light mode is no longer offered anywhere
        // in Settings, so always force night mode regardless of the device's
        // system setting. Without this, platform-native widgets (dropdown
        // popups, etc.) resolve to their light-theme colors while our custom
        // views stay hardcoded dark, since our own views don't reference
        // day/night-aware theme attributes.
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES)

        val fontPref = prefs.getString("font_preference", "haskoy")

        if (fontPref == "roboto") {
            // Even if roboto is selected, we point to haskoy for now as per user request to force it
            setTheme(R.style.Theme_Marmaroty)
        } else {
            setTheme(R.style.Theme_Marmaroty)
        }

        super.onCreate(savedInstanceState)

        // Initialize ShakeDetector
        shakeDetector = ShakeDetector(this)
    }

    override fun onResume() {
        super.onResume()
        // Re-enable if preference allows
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        // Off unless turned on: Settings no longer has "Sallayarak Raporla" (user, 2026-10-29), and
        // reports need the Firebase login the app doesn't create
        isShakeEnabled = prefs.getBoolean("shake_feedback_enabled", false)
        if (isShakeEnabled) {
            shakeDetector?.start {
                if (isShakeEnabled) {
                    showFeedbackDialog()
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        shakeDetector?.stop()
    }

    private fun showFeedbackDialog() {
        // Debounce or check valid state
        if (isFinishing || isDestroyed) return

        // Stop detector while dialog is open to prevent multiple shakes
        shakeDetector?.stop()

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_feedback) // Need to create this layout
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.9).toInt(),
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )

        val etFeedback = dialog.findViewById<EditText>(R.id.etFeedback)
        val cbKeepOn = dialog.findViewById<CheckBox>(R.id.cbKeepEnabled)
        val btnSend = dialog.findViewById<Button>(R.id.btnSendFeedback)
        val btnCancel = dialog.findViewById<Button>(R.id.btnCancel)

        // Set checkbox state
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        cbKeepOn.isChecked = prefs.getBoolean("shake_feedback_enabled", true)

        btnSend.setOnClickListener {
            val text = etFeedback.text.toString()
            if (text.isNotBlank()) {
                sendFeedback(text)
            }

            // Update preference
            prefs.edit().putBoolean("shake_feedback_enabled", cbKeepOn.isChecked).apply()
            isShakeEnabled = cbKeepOn.isChecked

            dialog.dismiss()
        }

        btnCancel.setOnClickListener {
             // Update preference even on cancel? Maybe just keep as is.
             // But if they unchecked it, they probably want it off.
             prefs.edit().putBoolean("shake_feedback_enabled", cbKeepOn.isChecked).apply()
             isShakeEnabled = cbKeepOn.isChecked

             dialog.dismiss()
        }

        dialog.setOnDismissListener {
            if (isShakeEnabled) {
                shakeDetector?.start {
                    if (isShakeEnabled) {
                        showFeedbackDialog()
                    }
                }
            }
        }

        dialog.show()
    }

    private fun sendFeedback(text: String) {
        val feedback = hashMapOf(
            "text" to text,
            "timestamp" to System.currentTimeMillis(),
            "device" to Build.MODEL,
            "manufacturer" to Build.MANUFACTURER,
            "version" to Build.VERSION.SDK_INT,
            "activity" to this::class.java.simpleName
        )

        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                Toast.makeText(this, R.string.msg_data_send_error, Toast.LENGTH_SHORT).show()
                return
            }
            Firebase.firestore.collection("feedback")
                .add(feedback)
                .addOnSuccessListener {
                    Toast.makeText(this, getString(R.string.feedback_thanks), Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener {
                    Toast.makeText(this, R.string.msg_feedback_fail, Toast.LENGTH_SHORT).show()
                }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }
}

object LocaleHelper {
    fun updateLocale(context: Context, localeToSwitchTo: Locale): Context {
        val configuration = context.resources.configuration
        configuration.setLocale(localeToSwitchTo)
        Locale.setDefault(localeToSwitchTo)
        return context.createConfigurationContext(configuration)
    }
}
