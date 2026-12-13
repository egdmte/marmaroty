package com.avtgelt.marmaroty.data

import android.content.Context

/**
 * Station reports. F-Droid build: not available yet (they live in Firestore; they move to our own
 * API later, user 2026-11-03). The station sheet isn't offered in this build.
 */
@Suppress("UNUSED_PARAMETER")
class ReportRepository(private val context: Context) {
    companion object {
        const val AVAILABLE = false
    }

    suspend fun addReport(stationId: String, reportType: ReportType, userId: String): Boolean = false

    suspend fun getLiveReports(stationId: String): Map<String, Int> = emptyMap()
}
