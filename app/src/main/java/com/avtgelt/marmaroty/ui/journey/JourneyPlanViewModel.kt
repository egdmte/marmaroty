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
 * State of the "Nereye?" screen: start (null = find automatically), destination, the extra
 * alarm stops added with "Durak ekle", and the planned transfers ("Aktarma ekle"): each one is
 * the destination of a further leg that starts where the leg before it ends.
 */
class JourneyPlanViewModel : ViewModel() {

    data class State(
        val from: StationChoice? = null,
        val to: StationChoice? = null,
        val extras: List<StationChoice> = emptyList(),
        val transfers: List<StationChoice> = emptyList()
    )

    sealed class Route {
        /** The first leg in [line], [start], [targets]; [legs] the ones after planned transfers. */
        data class Ready(val line: Line, val start: Stop, val targets: List<Stop>, val legs: List<Leg> = emptyList()) : Route()
        class Problem(@StringRes val message: Int, val args: Array<String> = emptyArray()) : Route()
    }

    /** A leg after a planned transfer: on [line] from [start] (the previous leg's end) to [target]. */
    data class Leg(val line: Line, val start: Stop, val target: Stop)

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

    fun addTransfer(choice: StationChoice) { _state.value = current.copy(transfers = current.transfers + choice) }

    fun setTransfer(index: Int, choice: StationChoice) {
        val transfers = current.transfers.toMutableList()
        if (index in transfers.indices) transfers[index] = choice
        _state.value = current.copy(transfers = transfers)
    }

    fun removeTransfer(index: Int) {
        _state.value = current.copy(transfers = current.transfers.filterIndexed { i, _ -> i != index })
    }

    /**
     * Where transfer [index] changes trains: the destination, or the previous transfer's station
     * (null while that isn't chosen). Its line is excluded from the next leg's choices.
     */
    fun transferPoint(index: Int): StationChoice? =
        if (index == 0) current.to else current.transfers.getOrNull(index - 1)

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
                val first = Route.Ready(line, stops.first()!!, stops.drop(1).filterNotNull())
                return withLegs(first, state.transfers)
            }
        }

        val offLine = names.firstOrNull { name -> toOption.line.stops.none { it.name.equals(name, ignoreCase = true) } }
        return if (offLine != null) {
            Route.Problem(R.string.msg_warning_station_not_on_line, arrayOf(offLine, toOption.line.name))
        } else {
            Route.Problem(R.string.msg_stations_not_on_line)
        }
    }

    /**
     * The legs after [first]: each transfer's line must have the station the previous leg ends
     * at (by name, as the trip service finds stations), and must go somewhere else from there.
     */
    private fun withLegs(first: Route.Ready, transfers: List<StationChoice>): Route {
        var end = first.targets.last()
        val legs = mutableListOf<Leg>()
        for (choice in transfers) {
            val option = choice.option ?: return Route.Problem(R.string.msg_select_stations)
            val start = option.line.stops.firstOrNull { it.name.equals(end.name, ignoreCase = true) }
                ?: return Route.Problem(R.string.msg_warning_station_not_on_line, arrayOf(end.name, option.line.name))
            if (start.name.equals(option.stop.name, ignoreCase = true)) return Route.Problem(R.string.plan_transfer_same_station)
            legs += Leg(option.line, start, option.stop)
            end = option.stop
        }
        return first.copy(legs = legs)
    }
}
