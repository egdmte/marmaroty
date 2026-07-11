package com.avtgelt.marmaroty.data

object MarmarayLine {

    val stations: List<Station> = AppData.cities.find { it.id == "istanbul" }
        ?.transportSystems?.find { it.id == "marmaray" }
        ?.lines?.firstOrNull()?.stops?.map { stop ->
            Station(
                id = stop.id, // Use unique String ID
                name = stop.name,
                order = stop.order,
                lat = stop.lat,
                lon = stop.lon,
                isUnderground = stop.isUnderground,
                transferLines = stop.transferLines
            )
        } ?: emptyList()

    fun getStationsBetween(start: String, end: String): List<Station> {
        val startIndex = stations.indexOfFirst { it.name == start }
        val endIndex = stations.indexOfFirst { it.name == end }

        if (startIndex == -1 || endIndex == -1) return emptyList()

        return if (startIndex < endIndex) {
            stations.subList(startIndex, endIndex + 1)
        } else {
            stations.subList(endIndex, startIndex + 1).reversed()
        }
    }

    fun getStationByName(name: String): Station? {
        return stations.find { it.name == name }
    }
}
