package com.avtgelt.marmaroty.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

class ShakeDetector(context: Context) : SensorEventListener {

    private var sensorManager: SensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var shakeListener: (() -> Unit)? = null

    private var lastUpdate: Long = 0
    private var lastShakeTime: Long = 0
    private val SHAKE_THRESHOLD = 800 // Adjustable sensitivity
    private val MIN_TIME_BETWEEN_SHAKES = 1000 // ms

    private var lastX = 0f
    private var lastY = 0f
    private var lastZ = 0f

    fun start(listener: () -> Unit) {
        this.shakeListener = listener
        accelerometer?.also {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val curTime = System.currentTimeMillis()
            // Only allow one update every 100ms
            if ((curTime - lastUpdate) > 100) {
                val diffTime = (curTime - lastUpdate)
                lastUpdate = curTime

                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]

                val speed = sqrt(((x - lastX) * (x - lastX) + (y - lastY) * (y - lastY) + (z - lastZ) * (z - lastZ)).toDouble()) / diffTime * 10000

                if (speed > SHAKE_THRESHOLD) {
                    if ((curTime - lastShakeTime) > MIN_TIME_BETWEEN_SHAKES) {
                        lastShakeTime = curTime
                        shakeListener?.invoke()
                    }
                }

                lastX = x
                lastY = y
                lastZ = z
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not used
    }
}
