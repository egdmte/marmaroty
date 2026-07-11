package com.avtgelt.marmaroty.data

import com.avtgelt.marmaroty.data.Stop
import com.avtgelt.marmaroty.data.local.JourneyLog

object FareCalculator {
    fun calculateFare(startStationInfo: Stop, endStationInfo: Stop): Double {
        val stops = kotlin.math.abs(startStationInfo.order - endStationInfo.order) + 1

        // Fiyat Tarifesi (Örnek - 2024-2025)
        return when {
            stops <= 7 -> 15.00
            stops <= 14 -> 20.00
            stops <= 21 -> 25.00
            stops <= 28 -> 30.00
            stops <= 35 -> 33.00
            else -> 33.00 // Maksimum
        }
    }

    fun calculateRefund(fullFare: Double, actualFare: Double): Double {
        return fullFare - actualFare
    }

    /**
     * Resolves the fare for a logged journey by looking up its start/target
     * station names against the full station list. Mirrors the lookup logic
     * used in SavedJourneysAdapter so fare figures stay consistent across the
     * app. Returns 0.0 if either station can't be resolved (e.g. renamed or
     * removed station), same fallback SavedJourneysAdapter already uses.
     */
    fun resolveFareForJourney(journey: JourneyLog): Double {
        val allStops = AppData.getAllStops()
        val startStation = allStops.find { it.name.equals(journey.startStation, ignoreCase = true) }

        // targetStation may be a comma-separated list of stops; fare is calculated
        // to the final destination in that list.
        val lastTargetName = journey.targetStation.split(",").last().trim()
        val endStation = allStops.find { it.name.equals(lastTargetName, ignoreCase = true) }

        return if (startStation != null && endStation != null) {
            calculateFare(startStation, endStation)
        } else {
            0.0
        }
    }
}
