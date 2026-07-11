package com.avtgelt.marmaroty.ui.settings

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.avtgelt.marmaroty.ui.auth.LoginActivity
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileWriter
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class AccountActivity : BaseActivity() {

    private val avarIdRepo by lazy { AvarIdRepository(applicationContext) }
    private val BASE_URL = "https://api.avartech.net/api"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_account)
        setupUI()
    }

    private fun setupUI() {
        val user = avarIdRepo.getSavedUser()
        if (user == null) {
            finish() // Should not be here if not logged in
            return
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<TextView>(R.id.tvUserName).text = user.displayName.takeIf { it.isNotBlank() }
            ?: getString(R.string.msg_welcome_generic)
        findViewById<TextView>(R.id.tvUserEmail).text = user.email

        findViewById<LinearLayout>(R.id.btnEditProfile).setOnClickListener {
            showEditProfileDialog()
        }

        // Journey cloud sync is being rebuilt against the real backend
        // separately (currently Firestore-only) — disabled here rather than
        // left silently broken.
        findViewById<LinearLayout>(R.id.btnSync).apply {
            alpha = 0.4f
            isEnabled = false
            setOnClickListener {
                Toast.makeText(this@AccountActivity, getString(R.string.account_sync_coming_back_soon), Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<LinearLayout>(R.id.btnExport).setOnClickListener {
            exportData()
        }

        findViewById<LinearLayout>(R.id.btnSignOut).setOnClickListener {
            // Actually clears the real Avar ID session — this used to only
            // sign out of Firebase, leaving the real access token valid.
            avarIdRepo.clearAccessToken()
            Toast.makeText(this, R.string.msg_logout_success, Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        findViewById<LinearLayout>(R.id.btnDeleteAccount).setOnClickListener {
            showDeleteAccountDialog()
        }

        loadStatistics()
    }

    private fun loadStatistics() {
        val dao = AppDatabase.getDatabase(this).journeyDao()
        CoroutineScope(Dispatchers.IO).launch {
            val count = dao.getCompletedJourneyCount()
            val totalDurationMillis = dao.getTotalJourneyDuration() ?: 0L

            withContext(Dispatchers.Main) {
                findViewById<TextView>(R.id.tvStatCount).text = count.toString()

                val hours = totalDurationMillis / 3600000
                val minutes = (totalDurationMillis % 3600000) / 60000
                val timeStr = if (hours > 0) "${hours}s ${minutes}dk" else "${minutes}dk"
                findViewById<TextView>(R.id.tvStatTime).text = timeStr

                val totalMinutes = totalDurationMillis / 60000
                val co2Saved = totalMinutes * 0.15
                val co2Str = if (co2Saved >= 1.0) {
                    String.format("%.1fkg", co2Saved)
                } else {
                    String.format("%.0fg", co2Saved * 1000)
                }
                findViewById<TextView>(R.id.tvStatEco).text = co2Str
            }
        }
    }

    private fun showEditProfileDialog() {
        val user = avarIdRepo.getSavedUser() ?: return
        val input = EditText(this)
        input.hint = getString(R.string.user_name_placeholder)
        input.setText(user.displayName)

        val container = android.widget.FrameLayout(this)
        val params = android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val margin16dp = (16 * resources.displayMetrics.density).toInt()
        params.leftMargin = margin16dp
        params.rightMargin = margin16dp
        input.layoutParams = params
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle(R.string.edit_profile)
            .setView(container)
            .setPositiveButton(R.string.btn_save_journey) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    updateDisplayName(newName)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun updateDisplayName(newName: String) {
        CoroutineScope(Dispatchers.IO).launch {
            val accessToken = avarIdRepo.getAccessToken()
            if (accessToken == null) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@AccountActivity, R.string.msg_please_login_avar, Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            try {
                val url = URL("$BASE_URL/users/me")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "PATCH"
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $accessToken")
                    doOutput = true
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }

                val body = JSONObject().apply { put("display_name", newName) }.toString()
                OutputStreamWriter(conn.outputStream).use { it.write(body) }

                val responseCode = conn.responseCode
                withContext(Dispatchers.Main) {
                    if (responseCode == 200) {
                        Toast.makeText(this@AccountActivity, R.string.msg_profile_updated, Toast.LENGTH_SHORT).show()
                        setupUI()
                    } else {
                        Toast.makeText(this@AccountActivity, getString(R.string.msg_profile_update_error, "HTTP $responseCode"), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@AccountActivity, getString(R.string.msg_profile_update_error, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun exportData() {
        CoroutineScope(Dispatchers.IO).launch {
            val dao = AppDatabase.getDatabase(applicationContext).journeyDao()
            val allJourneys = dao.getAllJourneysSync()

            val gson = Gson()
            val jsonData = gson.toJson(allJourneys)

            withContext(Dispatchers.Main) {
                try {
                    val fileName = "marmaroty_backup_${System.currentTimeMillis()}.json"
                    val file = File(getExternalFilesDir(null), fileName)
                    FileWriter(file).use { it.write(jsonData) }
                    shareFile(file)
                } catch (e: Exception) {
                    Toast.makeText(this@AccountActivity, getString(R.string.msg_export_error, e.message), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun shareFile(file: File) {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            this,
            "${applicationContext.packageName}.provider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = "application/json"
        intent.putExtra(Intent.EXTRA_STREAM, uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, getString(R.string.download_info)))
    }

    private fun showDeleteAccountDialog() {
        // The real backend requires password confirmation for account
        // deletion — this used to just delete a Firebase shadow account and
        // leave the real Avar ID account (and all its data) untouched.
        val input = EditText(this)
        input.hint = getString(R.string.hint_password)
        input.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD

        val container = android.widget.FrameLayout(this)
        val params = android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val margin16dp = (16 * resources.displayMetrics.density).toInt()
        params.leftMargin = margin16dp
        params.rightMargin = margin16dp
        input.layoutParams = params
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle(R.string.delete_account)
            .setMessage(R.string.dialog_analytics_warning_msg)
            .setView(container)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .setPositiveButton(R.string.delete_account) { _, _ ->
                val password = input.text.toString()
                if (password.isEmpty()) {
                    Toast.makeText(this, R.string.email_password_empty, Toast.LENGTH_SHORT).show()
                } else {
                    deleteRealAccount(password)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun deleteRealAccount(password: String) {
        CoroutineScope(Dispatchers.IO).launch {
            val accessToken = avarIdRepo.getAccessToken()
            if (accessToken == null) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@AccountActivity, R.string.msg_please_login_avar, Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            try {
                val url = URL("$BASE_URL/auth/account")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "DELETE"
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $accessToken")
                    doOutput = true
                    connectTimeout = 15_000
                    readTimeout = 15_000
                }

                val body = JSONObject().apply { put("password", password) }.toString()
                OutputStreamWriter(conn.outputStream).use { it.write(body) }

                val responseCode = conn.responseCode
                withContext(Dispatchers.Main) {
                    if (responseCode == 200) {
                        avarIdRepo.clearAccessToken()
                        Toast.makeText(this@AccountActivity, R.string.msg_account_deleted, Toast.LENGTH_SHORT).show()
                        startActivity(Intent(this@AccountActivity, LoginActivity::class.java))
                        finish()
                    } else {
                        val errText = conn.errorStream?.bufferedReader()?.readText() ?: ""
                        val errMsg = runCatching { JSONObject(errText).optString("error") }.getOrNull()
                        Toast.makeText(
                            this@AccountActivity,
                            errMsg ?: getString(R.string.msg_account_delete_error),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@AccountActivity, R.string.msg_account_delete_error, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
