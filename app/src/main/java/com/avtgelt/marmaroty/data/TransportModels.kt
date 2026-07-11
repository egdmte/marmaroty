//TOUCHED: 1
package com.avtgelt.marmaroty.data

// 1. Şehir Modeli
data class City(
    val id: String, // "istanbul", "kocaeli"
    val name: String, // "İstanbul", "Kocaeli"
    val transportSystems: List<TransportSystem>
)

// 2. Ulaşım Sistemi Modeli
data class TransportSystem(
    val id: String, // "marmaray", "gaziray", "iett_otobus"
    val name: String, // "Marmaray", "Gaziray", "İETT Otobüs"
    val lines: List<Line>
)

// 3. Hat Modeli
data class Line(
    val id: String, // "marmaray_halkali_gebze"
    val name: String, // "Halkalı - Gebze"
    val stops: List<Stop>
)

// 4. Durak Modeli (Mevcut Station sınıfının daha jenerik hali)
data class Stop(
    val id: String, // "TR_IST_MRM_YENIKAPI"
    val name: String,
    val order: Int,
    val lat: Double,
    val lon: Double,
    val isUnderground: Boolean = false,
    val transferLines: List<String> = emptyList() // "m1a", "m2", "brt" gibi
)

// 5. İstasyon Tarife Modeli
data class StationSchedule(
    val stationName: String,
    val direction: String, // "Halkalı Yönüne" veya "Gebze Yönüne"
    val firstTrain: String,
    val lastTrain: String,
    val weekendLastTrain: String
)
