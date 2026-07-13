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
import android.telephony.SmsManager
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.databinding.ActivityFallAlertBinding
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices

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
    private lateinit var fusedLocationClient: FusedLocationProviderClient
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

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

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
        
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val contacts = prefs.getStringSet("emergency_contacts", emptySet())?.toList() ?: emptyList()
        
        sendSmsToContacts(contacts)

        val numberToCall = if (contacts.isEmpty()) "112" else contacts.first()

        val intent = Intent(Intent.ACTION_CALL).apply {
            data = Uri.parse("tel:$numberToCall")
        }
        
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            startActivity(intent)
        } else {
            val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:$numberToCall")
            }
            startActivity(dialIntent)
        }
        finish()
    }

    private fun sendSmsToContacts(contacts: List<String>) {
        if (contacts.isEmpty()) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                val locationUrl = location?.let { "https://www.google.com/maps/search/?api=1&query=${it.latitude},${it.longitude}" }
                val message = locationUrl?.let { getString(R.string.emergency_sms_with_location, it) } ?: getString(R.string.emergency_sms_no_location)
                performSmsSend(contacts, message)
            }
        } else {
            performSmsSend(contacts, getString(R.string.emergency_sms_no_location))
        }
    }

    private fun performSmsSend(contacts: List<String>, message: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return

        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val bloodGroup = prefs.getString("user_blood_group", "")
        val medicalNotes = prefs.getString("user_medical_notes", "")
        
        val medicalInfo = StringBuilder()
        if (!bloodGroup.isNullOrBlank()) medicalInfo.append("\nKan Grubu: $bloodGroup")
        if (!medicalNotes.isNullOrBlank()) medicalInfo.append("\nNot: $medicalNotes")

        val finalMessage = message + medicalInfo.toString()

        try {
            val smsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }

            contacts.forEach { contact ->
                smsManager.sendTextMessage(contact, null, finalMessage, null, null)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        isActivityVisible = false
        stopAll()
        super.onDestroy()
    }
}
