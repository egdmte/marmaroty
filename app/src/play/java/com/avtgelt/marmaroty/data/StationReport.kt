package com.avtgelt.marmaroty.data

import com.google.firebase.Timestamp

/** A station report as stored in Firestore (Play build; ReportRepository). */
data class StationReport(
    val stationId: String = "",
    val reportType: String = "",
    val timestamp: Timestamp? = null,
    val userId: String = ""
)
