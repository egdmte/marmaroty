package com.avtgelt.marmaroty.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager

/** What this phone's hardware can do, for features that depend on sensors. */
object DeviceCapabilities {

    /** FallDetector (IMDAT fall detection) only needs an accelerometer. */
    fun canDetectFalls(context: Context): Boolean {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return false
        return sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
    }
}
