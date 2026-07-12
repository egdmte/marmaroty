package com.avtgelt.marmaroty.ui.settings

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.util.Log
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.BuildConfig
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class ChatSyncActivity : BaseActivity() {

    private lateinit var tvSyncCode: TextView
    private lateinit var tvCountdown: TextView
    private lateinit var btnCopyCode: MaterialButton
    private lateinit var btnBack: MaterialButton
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    private val MARMAROTAY_KEY get() = BuildConfig.MARMAROTAY_KEY
    private val BASE_URL get() = BuildConfig.CHAT_BASE_URL
    private val CHANNEL_ID = "chat_sync_channel"

    private var countDownTimer: CountDownTimer? = null
    private var pollingJob: Job? = null
    private var currentCode: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat_sync)
        applyTopSystemBarPadding()

        tvSyncCode = findViewById(R.id.tvSyncCode)
        tvCountdown = findViewById(R.id.tvCountdown)
        btnCopyCode = findViewById(R.id.btnCopyCode)
        btnBack = findViewById(R.id.btnBack)

        btnBack.setOnClickListener { finish() }

        btnCopyCode.setOnClickListener {
            currentCode?.let { code ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.chat_sync_clipboard_label), code.replace(" ", "")))
                Toast.makeText(this, R.string.msg_code_copied, Toast.LENGTH_SHORT).show()
            }
        }

        createNotificationChannel()
        startLinkProcess()
    }

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
        pollingJob?.cancel()
    }

    private fun startLinkProcess() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            tvSyncCode.text = getString(R.string.chat_sync_login_required_upper)
            return
        }

        tvSyncCode.text = "..."

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val statusUrl = URL("$BASE_URL/integrations/marmarotay/external/${currentUser.uid}/status")
                val statusConn = statusUrl.openConnection() as HttpURLConnection
                statusConn.requestMethod = "GET"
                statusConn.setRequestProperty("x-marmarotay-key", MARMAROTAY_KEY)

                if (statusConn.responseCode == HttpURLConnection.HTTP_OK) {
                    val statusRes = statusConn.inputStream.bufferedReader().use { it.readText() }
                    val statusJson = JSONObject(statusRes)
                    val linked = statusJson.optBoolean("linked", false)

                    if (linked) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@ChatSyncActivity, R.string.msg_account_already_linked, Toast.LENGTH_LONG).show()
                            finish()
                        }
                        return@launch
                    }
                }

                fetchSyncCode(currentUser.uid)

            } catch (e: Exception) {
                Log.e("ChatSync", "Status check error", e)
                withContext(Dispatchers.Main) {
                    tvSyncCode.text = getString(R.string.error_generic)
                }
            }
        }
    }

    private suspend fun fetchSyncCode(uid: String) {
        try {
            val url = URL("$BASE_URL/integrations/marmarotay/code")
            val connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("x-marmarotay-key", MARMAROTAY_KEY)
            connection.doOutput = true

            val body = JSONObject().apply {
                put("external_user_id", uid)
                put("ttl_minutes", 10)
            }

            OutputStreamWriter(connection.outputStream).use {
                it.write(body.toString())
                it.flush()
            }

            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK || responseCode == HttpURLConnection.HTTP_CREATED) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                val jsonResponse = JSONObject(response)
                val code = jsonResponse.optString("code", "000000")

                withContext(Dispatchers.Main) {
                    currentCode = code
                    showSyncNotification()
                    val formatted = code.chunked(1).joinToString(" ")
                    tvSyncCode.text = formatted
                    btnCopyCode.visibility = View.VISIBLE
                    tvCountdown.visibility = View.VISIBLE

                    // 10 dakikalık geri sayım başlat
                    startCountdown(10 * 60 * 1000L, uid)
                    // Otomatik bağlantı polling başlat
                    startPolling(uid)
                }
            } else if (responseCode == 409) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@ChatSyncActivity, R.string.msg_account_linked_another, Toast.LENGTH_LONG).show()
                    finish()
                }
            } else {
                withContext(Dispatchers.Main) {
                    tvSyncCode.text = getString(R.string.error_generic) + " ($responseCode)"
                }
            }
        } catch (e: Exception) {
            Log.e("ChatSync", "Fetch code error", e)
            withContext(Dispatchers.Main) {
                tvSyncCode.text = getString(R.string.error_generic)
            }
        }
    }

    /** 1-1: Geri sayım sayacı — 10 dakika, saniye saniye güncellenir */
    private fun startCountdown(durationMs: Long, uid: String) {
        countDownTimer?.cancel()
        countDownTimer = object : CountDownTimer(durationMs, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val min = millisUntilFinished / 60000
                val sec = (millisUntilFinished % 60000) / 1000
                tvCountdown.text = getString(R.string.chat_sync_countdown_format, min, sec)
            }

            override fun onFinish() {
                tvCountdown.text = getString(R.string.chat_sync_code_expired)
                btnCopyCode.visibility = View.GONE
                pollingJob?.cancel()
                // Otomatik yeni kod al
                CoroutineScope(Dispatchers.IO).launch {
                    fetchSyncCode(uid)
                }
            }
        }.start()
    }

    /** 1-2: Otomatik polling — her 5 saniyede bir bağlantı durumu kontrol et */
    private fun startPolling(uid: String) {
        pollingJob?.cancel()
        pollingJob = CoroutineScope(Dispatchers.IO).launch {
            while (isActive) {
                delay(5000)
                try {
                    val url = URL("$BASE_URL/integrations/marmarotay/external/$uid/status")
                    val connection = url.openConnection() as HttpURLConnection
                    connection.requestMethod = "GET"
                    connection.setRequestProperty("x-marmarotay-key", MARMAROTAY_KEY)
                    connection.connectTimeout = 4000
                    connection.readTimeout = 4000

                    if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                        val response = connection.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(response)
                        val linked = json.optBoolean("linked", false)

                        if (linked) {
                            withContext(Dispatchers.Main) {
                                countDownTimer?.cancel()
                                Toast.makeText(
                                    this@ChatSyncActivity,
                                    R.string.msg_chat_linked_success,
                                    Toast.LENGTH_LONG
                                ).show()
                                // Yönetim ekranına geç
                                startActivity(Intent(this@ChatSyncActivity, ChatManagementActivity::class.java))
                                finish()
                            }
                            break
                        }
                    }
                } catch (e: Exception) {
                    Log.d("ChatSync", "Polling error (ignored): ${e.message}")
                }
            }
        }
    }

    private fun showSyncNotification() {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_chat_sync_title))
            .setContentText(getString(R.string.notif_chat_sync_desc))
            .setSmallIcon(R.drawable.ic_train)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(1001, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, getString(R.string.notif_chat_sync_channel_name), NotificationManager.IMPORTANCE_HIGH
            ).apply { description = getString(R.string.notif_chat_sync_channel_desc) }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }
}
