package com.avtgelt.marmaroty.platform

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** One position ("Otomatik bul"). F-Droid build: Android's own GPS and network providers. */
object CurrentLocation {
    /**
     * A fix up to [maxAgeMs] old at once, otherwise the first new one within [timeoutMs]; [onResult]
     * gets null when there is none. Returns a function that cancels the request.
     */
    @SuppressLint("MissingPermission") // callers check the location permission first
    fun find(context: Context, timeoutMs: Long, maxAgeMs: Long, onResult: (Location?) -> Unit): () -> Unit {
        val manager = context.getSystemService(LocationManager::class.java)
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { manager != null && runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        val now = System.currentTimeMillis()
        val recent = providers.mapNotNull { runCatching { manager?.getLastKnownLocation(it) }.getOrNull() }
            .filter { now - it.time <= maxAgeMs }
            .maxByOrNull { it.time }
        if (recent != null || manager == null || providers.isEmpty()) {
            onResult(recent)
            return {}
        }

        val handler = Handler(Looper.getMainLooper())
        var done = false
        lateinit var timeout: Runnable
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = finish(location)
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}

            fun finish(location: Location?) {
                if (done) return
                done = true
                manager.removeUpdates(this)
                handler.removeCallbacks(timeout)
                onResult(location)
            }
        }
        timeout = Runnable { listener.finish(null) }
        providers.forEach { runCatching { manager.requestLocationUpdates(it, 0L, 0f, listener, Looper.getMainLooper()) } }
        handler.postDelayed(timeout, timeoutMs)
        return {
            if (!done) {
                done = true
                manager.removeUpdates(listener)
                handler.removeCallbacks(timeout)
            }
        }
    }
}
