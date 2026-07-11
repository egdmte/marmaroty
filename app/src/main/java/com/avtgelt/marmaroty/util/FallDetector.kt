package com.avtgelt.marmaroty.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

class FallDetector(context: Context) : SensorEventListener {

    private var sensorManager: SensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var fallListener: (() -> Unit)? = null

    // Fall detection parameters
    private val FREE_FALL_THRESHOLD = 2.0f // Near 0 m/s^2
    private val IMPACT_THRESHOLD = 25.0f // High G impact
    
    private var isFreeFallDetected = false
    private var lastUpdate: Long = 0

    /**
     * Simulates a fall trigger for testing purposes.
     */
    fun simulateFall() {
        fallListener?.invoke()
    }

    fun start(listener: () -> Unit) {
        this.fallListener = listener
        accelerometer?.also {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]

            val acceleration = sqrt((x * x + y * y + z * z).toDouble()).toFloat()

            // 1. Detect Free Fall (acceleration drops near 0)
            if (acceleration < FREE_FALL_THRESHOLD) {
                isFreeFallDetected = true
                lastUpdate = System.currentTimeMillis()
            }

            // 2. Detect Impact (acceleration peaks after free fall)
            if (isFreeFallDetected && acceleration > IMPACT_THRESHOLD) {
                val currentTime = System.currentTimeMillis()
                if (currentTime - lastUpdate < 1000) { // Impact must happen within 1s of free fall
                    fallListener?.invoke()
                }
                isFreeFallDetected = false
            }
            
            // Reset free fall if too much time passed
            if (isFreeFallDetected && (System.currentTimeMillis() - lastUpdate > 1000)) {
                isFreeFallDetected = false
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
    }
}
