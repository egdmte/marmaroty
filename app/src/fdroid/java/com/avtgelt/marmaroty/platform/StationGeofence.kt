package com.avtgelt.marmaroty.platform

import android.content.Context

/**
 * A geofence around the next station. F-Droid build: none; the trip's location updates already
 * check the distance to the next station on every fix (JourneyService.processLocation).
 */
@Suppress("UNUSED_PARAMETER")
class StationGeofence(context: Context) {
    fun watch(id: String, lat: Double, lon: Double, radius: Float) {}
    fun clear() {}
}
