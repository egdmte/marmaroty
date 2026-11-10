package com.avtgelt.marmaroty.ui.alarm

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.BuildConfig
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.service.JourneyService

class AlarmActivity : BaseActivity() {

    private var ringtone: Ringtone? = null
    private val alarmSound by lazy { ArrivalAlarmPlayer(this) }
    private var vibrator: Vibrator? = null

    companion object {
        /** Debug builds only: an [ArrivalAlarmSound.prefValue] to play instead of the setting. */
        const val EXTRA_DEBUG_SOUND = "debug_alarm_sound"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Ekranı aç ve kilidi geç
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        setContentView(R.layout.activity_alarm)
        // Status bar on top (+24dp, as applyTopSystemBarPadding did) and, since the slide control
        // sits at the bottom, the navigation bar below: the thumb must never be under it
        val content = findViewById<View>(android.R.id.content)
        content.setBackgroundColor(androidx.core.content.ContextCompat.getColor(this, R.color.ds_background))
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content) { v, windowInsets ->
            val bars = windowInsets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top + (24 * resources.displayMetrics.density).toInt(), bars.right, bars.bottom)
            androidx.core.view.WindowInsetsCompat.CONSUMED
        }

        val stationName = intent.getStringExtra("station_name") ?: getString(R.string.default_last_station)
        findViewById<TextView>(R.id.tvStationName).text = stationName

        // "Bostancı → Yenikapı" from the running trip (the same keys JourneyService.saveState() writes)
        val trip = getSharedPreferences("journey_state", MODE_PRIVATE)
        val tripStart = trip.getString("start_station", null)
        val tripEnd = trip.getString("target_stations", null)?.split(",")?.lastOrNull()?.trim()
        findViewById<TextView>(R.id.tvAlarmRoute).apply {
            if (tripStart.isNullOrBlank() || tripEnd.isNullOrBlank()) visibility = View.INVISIBLE
            else text = getString(R.string.trip_route, tripStart, tripEnd)
        }

        // Slide to stop (user decision 2026-11-10): a tap, e.g. in a pocket, can't silence the alarm.
        // TalkBack, switches and keyboards still stop it by activating the control.
        findViewById<SlideToStopView>(R.id.slideStop).onStopped = {
            stopAlarm()
            // The alarm's notification is ongoing: nothing else clears it once the alarm is dismissed
            getSystemService(NotificationManager::class.java).cancel(JourneyService.STOP_ALERT_NOTIFICATION_ID)
            // At a planned transfer: getting off is confirmed, the next leg starts tracking
            if (JourneyService.isBetweenLegs(this)) {
                startService(Intent(this, JourneyService::class.java).setAction(JourneyService.ACTION_NEXT_LEG))
            }
            finish()
        }

        startAlarm()
    }

    private fun startAlarm() {
        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        val soundEnabled = prefs.getBoolean("pref_sound", true)
        val vibrationEnabled = prefs.getBoolean("pref_vibration", true)

        try {
            if (soundEnabled && !startArrivalChime()) {
                var notification: Uri? = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                if (notification == null) {
                    notification = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                }
                ringtone = RingtoneManager.getRingtone(applicationContext, notification)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ringtone?.isLooping = true
                }
                ringtone?.play()
            }

            if (vibrationEnabled) {
                // Vibration
                vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                    vibratorManager.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(VIBRATOR_SERVICE) as Vibrator
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500), 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(longArrayOf(0, 500, 200, 500), 0)
                }
            }

        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * The chosen arrival alarm (journey chime or one of the user's flavours, see
     * [ArrivalAlarmSound]). False if it couldn't start; the phone's alarm ringtone is used then.
     */
    private fun startArrivalChime(): Boolean {
        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        // Debug builds only: lets a test pick a flavour without changing the user's setting
        val override = if (BuildConfig.DEBUG) intent.getStringExtra(EXTRA_DEBUG_SOUND) else null
        val sound = ArrivalAlarmSound.fromPref(override ?: prefs.getString(ArrivalAlarmSound.PREF_KEY, null))
        return alarmSound.start(sound)
    }

    private fun stopAlarm() {
        try {
            alarmSound.stop()
            ringtone?.stop()
            vibrator?.cancel()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopAlarm()
    }
}
