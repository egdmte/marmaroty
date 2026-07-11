package com.avtgelt.marmaroty.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

class JourneyRepository(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("saved_journeys", Context.MODE_PRIVATE)
    private val gson = Gson()

    companion object {
        // Free tier is capped; Pro (Tek Seferlik/Aylık/Yıllık) gets unlimited
        // saved routes, per the "Sınırsız kayıtlı rota" pricing page perk.
        const val MAX_FREE_SAVED_JOURNEYS = 3
    }

    /**
     * Saves a new favorite route. Returns false without saving if a free-tier
     * user has already reached MAX_FREE_SAVED_JOURNEYS, so the caller can show
     * an upsell instead of silently succeeding.
     */
    fun saveJourney(
        start: String,
        end: String,
        extraStops: List<String> = emptyList(),
        lineId: String? = null,
        isPro: Boolean = false
    ): Boolean {
        val currentList = getJourneys().toMutableList()

        if (!isPro && currentList.size >= MAX_FREE_SAVED_JOURNEYS) {
            return false
        }

        val newJourney = SavedJourney(
            id = UUID.randomUUID().toString(),
            startStation = start,
            endStation = end,
            extraStops = extraStops,
            lineId = lineId
        )
        currentList.add(0, newJourney) // Add to top
        saveList(currentList)
        return true
    }

    fun deleteJourney(journeyId: String) {
        val currentList = getJourneys().toMutableList()
        currentList.removeAll { it.id == journeyId }
        saveList(currentList)
    }

    fun getJourneys(): List<SavedJourney> {
        val json = prefs.getString("journeys_json", null) ?: return emptyList()
        val type = object : TypeToken<List<SavedJourney>>() {}.type
        return gson.fromJson(json, type)
    }

    private fun saveList(list: List<SavedJourney>) {
        val json = gson.toJson(list)
        prefs.edit().putString("journeys_json", json).apply()
    }

    fun mergeJourneys(remoteList: List<SavedJourney>) {
        val currentList = getJourneys().toMutableList()
        val currentIds = currentList.map { it.id }.toSet()
        var changed = false

        for (remote in remoteList) {
            if (!currentIds.contains(remote.id)) {
                currentList.add(remote)
                changed = true
            }
        }

        if (changed) {
            currentList.sortByDescending { it.timestamp }
            saveList(currentList)
        }
    }

    fun getAllJourneys(): List<SavedJourney> {
        return getJourneys()
    }
}
