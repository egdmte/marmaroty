package com.avtgelt.marmaroty.service

import android.Manifest
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.avtgelt.marmaroty.R

/** "Time's up" for an automation's timer (AutomationRunner schedules it). Not exported. */
class AutomationTimerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // The trip panel's timer card goes away (current() drops a timer that has run out)
        AutomationClock.current(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val notification = NotificationCompat.Builder(context, AutomationRunner.ensureChannel(context))
            .setSmallIcon(R.drawable.ic_train)
            .setContentTitle(context.getString(R.string.automa_run_timer_done))
            .setContentText(context.getString(R.string.automa_run_timer_done_body, name))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(name.hashCode() and 0xFFFF or 0x20000, notification)
    }

    companion object {
        const val EXTRA_NAME = "automation_name"
    }
}
