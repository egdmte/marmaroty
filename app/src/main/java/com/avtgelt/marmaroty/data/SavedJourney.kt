package com.avtgelt.marmaroty.data

data class SavedJourney(
    val id: String = "",
    val startStation: String = "",
    val endStation: String = "",
    val extraStops: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
    val lineId: String? = null
)
