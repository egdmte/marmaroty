package com.avtgelt.marmaroty.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.ui.journey.JourneyPlanFragment
import com.avtgelt.marmaroty.ui.main.MainActivity
import com.avtgelt.marmaroty.data.EmergencyContactRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MyFirebaseMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d("FCM", "Message received from: ${remoteMessage.from}")

        val action = remoteMessage.data["action"]

        // Bot'tan gelen "yolculuk başlat" aksiyonu
        if (action == "start_journey") {
            val start = remoteMessage.data["start_station"]
            val target = remoteMessage.data["target_station"]
            val lineId = remoteMessage.data["line_id"]
            val cityId = remoteMessage.data["city_id"]

            if (!start.isNullOrBlank() && !target.isNullOrBlank()) {
                showJourneyStartNotification(start, target, lineId, cityId)
            }
            return
        }

        // Veri mesajı veya bildirim mesajı kontrolü
        val title = remoteMessage.notification?.title ?: remoteMessage.data["title"] ?: "Marmarotay"
        val body = remoteMessage.notification?.body ?: remoteMessage.data["body"] ?: ""

        if (body.contains("bağlamak istiyor", ignoreCase = true)) {
            showSyncNotification(title, body)
        } else if (body.isNotEmpty()) {
            showNotification(title, body)
        }
    }

    /**
     * Bot'tan gelen yolculuk başlatma isteğini tıklanabilir bildirim olarak gösterir.
     * Kullanıcı bildirime tıklayınca "Nereye?" sayfası açılır ve duraklar otomatik doldurulur.
     * [cityId] is no longer needed: the line id (or the two station names) finds the line.
     */
    private fun showJourneyStartNotification(
        start: String,
        target: String,
        lineId: String?,
        cityId: String?
    ) {
        val channelId = "journey_start_channel"
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                getString(R.string.notif_channel_journey_start),
                NotificationManager.IMPORTANCE_HIGH
            )
            notificationManager.createNotificationChannel(channel)
        }

        // Opens the redesigned "Nereye?" page with both stations filled in (MainFragment reads
        // navigate_to; the old CreateJourneyActivity is gone, 2026-10-29)
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("navigate_to", "journey_plan")
            putExtra(JourneyPlanFragment.ARG_PREFILL_START, start)
            putExtra(JourneyPlanFragment.ARG_PREFILL_TARGET, target)
            putExtra(JourneyPlanFragment.ARG_PREFILL_LINE_ID, lineId)
        }

        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle(getString(R.string.notif_journey_ready_title))
            .setContentText(getString(R.string.notif_journey_ready_body_format, start, target))
            .setSmallIcon(R.drawable.ic_train)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(2001, notification)
    }

    private fun showSyncNotification(title: String, body: String) {
        val channelId = "chat_sync_channel"
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, getString(R.string.notif_chat_sync_channel_name), NotificationManager.IMPORTANCE_HIGH)
            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(R.drawable.ic_train)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(1001, notification)
    }

    private fun showNotification(title: String, body: String) {
        val channelId = "general_notifications"
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, getString(R.string.notif_channel_general), NotificationManager.IMPORTANCE_DEFAULT)
            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(R.drawable.ic_train)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    /**
     * Token yenilendiğinde Firestore'daki kullanıcı belgesine kaydet.
     * Bu olmadan bot FCM push gönderemiyor.
     */
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("FCM", "New FCM token received")
        saveTokenToFirestore(token)

        // Separate from the Firestore save above - this is what lets the
        // emergency-contacts backend actually push alerts to this device.
        // Not gated on being logged into Avar ID here; registerPushToken()
        // itself no-ops with "User not logged in" if there's no session yet.
        CoroutineScope(Dispatchers.IO).launch {
            EmergencyContactRepository(applicationContext).registerPushToken(token)
        }
    }

    private fun saveTokenToFirestore(token: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        Firebase.firestore
            .collection("users")
            .document(uid)
            .update("fcm_token", token)
            .addOnFailureListener {
                // Belge yoksa set ile oluştur
                Firebase.firestore
                    .collection("users")
                    .document(uid)
                    .set(mapOf("fcm_token" to token), com.google.firebase.firestore.SetOptions.merge())
            }
    }
}
