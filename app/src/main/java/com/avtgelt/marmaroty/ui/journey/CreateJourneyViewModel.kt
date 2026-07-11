package com.avtgelt.marmaroty.ui.journey

import android.app.Application
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.data.Line
import com.avtgelt.marmaroty.data.Stop
import com.avtgelt.marmaroty.data.JourneyRepository

class CreateJourneyViewModel(application: Application) : AndroidViewModel(application) {

    private val journeyRepository = JourneyRepository(application)
    private val billingRepository = BillingRepository(application)

    private val _nearestStop = MutableLiveData<Stop?>()
    val nearestStop: LiveData<Stop?> = _nearestStop

    private val _selectedLine = MutableLiveData<Line?>()
    val selectedLine: LiveData<Line?> = _selectedLine

    private val _validationMessage = MutableLiveData<Int>()
    val validationMessage: LiveData<Int> = _validationMessage

    private val _validationMessageArgs = MutableLiveData<Array<String>>()
    val validationMessageArgs: LiveData<Array<String>> = _validationMessageArgs

    private val _navigateToJourney = MutableLiveData<Map<String, String>>()
    val navigateToJourney: LiveData<Map<String, String>> = _navigateToJourney

    fun findNearestStop(location: Location) {
        val allStops = AppData.getAllStops()
        var minDistance = Float.MAX_VALUE
        var nearest: Stop? = null

        for (stop in allStops) {
            val results = FloatArray(1)
            Location.distanceBetween(location.latitude, location.longitude, stop.lat, stop.lon, results)
            if (results[0] < minDistance) {
                minDistance = results[0]
                nearest = stop
            }
        }

        if (minDistance < 50000 && nearest != null) {
            _nearestStop.value = nearest
            autoSelectLineForStop(nearest)
        }
    }

    private fun autoSelectLineForStop(stop: Stop) {
        val lineOfNearestStop = AppData.cities.flatMap { it.transportSystems }.flatMap { it.lines }.find { line -> line.stops.any { it.id == stop.id } }
        lineOfNearestStop?.let {
            _selectedLine.value = it
        }
    }

    fun selectLine(lineName: String) {
        AppData.cities.forEach { city ->
            city.transportSystems.forEach { system ->
                system.lines.forEach { line ->
                     val displayName = "${city.name} - ${line.name}"
                     if (displayName == lineName) {
                         _selectedLine.value = line
                         return
                     }
                }
            }
        }
    }

    fun selectLineById(lineId: String) {
        val line = AppData.getLineById(lineId)
        if (line != null) {
            _selectedLine.value = line
        }
    }

    fun validateAndStart(startName: String, endNames: String) {
        val trimmedStart = startName.trim()
        val trimmedEnds = endNames.trim().removeSuffix(",")

        if (trimmedStart.isBlank() || trimmedEnds.isBlank()) {
            _validationMessage.value = R.string.msg_select_stations
            return
        }
        val currentLine = selectedLine.value
        if (currentLine == null) {
             _validationMessage.value = R.string.msg_select_line
            return
        }

        val startStation = currentLine.stops.find { it.name.equals(trimmedStart, ignoreCase = true) }
        val endStationList = trimmedEnds.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val endStations = endStationList.map { endName ->
            currentLine.stops.find { it.name.equals(endName, ignoreCase = true) }
        }

        if (startStation == null || endStations.any { it == null }) {
            val allStops = AppData.getAllStops()
            val startOtherLine = allStops.find { it.name.equals(trimmedStart, ignoreCase = true) }

            if (startOtherLine != null && startStation == null) {
                _validationMessage.value = R.string.msg_warning_station_not_on_line
                _validationMessageArgs.value = arrayOf(trimmedStart, currentLine.name)
            } else if (endStations.any { it == null }) {
                val notFound = endStationList.firstOrNull { endName -> currentLine.stops.none { it.name.equals(endName, ignoreCase = true) } } ?: ""
                _validationMessage.value = R.string.msg_warning_station_not_on_line
                _validationMessageArgs.value = arrayOf(notFound, currentLine.name)
            } else {
                _validationMessage.value = R.string.msg_stations_not_on_line
            }
            return
        }

        val city = AppData.cities.find { city ->
            city.transportSystems.any { sys -> sys.lines.any { l -> l.id == currentLine.id } }
        }

        _navigateToJourney.value = mapOf(
            "start" to startStation.name,
            "end" to endStations.filterNotNull().joinToString(",") { it.name },
            "lineId" to currentLine.id,
            "cityId" to (city?.id ?: "")
        )
    }

    fun saveRoute(startName: String, endNames: String) {
        val trimmedStart = startName.trim()
        val trimmedEnds = endNames.trim().removeSuffix(",")

        if (trimmedStart.isBlank() || trimmedEnds.isBlank()) {
             _validationMessage.value = R.string.msg_please_select_stops
            return
        }
        val currentLine = selectedLine.value
        if (currentLine == null) {
            _validationMessage.value = R.string.msg_please_select_line
            return
        }

        val startStation = currentLine.stops.find { it.name.equals(trimmedStart, ignoreCase = true) }
        val endStations = trimmedEnds.split(",").map { it.trim() }.filter { it.isNotBlank() }.map { endName ->
            currentLine.stops.find { it.name.equals(endName, ignoreCase = true) }
        }

        if (startStation != null && endStations.all { it != null } && endStations.isNotEmpty()) {
             val targetList = endStations.filterNotNull().map { it.name }
             val isPro = billingRepository.getLocalPlan() != "free"
             val result = journeyRepository.saveJourney(
                 start = startStation.name,
                 end = targetList.last(),
                 extraStops = if (targetList.size > 1) targetList.dropLast(1) else emptyList(),
                 lineId = currentLine.id,
                 isPro = isPro
             )

             when (result) {
                 JourneyRepository.SaveJourneyResult.SAVED -> {
                     _validationMessage.value = R.string.msg_route_saved
                     _validationMessageArgs.value = null
                 }
                 JourneyRepository.SaveJourneyResult.DUPLICATE -> {
                     _validationMessage.value = R.string.msg_route_already_saved
                     _validationMessageArgs.value = null
                 }
                 JourneyRepository.SaveJourneyResult.LIMIT_REACHED -> {
                     _validationMessage.value = R.string.msg_saved_journey_limit_reached
                     _validationMessageArgs.value = arrayOf(JourneyRepository.MAX_FREE_SAVED_JOURNEYS.toString())
                 }
             }
        } else {
             _validationMessage.value = R.string.msg_stops_invalid_save
        }
    }
}
