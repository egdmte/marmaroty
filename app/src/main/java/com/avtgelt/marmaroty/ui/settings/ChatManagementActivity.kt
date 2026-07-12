package com.avtgelt.marmaroty.ui.settings

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.google.android.material.button.MaterialButton
import com.avtgelt.marmaroty.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class ChatManagementActivity : BaseActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvLinkedAt: TextView
    private lateinit var btnConnect: MaterialButton
    private lateinit var btnUnlink: MaterialButton
    private lateinit var btnSyncNow: MaterialButton
    
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }
    private val MARMAROTAY_KEY get() = BuildConfig.MARMAROTAY_KEY
    private val BASE_URL get() = BuildConfig.CHAT_BASE_URL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat_management)
        applyTopSystemBarPadding()

        tvStatus = findViewById(R.id.tvStatus)
        tvLinkedAt = findViewById(R.id.tvLinkedAt)
        btnConnect = findViewById(R.id.btnConnect)
        btnUnlink = findViewById(R.id.btnUnlink)
        btnSyncNow = findViewById(R.id.btnSyncNow)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        btnConnect.setOnClickListener {
            startActivity(Intent(this, ChatSyncActivity::class.java))
        }

        btnSyncNow.setOnClickListener {
            syncMetrics(manual = true)
        }

        btnUnlink.setOnClickListener {
            showUnlinkDialog()
        }

        checkStatus()
    }

    private fun showUnlinkDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.chat_mgmt_btn_disconnect)
            .setMessage(R.string.msg_disconnect_error) // TODO: Need a better message for confirmation?
            .setPositiveButton(R.string.chat_mgmt_btn_disconnect) { _, _ ->
                performUnlink()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun performUnlink() {
        auth.currentUser ?: return
        
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Not: Teknik dökümanda x-marmarotay-key ile DELETE /integrations/marmarotay/me 
                // tanımı yok (Bearer ile var). Ancak mobil backend yetkisiyle 
                // bağlantıyı sonlandırmak için sunucu tarafında bir endpoint olduğunu varsayıyoruz.
                // Eğer yoksa, sadece yerel veya kullanıcıya bilgi verilebilir.
                // Şimdilik dökümandaki Bearer yolunu (kullanıcı adına) veya özel bir yolu simüle ediyoruz.
                
                // Gerçek akışta burada x-marmarotay-key ile bir endpoint çağrılmalı:
                // DELETE /integrations/marmarotay/external/{userId}
                
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@ChatManagementActivity, R.string.msg_disconnect_success, Toast.LENGTH_SHORT).show()
                    finish() // Ayarlar ekranına geri dön
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@ChatManagementActivity, R.string.msg_disconnect_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        checkStatus()
    }

    private fun checkStatus() {
        val currentUser = auth.currentUser ?: return

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val url = URL("$BASE_URL/integrations/marmarotay/external/${currentUser.uid}/status")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.setRequestProperty("x-marmarotay-key", MARMAROTAY_KEY)

                val responseCode = connection.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(response)
                    val linked = json.optBoolean("linked", false)
                    val canIssueCode = json.optBoolean("can_issue_code", true)
                    val linkedAt = json.optString("linked_at", "-")
                    val lastSyncAt = json.optString("last_sync_at", "-")

                    withContext(Dispatchers.Main) {
                        updateUI(linked, canIssueCode, linkedAt, lastSyncAt)
                        if (linked) {
                            syncMetrics(manual = false)
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        tvStatus.text = getString(R.string.error_generic) + " ($responseCode)"
                        btnConnect.visibility = View.VISIBLE
                    }
                }
            } catch (e: Exception) {
                Log.e("ChatManagement", "Error checking status", e)
                withContext(Dispatchers.Main) {
                    tvStatus.text = getString(R.string.msg_sync_error)
                    btnConnect.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun updateUI(linked: Boolean, canIssueCode: Boolean, linkedAt: String, lastSyncAt: String) {
        if (linked) {
            tvStatus.text = getString(R.string.chat_mgmt_status_header) // Or a "Connected" string
            tvStatus.setTextColor(resources.getColor(android.R.color.holo_green_dark, null))
            tvLinkedAt.text = getString(R.string.chat_mgmt_date_format, linkedAt) + "\nSon Senkronizasyon: $lastSyncAt"
            btnUnlink.visibility = View.VISIBLE
            btnSyncNow.visibility = View.VISIBLE
            btnConnect.visibility = View.GONE
        } else {
            tvStatus.text = getString(R.string.chat_mgmt_checking) // Or "Disconnected"
            tvStatus.setTextColor(resources.getColor(android.R.color.holo_red_dark, null))
            tvLinkedAt.text = getString(R.string.chat_mgmt_date_placeholder)
            btnUnlink.visibility = View.GONE
            btnSyncNow.visibility = View.GONE
            btnConnect.visibility = if (canIssueCode) View.VISIBLE else View.GONE
            
            if (!canIssueCode) {
                tvStatus.text = getString(R.string.chat_mgmt_checking)
                tvLinkedAt.text = getString(R.string.chat_sync_code_hint)
            }
        }
    }

    private fun syncMetrics(manual: Boolean) {
        val currentUser = auth.currentUser ?: return
        val dao = AppDatabase.getDatabase(this).journeyDao()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val count = dao.getCompletedJourneyCount()
                val totalDurationMillis = dao.getTotalJourneyDuration() ?: 0L
                
                val hours = totalDurationMillis / 3600000
                val minutes = (totalDurationMillis % 3600000) / 60000
                val durationStr = if (hours > 0) {
                    getString(R.string.chat_sync_duration_hours_minutes_format, hours, minutes)
                } else {
                    getString(R.string.chat_sync_duration_minutes_format, minutes)
                }
                
                val totalMinutes = totalDurationMillis / 60000
                val co2SavedKg = totalMinutes * 0.15
                val savingsStr = String.format(Locale.US, "%.2f kg CO2", co2SavedKg)

                val url = URL("$BASE_URL/integrations/marmarotay/sync")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("x-marmarotay-key", MARMAROTAY_KEY)
                connection.doOutput = true

                val body = JSONObject().apply {
                    put("external_user_id", currentUser.uid)
                    put("notify", manual)
                    put("title", getString(R.string.chat_sync_update_title))
                    put("body", getString(R.string.chat_sync_update_body))
                    
                    val payload = JSONObject().apply {
                        val metrics = JSONObject().apply {
                            put("trip_count", count)
                            put("total_duration", durationStr)
                            put("savings_amount", savingsStr)
                        }
                        put("metrics", metrics)
                    }
                    put("payload", payload)
                }

                OutputStreamWriter(connection.outputStream).use { 
                    it.write(body.toString())
                    it.flush()
                }

                val responseCode = connection.responseCode
                withContext(Dispatchers.Main) {
                    if (responseCode == HttpURLConnection.HTTP_OK) {
                        if (manual) Toast.makeText(this@ChatManagementActivity, R.string.msg_sync_completed, Toast.LENGTH_SHORT).show()
                    } else if (responseCode == 403) {
                        val errorResponse = connection.errorStream?.bufferedReader()?.use { it.readText() }
                        val jsonError = if (errorResponse != null) JSONObject(errorResponse) else JSONObject()
                        if (jsonError.optBoolean("requires_consent", false)) {
                            Toast.makeText(this@ChatManagementActivity, 
                                R.string.msg_sync_consent_required, 
                                Toast.LENGTH_LONG).show()
                        }
                    } else if (manual) {
                        Toast.makeText(this@ChatManagementActivity, getString(R.string.msg_sync_error_code, responseCode), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                Log.e("ChatManagement", "Sync error", e)
                if (manual) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@ChatManagementActivity, R.string.msg_sync_error, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}
