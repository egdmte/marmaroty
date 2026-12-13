package com.avtgelt.marmaroty.data

import android.content.Context
import android.content.SharedPreferences
import com.avtgelt.marmaroty.data.sync.CloudSync
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

class JourneyRepository(context: Context) {

    private val appContext = context.applicationContext

    private val prefs: SharedPreferences = context.getSharedPreferences("saved_journeys", Context.MODE_PRIVATE)
    private val gson = Gson()

    enum class SaveJourneyResult {
        SAVED,
        DUPLICATE,
        LIMIT_REACHED
    }

    companion object {
        // Free tier is capped; Pro (Tek Seferlik/Aylık/Yıllık) gets unlimited
        // saved routes, per the "Sınırsız kayıtlı rota" pricing page perk.
        const val MAX_FREE_SAVED_JOURNEYS = 3
    }

    /**
     * Saves a new favorite route.
     *
     * Returns DUPLICATE without saving if the exact same start/end/extra-stops
     * combination is already saved (e.g. from double-tapping the save button,
     * or saving the same route from two different screens) - previously this
     * had no duplicate check at all, so the same route could end up saved
     * multiple times with different ids, showing up as repeated cards on the
     * home screen.
     *
     * Returns LIMIT_REACHED without saving if a free-tier user has already
     * reached MAX_FREE_SAVED_JOURNEYS, so the caller can show an upsell
     * instead of silently succeeding.
     */
    fun saveJourney(
        start: String,
        end: String,
        extraStops: List<String> = emptyList(),
        lineId: String? = null,
        isPro: Boolean = false
    ): SaveJourneyResult {
        val currentList = getJourneys().toMutableList()

        val normalizedExtraStops = extraStops.map { it.trim().lowercase() }
        val isDuplicate = currentList.any { existing ->
            existing.startStation.trim().equals(start.trim(), ignoreCase = true) &&
                existing.endStation.trim().equals(end.trim(), ignoreCase = true) &&
                existing.extraStops.map { it.trim().lowercase() } == normalizedExtraStops
        }
        if (isDuplicate) {
            return SaveJourneyResult.DUPLICATE
        }

        if (!isPro && currentList.size >= MAX_FREE_SAVED_JOURNEYS) {
            return SaveJourneyResult.LIMIT_REACHED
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
        return SaveJourneyResult.SAVED
    }

    /** The same start/end/extra-stops check saveJourney() uses for DUPLICATE. */
    fun isSaved(start: String, end: String, extraStops: List<String> = emptyList()): Boolean {
        val normalizedExtraStops = extraStops.map { it.trim().lowercase() }
        return getJourneys().any { existing ->
            existing.startStation.trim().equals(start.trim(), ignoreCase = true) &&
                existing.endStation.trim().equals(end.trim(), ignoreCase = true) &&
                existing.extraStops.map { it.trim().lowercase() } == normalizedExtraStops
        }
    }

    fun deleteJourney(journeyId: String) {
        val currentList = getJourneys().toMutableList()
        currentList.removeAll { it.id == journeyId }
        saveList(currentList)
    }

    /**
     * Reads saved journeys, self-healing any duplicates left over from
     * before the duplicate check existed in saveJourney(). If cleanup
     * removes anything, the deduped list is persisted immediately so the
     * fix only needs to run once per stale entry.
     */
    fun getJourneys(): List<SavedJourney> {
        val json = prefs.getString("journeys_json", null) ?: return emptyList()
        val type = object : TypeToken<List<SavedJourney>>() {}.type
        val list: List<SavedJourney> = gson.fromJson(json, type) ?: emptyList()

        val deduped = dedupe(list)
        if (deduped.size != list.size) {
            saveList(deduped)
        }
        return deduped
    }

    /**
     * Keeps the first occurrence of each unique start/end/extra-stops
     * combination. The list is stored newest-first (saveJourney() does
     * currentList.add(0, ...)), so "first occurrence" means the newest
     * copy is kept and older stale duplicates are dropped.
     */
    private fun dedupe(list: List<SavedJourney>): List<SavedJourney> {
        val seenKeys = mutableSetOf<String>()
        val result = mutableListOf<SavedJourney>()
        for (journey in list) {
            val key = listOf(
                journey.startStation.trim().lowercase(),
                journey.endStation.trim().lowercase(),
                journey.extraStops.joinToString("|") { it.trim().lowercase() }
            ).joinToString("::")
            if (seenKeys.add(key)) {
                result.add(journey)
            }
        }
        return result
    }

    private fun saveList(list: List<SavedJourney>) {
        val json = gson.toJson(list)
        prefs.edit().putString("journeys_json", json).apply()
        CloudSync.requestSync(appContext)
    }

    /**
     * A route from another device or the web (CloudSync): replaces the one with the same id or
     * adds it, newest first. Not subject to the free limit: it's the user's own route elsewhere.
     */
    fun upsertFromSync(journey: SavedJourney) {
        val list = getJourneys().filterNot { it.id == journey.id } + journey
        saveList(list.sortedByDescending { it.timestamp })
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
