package com.avtgelt.marmaroty.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "journey_logs")
data class JourneyLog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val startStation: String = "",
    val targetStation: String = "",
    val startTime: Long = 0,
    val endTime: Long = 0,
    val status: String = "", // "COMPLETED", "CANCELLED"
    val lineId: String? = null,
    val cityId: String? = null
)
