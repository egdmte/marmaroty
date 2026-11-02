package com.avtgelt.marmaroty.data.automation

/**
 * Trip values inside an automation's own text (Sesli oku, Bildirim göster, the web request body):
 * "{kalan_durak} durak kaldı" reads "3 durak kaldı". Turkish and English names both work; an
 * unknown name is left as written, so a typo shows up instead of vanishing.
 */
object AutomationText {

    data class Values(
        /** Stops still to come after the current one. */
        val stopsLeft: Int,
        /** The last stop reached (the start station before the first one). */
        val station: String,
        val destination: String,
        /** Local time, "HH:mm". */
        val time: String
    )

    private val NAME = Regex("""\{([a-zA-Z_ğüşıöçĞÜŞİÖÇ]+)\}""")

    fun fill(text: String, values: Values): String = NAME.replace(text) { match ->
        when (match.groupValues[1].lowercase()) {
            "kalan_durak", "stops_left" -> values.stopsLeft.toString()
            "istasyon", "station" -> values.station
            "son_durak", "destination" -> values.destination
            "saat", "time" -> values.time
            else -> match.value
        }
    }
}
