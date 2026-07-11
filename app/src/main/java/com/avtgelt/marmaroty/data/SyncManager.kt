package com.avtgelt.marmaroty.data

import android.content.Context
import android.content.SharedPreferences
import com.avtgelt.marmaroty.data.local.JourneyDao
import com.avtgelt.marmaroty.data.local.JourneyLog
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await

class SyncManager(private val context: Context, private val dao: JourneyDao, private val repository: JourneyRepository) {

    private val db = FirebaseFirestore.getInstance()
    private val prefs: SharedPreferences = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    enum class SyncResolution {
        KEEP_LOCAL,
        KEEP_REMOTE
    }

    suspend fun syncAll(userId: String, resolution: SyncResolution? = null): Boolean {
        // Run syncs in sequence or parallel. For simplicity, sequence.
        val journeys = syncJourneys(userId, resolution)
        val saved = syncSavedJourneys(userId, resolution)
        val prefsSynced = syncPreferences(userId, resolution)
        return journeys && saved && prefsSynced
    }

    private suspend fun syncPreferences(userId: String, resolution: SyncResolution?): Boolean {
        return try {
            val userPrefsRef = db.collection("users").document(userId).collection("settings").document("preferences")
            val snapshot = userPrefsRef.get().await()

            val localTimestamp = prefs.getLong("prefs_timestamp", 0L)
            val remoteTimestamp = snapshot.getLong("timestamp") ?: 0L

            val localPrefs = getLocalPreferences()

            if (snapshot.exists() && snapshot.data != null) {
                if (resolution == null && localTimestamp > remoteTimestamp) {
                    // Conflict: local is newer, but remote exists
                    throw SyncConflictException("Preferences conflict")
                }

                if (resolution == SyncResolution.KEEP_REMOTE || localTimestamp <= remoteTimestamp) {
                    // Restore from server
                    val remoteData = snapshot.data!!
                    val editor = prefs.edit()
                    remoteData.forEach { (key, value) ->
                        when (value) {
                            is Boolean -> editor.putBoolean(key, value)
                            is Long -> editor.putInt(key, value.toInt())
                            is String -> editor.putString(key, value)
                        }
                    }
                    editor.putLong("prefs_timestamp", remoteTimestamp) // align timestamp
                    editor.apply()
                } else {
                    // KEEP_LOCAL: Upload local data
                    val newTimestamp = System.currentTimeMillis()
                    userPrefsRef.set(localPrefs + ("timestamp" to newTimestamp)).await()
                    prefs.edit().putLong("prefs_timestamp", newTimestamp).apply()
                }
            } else {
                // No remote data, upload local for the first time
                val newTimestamp = System.currentTimeMillis()
                userPrefsRef.set(localPrefs + ("timestamp" to newTimestamp)).await()
                prefs.edit().putLong("prefs_timestamp", newTimestamp).apply()
            }
            true
        } catch (e: Exception) {
            if (e is SyncConflictException) throw e // re-throw to be caught in activity
            e.printStackTrace()
            false
        }
    }

    private suspend fun syncSavedJourneys(userId: String, resolution: SyncResolution?): Boolean {
        return try {
            val userSavedRef = db.collection("users").document(userId).collection("saved_journeys")
            val snapshot = userSavedRef.get().await()
            val remoteList = if (!snapshot.isEmpty) snapshot.toObjects(SavedJourney::class.java) else emptyList()
            val localList = repository.getJourneys()

            val remoteTimestamp = snapshot.documents.maxOfOrNull { it.getLong("timestamp") ?: 0L } ?: 0L
            val localTimestamp = localList.maxOfOrNull { it.timestamp } ?: 0L

            if (resolution == null && localTimestamp > remoteTimestamp && remoteList.isNotEmpty()) {
                throw SyncConflictException("Saved journeys conflict")
            }

            if (resolution == SyncResolution.KEEP_REMOTE || localTimestamp <= remoteTimestamp) {
                repository.mergeJourneys(remoteList)
                uploadSavedJourneys(userId, repository.getJourneys())
            } else { // KEEP_LOCAL
                uploadSavedJourneys(userId, localList)
            }
            true
        } catch (e: Exception) {
            if (e is SyncConflictException) throw e
            e.printStackTrace()
            false
        }
    }

    private suspend fun syncJourneys(userId: String, resolution: SyncResolution?): Boolean {
        return try {
            val userJourneysRef = db.collection("users").document(userId).collection("journeys")
            val snapshot: QuerySnapshot = userJourneysRef.get().await()
            val remoteJourneys = if (!snapshot.isEmpty) snapshot.toObjects(JourneyLog::class.java) else emptyList()
            val localJourneys = dao.getAllJourneys().first()

            val remoteTimestamp = remoteJourneys.maxOfOrNull { it.startTime } ?: 0L
            val localTimestamp = localJourneys.maxOfOrNull { it.startTime } ?: 0L

            if (resolution == null && localTimestamp > remoteTimestamp && remoteJourneys.isNotEmpty()) {
                throw SyncConflictException("Journey history conflict")
            }

            if (resolution == SyncResolution.KEEP_REMOTE || localTimestamp <= remoteTimestamp) {
                remoteJourneys.forEach { dao.insertJourney(it) }
                uploadJourneyHistory(userId, dao.getAllJourneys().first())
            } else { // KEEP_LOCAL
                uploadJourneyHistory(userId, localJourneys)
            }
            true
        } catch (e: Exception) {
            if (e is SyncConflictException) throw e
            e.printStackTrace()
            false
        }
    }

    private fun getLocalPreferences(): Map<String, Any> {
        return mapOf(
            "pref_sound" to prefs.getBoolean("pref_sound", true),
            "pref_vibration" to prefs.getBoolean("pref_vibration", true),
            "pref_keep_screen_on" to prefs.getBoolean("pref_keep_screen_on", false),
            "pref_dark_mode" to prefs.getBoolean("pref_dark_mode", false),
            "pref_intermediate_notify" to prefs.getBoolean("pref_intermediate_notify", true),
            "pref_alarm_mode" to prefs.getBoolean("pref_alarm_mode", true),
            "pref_alarm_distance" to prefs.getInt("pref_alarm_distance", 200),
            "font_preference" to (prefs.getString("font_preference", "haskoy") ?: "haskoy"),
            "pref_shake_to_report" to prefs.getBoolean("pref_shake_to_report", true)
        )
    }

    private suspend fun uploadSavedJourneys(userId: String, journeys: List<SavedJourney>) {
        val userSavedRef = db.collection("users").document(userId).collection("saved_journeys")
        val batch = db.batch()
        val newTimestamp = System.currentTimeMillis()
        for (item in journeys) {
            val docId = if (item.id.isBlank()) java.util.UUID.randomUUID().toString() else item.id
            val itemToSave = item.copy(id = docId, timestamp = newTimestamp)
            val docRef = userSavedRef.document(docId)
            batch.set(docRef, itemToSave)
        }
        batch.commit().await()
    }

    private suspend fun uploadJourneyHistory(userId: String, journeys: List<JourneyLog>) {
        val userJourneysRef = db.collection("users").document(userId).collection("journeys")
        val batch = db.batch()
        for (journey in journeys) {
            val docId = journey.startTime.toString()
            val docRef = userJourneysRef.document(docId)
            batch.set(docRef, journey)
        }
        batch.commit().await()
    }

    class SyncConflictException(message: String) : Exception(message)
}
