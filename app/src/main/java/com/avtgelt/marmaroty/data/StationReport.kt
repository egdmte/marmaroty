package com.avtgelt.marmaroty.data

import com.google.firebase.Timestamp

enum class ReportType(val title: String, val iconRes: String) {
    CROWDED("Kalabalık", "ic_report_crowded"),
    NORMAL("Normal", "ic_report_normal"),
    EMPTY("Sakin", "ic_report_empty"),
    ELEVATOR_BROKEN("Asansör Arızalı", "ic_report_elevator"),
    ESCALATOR_BROKEN("Merdiven Arızalı", "ic_report_escalator"),
    SECURITY("Güvenlik/Polis", "ic_report_security"),
    CLEANING("Temizlik", "ic_report_cleaning"),
    MUSICIAN("Müzisyen", "ic_report_music")
}

data class StationReport(
    val stationId: String = "",
    val reportType: String = "",
    val timestamp: Timestamp? = null,
    val userId: String = ""
)
