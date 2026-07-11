package com.avtgelt.marmaroty.data

import com.avtgelt.marmaroty.data.Stop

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
}
