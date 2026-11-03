package com.avtgelt.marmaroty.data

import android.content.Context
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.util.Date

/** Station reports. Play build: Firestore ("station_reports" collection). */
class ReportRepository(private val context: Context) {

    companion object {
        const val AVAILABLE = true
    }

    private val db = FirebaseFirestore.getInstance()
    private val reportsCollection = db.collection("station_reports")

    suspend fun addReport(stationId: String, reportType: ReportType, userId: String): Boolean {
        // Anti-spam check
        val prefs = context.getSharedPreferences("report_prefs", Context.MODE_PRIVATE)
        val lastReportTime = prefs.getLong("last_report_$stationId", 0L)
        val currentTime = System.currentTimeMillis()

        if (currentTime - lastReportTime < 5 * 60 * 1000) { // 5 minutes
            return false // Spam limit
        }

        val report = StationReport(
            stationId = stationId,
            reportType = reportType.name,
            timestamp = Timestamp.now(),
            userId = userId
        )

        return try {
            reportsCollection.add(report).await()
            prefs.edit().putLong("last_report_$stationId", currentTime).apply()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun getLiveReports(stationId: String): Map<String, Int> {
        val thirtyMinutesAgo = Date(System.currentTimeMillis() - 30 * 60 * 1000)

        return try {
            val snapshot = reportsCollection
                .whereEqualTo("stationId", stationId)
                .whereGreaterThan("timestamp", Timestamp(thirtyMinutesAgo))
                .get()
                .await()

            val counts = mutableMapOf<String, Int>()
            for (doc in snapshot.documents) {
                val type = doc.getString("reportType")
                if (type != null) {
                    counts[type] = counts.getOrDefault(type, 0) + 1
                }
            }
            counts
        } catch (e: Exception) {
            e.printStackTrace()
            emptyMap()
        }
    }
}
