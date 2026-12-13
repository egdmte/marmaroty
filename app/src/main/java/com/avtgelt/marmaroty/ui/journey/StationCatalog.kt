package com.avtgelt.marmaroty.ui.journey

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.Line
import com.avtgelt.marmaroty.data.Stop

/**
 * Lines offered in the station sheet (Figma selectionb 624:317), in chip order.
 * Ankaray is in AppData but intentionally left out of this screen (user decision).
 */
enum class PickerLine(
    val systemId: String,
    @StringRes val chipLabel: Int,
    @StringRes val viaLabel: Int,
    @DrawableRes val icon: Int
) {
    MARMARAY("marmaray", R.string.line_chip_marmaray, R.string.station_via_marmaray, R.drawable.ic_marmaray),
    YHT("yht", R.string.line_chip_yht, R.string.station_via_yht, R.drawable.ic_fasttrain),
    BASKENTRAY("baskentray", R.string.line_chip_baskentray, R.string.station_via_baskentray, R.drawable.ic_line_train)
}

/** One pickable row: the same station name can exist on several lines (e.g. Halkalı). */
data class StationOption(val stop: Stop, val line: Line, val pickerLine: PickerLine)

/** What the user picked for a row on the plan screen; ids only, so it survives a Bundle. */
data class StationChoice(val stopId: String, val lineId: String) {
    val option: StationOption? get() = StationCatalog.find(stopId, lineId)
}

object StationCatalog {

    /** Every station of the offered lines, grouped by line in chip order. */
    val options: List<StationOption> by lazy {
        val systems = AppData.cities.flatMap { it.transportSystems }
        PickerLine.values().flatMap { pickerLine ->
            systems.filter { it.id == pickerLine.systemId }
                .flatMap { it.lines }
                .flatMap { line -> line.stops.map { StationOption(it, line, pickerLine) } }
        }
    }

    fun find(stopId: String, lineId: String): StationOption? =
        options.firstOrNull { it.stop.id == stopId && it.line.id == lineId }

    fun pickerLineOf(lineId: String?): PickerLine? =
        options.firstOrNull { it.line.id == lineId }?.pickerLine

    fun firstIndexOf(pickerLine: PickerLine): Int = options.indexOfFirst { it.pickerLine == pickerLine }

    /**
     * Where a planned transfer at [fromName] can go: the stations of the other lines that stop
     * there (by name, as the trip service matches stations), [fromName] itself left out.
     */
    fun transferOptions(fromName: String, excludeLineId: String?): List<StationOption> =
        options.filter { option ->
            option.line.id != excludeLineId &&
                !option.stop.name.equals(fromName, ignoreCase = true) &&
                option.line.stops.any { it.name.equals(fromName, ignoreCase = true) }
        }
}
