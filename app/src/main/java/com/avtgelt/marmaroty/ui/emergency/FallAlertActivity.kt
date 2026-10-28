package com.avtgelt.marmaroty.ui.emergency

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.*
import android.util.Log
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.EmergencyContactRepository
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.databinding.ActivityFallAlertBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Internally (and now in the push notification title itself) this whole
 * fall-detection -> alert pipeline is branded IMDAT - Ivedi Mudahale ve
 * Dusme Algilama Teknolojisi ("imdat" also just being the Turkish word
 * for "help!"). See buildEmergencyAlertContent() on the backend for where
 * the name actually surfaces to contacts.
 */
class FallAlertActivity : AppCompatActivity(), SensorEventListener {

    companion object {
        var isActivityVisible: Boolean = false
    }

    private lateinit var binding: ActivityFallAlertBinding
    private var warningTimer: CountDownTimer? = null
    private var mainCountDownTimer: CountDownTimer? = null
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    
    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    
    private var cameraManager: CameraManager? = null
    private var cameraId: String? = null
    private var isFlashOn = false
    private val flashHandler = Handler(Looper.getMainLooper())
    private val flashRunnable = object : Runnable {
        override fun run() {
            try {
                cameraId?.let { id ->
                    isFlashOn = !isFlashOn
                    cameraManager?.setTorchMode(id, isFlashOn)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            flashHandler.postDelayed(this, 300)
        }
    }
    
    private val warningDuration = 8000L
    private val countdownDuration = 30000L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        if (isActivityVisible) {
            finish()
            return
        }
        isActivityVisible = true

        // Check Battery Level - If critical (<5%), call immediately
        checkBatteryAndCallIfCritical()
        
        // Sensor for shaking
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        
        // Initialize Camera for Flash
        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        try {
            cameraId = cameraManager?.cameraIdList?.firstOrNull()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Maximize screen brightness and show over lock screen
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val layoutParams = window.attributes
        layoutParams.screenBrightness = 1.0f 
        window.attributes = layoutParams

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

        binding = ActivityFallAlertBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyTopSystemBarPadding()

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        setupButtons()
        startWarningPhase()
    }

    private fun checkBatteryAndCallIfCritical() {
        val batteryStatus: Intent? = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: 100
        val batteryPct = if (scale > 0) level * 100 / scale.toFloat() else -1f

        if (batteryPct in 0.1f..5.0f) {
            callEmergency()
        }
    }

    override fun onResume() {
        super.onResume()
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            val acceleration = Math.sqrt((x * x + y * y + z * z).toDouble()).toFloat() - SensorManager.GRAVITY_EARTH
            if (acceleration > 15) { // Shake detected
                cancelAlert()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun setupButtons() {
        binding.btnDismiss.setOnClickListener {
            cancelAlert()
        }

        binding.btnCallNow.setOnClickListener {
            callEmergency()
        }
    }

    private fun startWarningPhase() {
        binding.tvCountdown.text = "8"
        binding.progressBar.max = 8
        binding.progressBar.progress = 8
        binding.tvStatusDesc.text = getString(R.string.fall_alert_status_checking)

        startAlarmVibration(isWarning = true)
        flashHandler.post(flashRunnable)

        try {
            mediaPlayer = MediaPlayer.create(this, R.raw.marmarorayalarm)
            mediaPlayer?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mediaPlayer?.isLooping = true
            mediaPlayer?.start()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        warningTimer = object : CountDownTimer(warningDuration, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsRemaining = (millisUntilFinished / 1000).toInt()
                binding.tvCountdown.text = secondsRemaining.toString()
                binding.progressBar.progress = secondsRemaining
            }

            override fun onFinish() {
                startMainCountdown()
            }
        }.start()
    }

    private fun startMainCountdown() {
        binding.tvStatusDesc.text = getString(R.string.fall_alert_warning_desc)
        binding.progressBar.max = 30
        
        startAlarmVibration(isWarning = false)
        
        mainCountDownTimer = object : CountDownTimer(countdownDuration, 100) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsRemaining = (millisUntilFinished / 1000).toInt()
                val progress = (millisUntilFinished / 1000).toInt()
                
                binding.tvCountdown.text = (secondsRemaining + 1).toString()
                binding.progressBar.progress = progress
            }

            override fun onFinish() {
                binding.tvCountdown.text = "0"
                binding.progressBar.progress = 0
                callEmergency()
            }
        }.start()
    }

    private fun startAlarmVibration(isWarning: Boolean) {
        vibrator?.cancel()
        val pattern = if (isWarning) {
            longArrayOf(0, 500, 500)
        } else {
            longArrayOf(0, 200, 200, 200, 600)
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, 0)
        }
    }

    private fun cancelAlert() {
        stopAll()
        finish()
    }

    private fun stopAll() {
        warningTimer?.cancel()
        mainCountDownTimer?.cancel()
        vibrator?.cancel()
        flashHandler.removeCallbacks(flashRunnable)
        try {
            cameraId?.let { cameraManager?.setTorchMode(it, false) }
        } catch (e: Exception) { }
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
    }

    private fun callEmergency() {
        stopAll()

        triggerPushAlert()

        val intent = Intent(Intent.ACTION_CALL).apply {
            data = Uri.parse("tel:112")
        }

        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            startActivity(intent)
        } else {
            val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:112")
            }
            startActivity(dialIntent)
        }
        finish()
    }

    /**
     * Fires the real IMDAT alert to every linked emergency contact through
     * the backend push pipeline (EmergencyContactRepository.triggerAlert).
     * Replaces the old raw-SMS send: contacts are real Avar ID accounts
     * reachable by push now, not phone numbers, so there's no local contact
     * list to read here anymore - the backend already knows who's linked
     * and picks each contact's own notification detail-level preference.
     */
    private fun triggerPushAlert() {
        CoroutineScope(Dispatchers.IO).launch {
            when (val result = EmergencyContactRepository(applicationContext).triggerAlert("fall_detected")) {
                is EmergencyContactRepository.EmergencyResult.Success -> {
                    Log.d("FallAlertActivity", "IMDAT alert sent: ${result.data.contactsNotified}/${result.data.contactsTotal} contacts notified")
                }
                is EmergencyContactRepository.EmergencyResult.Error -> {
                    Log.e("FallAlertActivity", "IMDAT alert failed: ${result.message}")
                }
            }
        }
    }

    override fun onDestroy() {
        isActivityVisible = false
        stopAll()
        // Posted by JourneyService.launchFallAlert() to get this screen over the lock screen
        getSystemService(android.app.NotificationManager::class.java)
            ?.cancel(com.avtgelt.marmaroty.service.JourneyService.FALL_ALERT_NOTIFICATION_ID)
        super.onDestroy()
    }
}
