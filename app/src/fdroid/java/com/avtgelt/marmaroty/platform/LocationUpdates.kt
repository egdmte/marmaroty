package com.avtgelt.marmaroty.platform

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper

/**
 * Location updates during a trip. F-Droid build: Android's own GPS and network providers. A network
 * fix is skipped while a GPS fix is recent, so a coarse cell/Wi-Fi position can't pull the trip back.
 */
class LocationUpdates(context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var listener: LocationListener? = null

    /** Every [intervalMs] (at most every [minIntervalMs]), on the main thread. */
    @SuppressLint("MissingPermission") // callers check the location permission first
    fun start(intervalMs: Long, minIntervalMs: Long, onLocation: (Location) -> Unit) {
        stop()
        val manager = manager ?: return
        var lastGps = 0L
        // All four methods: before Android 11 the platform calls the ones a lambda wouldn't have
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (location.provider == LocationManager.GPS_PROVIDER) lastGps = location.time
                else if (location.time - lastGps < intervalMs * 3) return
                onLocation(location)
            }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        listener = l
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (provider in manager.allProviders) {
                runCatching { manager.requestLocationUpdates(provider, minIntervalMs, 0f, l, Looper.getMainLooper()) }
            }
        }
    }

    fun stop() {
        listener?.let { manager?.removeUpdates(it) }
        listener = null
    }
}
