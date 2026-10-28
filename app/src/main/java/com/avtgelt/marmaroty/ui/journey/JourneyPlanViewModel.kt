package com.avtgelt.marmaroty.ui.journey

import android.location.Location
import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.Line
import com.avtgelt.marmaroty.data.Stop

/**
 * State of the "Nereye?" screen: start (null = find automatically), destination and
 * the extra alarm stops added with "Durak ekle".
 */
class JourneyPlanViewModel : ViewModel() {

    data class State(
        val from: StationChoice? = null,
        val to: StationChoice? = null,
        val extras: List<StationChoice> = emptyList()
    )

    sealed class Route {
        data class Ready(val line: Line, val start: Stop, val targets: List<Stop>) : Route()
        class Problem(@StringRes val message: Int, val args: Array<String> = emptyArray()) : Route()
    }

    private val _state = MutableLiveData(State())
    val state: LiveData<State> = _state
    private val current get() = _state.value ?: State()

    fun setFrom(choice: StationChoice) { _state.value = current.copy(from = choice) }
    fun setTo(choice: StationChoice) { _state.value = current.copy(to = choice) }
    fun addExtra(choice: StationChoice) { _state.value = current.copy(extras = current.extras + choice) }

    fun setExtra(index: Int, choice: StationChoice) {
        val extras = current.extras.toMutableList()
        if (index in extras.indices) extras[index] = choice
        _state.value = current.copy(extras = extras)
    }

    fun removeExtra(index: Int) {
        _state.value = current.copy(extras = current.extras.filterIndexed { i, _ -> i != index })
    }

    /**
     * Nearest station on the destination's line, so "Otomatik bul" can't pick a
     * station of another line (the old screen used the nearest stop of any line and
     * then failed the same-line check). Same 50 km cut-off as before.
     */
    fun nearestStopOn(line: Line, location: Location): Stop? {
        val result = FloatArray(1)
        return line.stops
            .map { stop ->
                Location.distanceBetween(location.latitude, location.longitude, stop.lat, stop.lon, result)
                stop to result[0]
            }
            .minByOrNull { it.second }
            ?.takeIf { it.second < 50_000f }
            ?.first
    }

    /**
     * The tracking service follows one line, so start, extra stops and destination
     * must all be on it. Prefers the destination's line, then any line that has every
     * picked station by name (e.g. a stop picked "via Marmaray" that also exists on YHT).
     */
    fun resolveRoute(start: Stop): Route {
        val state = current
        val toOption = state.to?.option ?: return Route.Problem(R.string.msg_select_stations)
        val targetNames = state.extras.mapNotNull { it.option?.stop?.name } + toOption.stop.name
        val names = listOf(start.name) + targetNames

        val candidates = listOf(toOption.line) + AppData.cities
            .flatMap { it.transportSystems }.flatMap { it.lines }
            .filter { it.id != toOption.line.id }

        for (line in candidates) {
            val stops = names.map { name -> line.stops.firstOrNull { it.name.equals(name, ignoreCase = true) } }
            if (stops.all { it != null }) {
                return Route.Ready(line, stops.first()!!, stops.drop(1).filterNotNull())
            }
        }

        val offLine = names.firstOrNull { name -> toOption.line.stops.none { it.name.equals(name, ignoreCase = true) } }
        return if (offLine != null) {
            Route.Problem(R.string.msg_warning_station_not_on_line, arrayOf(offLine, toOption.line.name))
        } else {
            Route.Problem(R.string.msg_stations_not_on_line)
        }
    }
}
