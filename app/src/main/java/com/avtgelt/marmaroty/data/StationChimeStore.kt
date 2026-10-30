package com.avtgelt.marmaroty.data

import android.content.Context

/**
 * The collectible station chimes (res/raw/sfx_station_chime_<order>.ogg, Marmaray only).
 *
 * Version 1 of the unlock rule: a station is UNLOCKED when a journey ends there (the
 * user's final destination, so they got off), and SEEN when the train only passed it.
 * Unlocked stations play their own chime before the arrival announcement; the rest keep
 * the generic stop chime. A later version may check that the user really got off
 * (walking pace / leaving the station) to stop station-hopping.
 *
 * Only stop ids are kept, no times or locations, and only on the phone.
 */
class StationChimeStore(context: Context) {

    companion object {
        private const val PREF_NAME = "station_chimes"
        private const val KEY_SEEN = "seen"
        private const val KEY_UNLOCKED = "unlocked"
        const val LINE_ID = "marmaray_halkali_gebze"
    }

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    val seen: Set<String> get() = prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty()
    val unlocked: Set<String> get() = prefs.getStringSet(KEY_UNLOCKED, emptySet()).orEmpty()

    fun isUnlocked(stationId: String) = stationId in unlocked

    fun markSeen(stationId: String) {
        if (stationId in seen || isUnlocked(stationId)) return
        // getStringSet's set must not be modified in place: write a copy
        prefs.edit().putStringSet(KEY_SEEN, seen + stationId).apply()
    }

    /** Returns true the first time a station is unlocked. */
    fun unlock(stationId: String): Boolean {
        if (isUnlocked(stationId)) return false
        prefs.edit()
            .putStringSet(KEY_UNLOCKED, unlocked + stationId)
            .putStringSet(KEY_SEEN, seen - stationId)
            .apply()
        return true
    }
}
