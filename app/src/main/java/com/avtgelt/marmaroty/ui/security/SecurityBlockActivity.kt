package com.avtgelt.marmaroty.ui.security

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import com.avtgelt.marmaroty.ui.main.MainActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.databinding.ActivitySecurityBlockBinding

class SecurityBlockActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySecurityBlockBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySecurityBlockBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Back stays on this screen; a callback because targetSdk 36 no longer calls onBackPressed()
        onBackPressedDispatcher.addCallback(this) { }
        applyTopSystemBarPadding()

        val title = intent.getStringExtra(EXTRA_TITLE)
        val message = intent.getStringExtra(EXTRA_MESSAGE)
        val buttonText = intent.getStringExtra(EXTRA_BUTTON_TEXT)
        val isDangerousVersion = intent.getBooleanExtra(EXTRA_IS_DANGEROUS_VERSION, false)

        if (title != null) {
            binding.tvSecurityTitle.text = title
        }
        if (message != null) {
            binding.tvSecurityMessage.text = message
        }
        if (buttonText != null) {
            binding.btnSecurityAction.text = buttonText
        }

        if (isDangerousVersion) {
            binding.btnIgnore.visibility = View.VISIBLE
            binding.btnSecurityAction.setOnClickListener {
                openPlayStore()
            }
            binding.btnIgnore.setOnClickListener {
                ignoreAndContinue()
            }
        } else {
            binding.btnIgnore.visibility = View.GONE
            binding.btnSecurityAction.setOnClickListener {
                finishAffinity()
                android.os.Process.killProcess(android.os.Process.myPid())
                System.exit(0)
            }
        }
    }

    private fun openPlayStore() {
        val packageName = packageName
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")))
        } catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
        }
    }

    private fun ignoreAndContinue() {
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("ignore_unofficial_installer", true).apply()
        
        val intent = Intent(this, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
        finish()
    }


    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_MESSAGE = "extra_message"
        const val EXTRA_BUTTON_TEXT = "extra_button_text"
        const val EXTRA_IS_DANGEROUS_VERSION = "extra_is_dangerous_version"
    }
}
