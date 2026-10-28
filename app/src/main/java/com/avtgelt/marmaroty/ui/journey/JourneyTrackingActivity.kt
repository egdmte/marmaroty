package com.avtgelt.marmaroty.ui.journey

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.JourneyAdapter
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.FamilyRepository
import com.avtgelt.marmaroty.data.Station
import com.avtgelt.marmaroty.service.JourneyService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class JourneyTrackingActivity : AppCompatActivity(), JourneyAdapter.OnStationChangedListener {

    private lateinit var journeyAdapter: JourneyAdapter
    private lateinit var recyclerView: RecyclerView
    private lateinit var tvRoute: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnStop: Button
    private var stations: List<Station> = emptyList()

    // Other family members' live stations, flagged directly on the station
    // timeline below (same "mark this row" idea as the current-station dot
    // and target-station innerDot already use) rather than a separate
    // summary row. Polled while this screen is visible since there's no
    // push channel for it yet.
    private val familyRepository by lazy { FamilyRepository(this) }
    private val avarIdRepo by lazy { AvarIdRepository(this) }
    private var familyPollJob: Job? = null

    companion object {
        private const val FAMILY_POLL_INTERVAL_MS = 15_000L
    }

    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == JourneyService.ACTION_JOURNEY_UPDATE) {
                val currentStation = intent.getStringExtra(JourneyService.EXTRA_CURRENT_STATION)
                val nextStation = intent.getStringExtra(JourneyService.EXTRA_NEXT_STATION)
                val distance = intent.getFloatExtra(JourneyService.EXTRA_REMAINING_DISTANCE, 0f)
                val isArrived = intent.getBooleanExtra(JourneyService.EXTRA_IS_ARRIVED, false)

                if (::journeyAdapter.isInitialized) {
                    journeyAdapter.updateProgress(currentStation, nextStation)
                }

                updateStatusUI(nextStation, distance, isArrived)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_journey_tracking)
        applyTopSystemBarPadding()

        // Aktif yolculukta ekranın kapanmaması (ayara bağlı)
        val prefs = getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("pref_keep_screen_on", true)) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        tvRoute = findViewById(R.id.tvRoute)
        tvStatus = findViewById(R.id.tvStatus)
        btnStop = findViewById(R.id.btnStop)

        val lineId = intent.getStringExtra("EXTRA_LINE_ID")
        val cityId = intent.getStringExtra("EXTRA_CITY_ID")
        val startStationName = intent.getStringExtra(JourneyService.EXTRA_START_STATION)
        val targetStationNames = intent.getStringArrayExtra(JourneyService.EXTRA_TARGET_STATION)?.toList() ?: emptyList()

        tvRoute.text = if (targetStationNames.isNotEmpty()) {
            "$startStationName → ${targetStationNames.last()}"
        } else {
            startStationName ?: ""
        }

        btnStop.setOnClickListener {
            stopJourney()
        }

        val line = AppData.cities.find { it.id == cityId }?.transportSystems?.flatMap { it.lines }?.find { it.id == lineId }

        if (line != null && startStationName != null) {
            val startIndex = line.stops.indexOfFirst { it.name == startStationName }
            val lastTarget = targetStationNames.lastOrNull()
            val endIndex = if (lastTarget != null) line.stops.indexOfFirst { it.name == lastTarget } else -1

            val stopsForDisplay = when {
                startIndex == -1 -> emptyList()
                endIndex == -1 -> line.stops.subList(startIndex, line.stops.size)
                startIndex <= endIndex -> line.stops.subList(startIndex, endIndex + 1)
                else -> line.stops.subList(endIndex, startIndex + 1).reversed()
            }

            this.stations = stopsForDisplay.map {
                Station(it.id, it.name, it.order, it.lat, it.lon, it.isUnderground, it.transferLines)
            }

            recyclerView = findViewById(R.id.rvStations)
            recyclerView.layoutManager = LinearLayoutManager(this)
            journeyAdapter = JourneyAdapter(this.stations, targetStationNames)
            recyclerView.adapter = journeyAdapter
            journeyAdapter.setOnStationChangedListener(this)

            // Start the service
            Intent(this, JourneyService::class.java).also { serviceIntent ->
                serviceIntent.action = JourneyService.ACTION_START_ROUTE_TRACKING
                serviceIntent.putExtra(JourneyService.EXTRA_START_STATION, startStationName)
                serviceIntent.putExtra(JourneyService.EXTRA_TARGET_STATION, targetStationNames.toTypedArray())
                serviceIntent.putExtra("EXTRA_LINE_ID", lineId)
                serviceIntent.putExtra("EXTRA_CITY_ID", cityId)
                startService(serviceIntent)
            }
        } else {
            Toast.makeText(this, getString(R.string.error_line_not_found), Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun updateStatusUI(nextStation: String?, distance: Float, isArrived: Boolean) {
        if (isArrived) {
            tvStatus.text = getString(R.string.status_arrived_at, nextStation)
        } else {
            val distanceStr = if (distance >= 1000) {
                getString(R.string.format_distance_km, distance / 1000f)
            } else {
                getString(R.string.format_distance_m, distance.toInt())
            }

            // Estimation: ~50km/h average. 700-800 m/min is a good rule of thumb for metro with stops.
            val minutes = (distance / 750).toInt()
            val timeStr = if (minutes > 0) " ($minutes dk)" else ""

            tvStatus.text = getString(R.string.status_next_info, nextStation, distanceStr, timeStr)
        }
    }

    private fun stopJourney() {
        Intent(this, JourneyService::class.java).also { intent ->
            stopService(intent)
        }
        finish()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(JourneyService.ACTION_JOURNEY_UPDATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(updateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(updateReceiver, filter)
        }
        startFamilyLivePolling()
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(updateReceiver)
        familyPollJob?.cancel()
    }

    private fun startFamilyLivePolling() {
        familyPollJob?.cancel()
        familyPollJob = lifecycleScope.launch {
            while (isActive) {
                loadFamilyLive()
                delay(FAMILY_POLL_INTERVAL_MS)
            }
        }
    }

    private suspend fun loadFamilyLive() {
        if (!::journeyAdapter.isInitialized) return

        val result = familyRepository.getStatus()
        val status = (result as? FamilyRepository.FamilyResult.Success)?.data
        if (status == null || !status.inFamily) {
            journeyAdapter.updateFamilyStations(emptyMap())
            return
        }

        val myUserId = avarIdRepo.getSavedUser()?.userId
        val liveMembers = status.members.filter {
            !it.currentStation.isNullOrBlank() && it.userId != myUserId
        }

        val byStation = mutableMapOf<String, MutableList<String>>()
        for (member in liveMembers) {
            val label = member.displayName?.takeIf { it.isNotBlank() }
                ?: member.handle?.takeIf { it.isNotBlank() }
                ?: getString(R.string.user_name_placeholder)
            val initial = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            val stationKey = member.currentStation!!
            byStation.getOrPut(stationKey) { mutableListOf() }.add(initial)
        }
        journeyAdapter.updateFamilyStations(byStation)
    }

    override fun onStationChanged(stationName: String) {
        val layoutManager = recyclerView.layoutManager as LinearLayoutManager
        val position = stations.indexOfFirst { it.name == stationName }

        if (position != -1) {
            layoutManager.scrollToPositionWithOffset(position, 0)
        }
    }
}