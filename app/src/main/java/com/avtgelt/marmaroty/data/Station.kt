package com.avtgelt.marmaroty.data

data class Station(
    val id: String,
    val name: String,
    val order: Int,
    val lat: Double,
    val lon: Double,
    val isUnderground: Boolean = false,
    val transferLines: List<String> = emptyList()
) {
    override fun toString(): String {
        return name
    }
}
