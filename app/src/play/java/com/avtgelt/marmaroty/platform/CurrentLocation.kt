package com.avtgelt.marmaroty.platform

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/** One position ("Otomatik bul"). Play build: Google's fused location provider. */
object CurrentLocation {
    /**
     * A fix up to [maxAgeMs] old at once, otherwise a new one within [timeoutMs]; [onResult] gets
     * null when there is none (it may not be called at all if Play services never answers, so
     * callers keep their own timer). Returns a function that cancels the request.
     */
    @SuppressLint("MissingPermission") // callers check the location permission first
    fun find(context: Context, timeoutMs: Long, maxAgeMs: Long, onResult: (Location?) -> Unit): () -> Unit {
        val cancel = CancellationTokenSource()
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setDurationMillis(timeoutMs)
            .setMaxUpdateAgeMillis(maxAgeMs)
            .build()
        LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, cancel.token)
            .addOnSuccessListener { onResult(it) }
            .addOnFailureListener { onResult(null) }
        return { cancel.cancel() }
    }
}
