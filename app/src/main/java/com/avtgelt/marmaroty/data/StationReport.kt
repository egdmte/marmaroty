package com.avtgelt.marmaroty.data

import android.content.Context
import com.avtgelt.marmaroty.R
import com.google.firebase.Timestamp

enum class ReportType(val iconRes: String) {
    CROWDED("ic_report_crowded"),
    NORMAL("ic_report_normal"),
    EMPTY("ic_report_empty"),
    ELEVATOR_BROKEN("ic_report_elevator"),
    ESCALATOR_BROKEN("ic_report_escalator"),
    SECURITY("ic_report_security"),
    CLEANING("ic_report_cleaning"),
    MUSICIAN("ic_report_music");

    fun localizedTitle(context: Context): String = when (this) {
        CROWDED -> context.getString(R.string.report_type_crowded)
        NORMAL -> context.getString(R.string.report_type_normal)
        EMPTY -> context.getString(R.string.report_type_empty)
        ELEVATOR_BROKEN -> context.getString(R.string.report_type_elevator_broken)
        ESCALATOR_BROKEN -> context.getString(R.string.report_type_escalator_broken)
        SECURITY -> context.getString(R.string.report_type_security)
        CLEANING -> context.getString(R.string.report_type_cleaning)
        MUSICIAN -> context.getString(R.string.report_type_musician)
    }
}

data class StationReport(
    val stationId: String = "",
    val reportType: String = "",
    val timestamp: Timestamp? = null,
    val userId: String = ""
)
