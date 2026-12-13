package com.avtgelt.marmaroty.platform

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.avtgelt.marmaroty.service.GeofenceBroadcastReceiver
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/**
 * A geofence around the next station, a backup for the location updates (which already check the
 * distance): Play services can report the arrival while the phone holds back updates.
 * Play build: Google's geofencing; the event reaches JourneyService through GeofenceBroadcastReceiver.
 */
class StationGeofence(private val context: Context) {
    private val client = LocationServices.getGeofencingClient(context)

    private val pendingIntent: PendingIntent by lazy {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    /** Replaces the watched station: an enter event for [id] within [radius] metres. */
    @SuppressLint("MissingPermission") // callers check the location permission first
    fun watch(id: String, lat: Double, lon: Double, radius: Float) {
        client.removeGeofences(pendingIntent).addOnCompleteListener {
            val geofence = Geofence.Builder()
                .setRequestId(id)
                .setCircularRegion(lat, lon, radius)
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                .build()
            val request = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofence(geofence).build()
            client.addGeofences(request, pendingIntent)
        }
    }

    fun clear() {
        client.removeGeofences(pendingIntent)
    }
}
