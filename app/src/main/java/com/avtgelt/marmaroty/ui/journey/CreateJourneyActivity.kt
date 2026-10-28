package com.avtgelt.marmaroty.ui.journey

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.MultiAutoCompleteTextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.AppData
import com.avtgelt.marmaroty.data.FamilyRepository
import com.avtgelt.marmaroty.data.Stop
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.onboarding.RequestPermissionActivity
import com.google.android.gms.location.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.launch

class CreateJourneyActivity : AppCompatActivity() {

    private lateinit var inputLine: AutoCompleteTextView
    private lateinit var inputStart: AutoCompleteTextView
    private lateinit var inputEnd: MultiAutoCompleteTextView
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var viewModel: CreateJourneyViewModel
    private val familyRepository by lazy { FamilyRepository(this) }

    private val permissionLauncher: ActivityResultLauncher<Intent> = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            detectLocation()
        } else {
            Toast.makeText(this, getString(R.string.msg_location_permission_denied), Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_journey)
        applyTopSystemBarPadding()

        viewModel = ViewModelProvider(this)[CreateJourneyViewModel::class.java]
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        inputLine = findViewById(R.id.inputLine)
        inputStart = findViewById(R.id.inputStartStation)
        inputEnd = findViewById(R.id.inputEndStation)
        
        setupEndStationAutocomplete()

        setupObservers()
        setupListeners()
        setupLineAdapter()
        restoreSavedRoute()
        handlePrefillFromIntent()
        setupStationSharingToggle()

        detectLocation()
    }

    /**
     * "Aileme bulunduğum durakları bildir" - same explicit opt-in as the
     * Aile Takibi switch (FamilyActivity/FamilyRepository), surfaced here
     * too since this is where a journey actually starts. Gone by default;
     * only revealed once we've confirmed the user is in a family group, so
     * people without one never see a toggle for a feature they can't use.
     */
    private fun setupStationSharingToggle() {
        val card = findViewById<View>(R.id.cardShareStation)
        val switchShareStation = findViewById<MaterialSwitch>(R.id.switchShareStation)

        // Show the cached value instantly so the switch doesn't flash "off"
        // while the network call below resolves.
        switchShareStation.isChecked = familyRepository.isStationSharingEnabledLocal()

        lifecycleScope.launch {
            val result = familyRepository.getStatus()
            val familyStatus = (result as? FamilyRepository.FamilyResult.Success)?.data
            if (familyStatus == null || !familyStatus.inFamily) {
                card.visibility = View.GONE
                return@launch
            }
            card.visibility = View.VISIBLE
            switchShareStation.setOnCheckedChangeListener(null)
            switchShareStation.isChecked = familyStatus.shareStationEnabled
            switchShareStation.setOnCheckedChangeListener { _, isChecked -> toggleStationSharing(isChecked) }
        }
    }

    private fun toggleStationSharing(enabled: Boolean) {
        lifecycleScope.launch {
            val switchShareStation = findViewById<MaterialSwitch>(R.id.switchShareStation)
            when (val result = familyRepository.updateStationSharing(enabled)) {
                is FamilyRepository.FamilyResult.Success -> { /* cached locally by the repository */ }
                is FamilyRepository.FamilyResult.Error -> {
                    Toast.makeText(this@CreateJourneyActivity, getString(R.string.family_error_format, result.message), Toast.LENGTH_SHORT).show()
                    switchShareStation.setOnCheckedChangeListener(null)
                    switchShareStation.isChecked = !enabled
                    switchShareStation.setOnCheckedChangeListener { _, isChecked -> toggleStationSharing(isChecked) }
                }
            }
        }
    }

    private fun setupEndStationAutocomplete() {
        val addExtraText = getString(R.string.btn_add_extra)
        
        inputEnd.setTokenizer(NoCommaTokenizer())

        inputEnd.setOnItemClickListener { parent, _, position, _ ->
            val selected = parent.getItemAtPosition(position) as String
            if (selected == addExtraText) {
                val currentText = inputEnd.text.toString()
                // MultiAutoCompleteTextView has already appended the selected item.
                // We want to replace the special "Add" text with a comma separator.
                val cleanText = currentText.replace(addExtraText, "").trim().removeSuffix(",")
                
                val newText = if (cleanText.isEmpty()) "" else "$cleanText, "
                inputEnd.setText(newText)
                inputEnd.setSelection(inputEnd.text.length)
                
                // Post showDropDown to ensure it works after text change
                inputEnd.post { inputEnd.showDropDown() }
            }
        }
    }

    private fun handlePrefillFromIntent() {
        val prefillStart = intent.getStringExtra("PREFILL_START") ?: return
        val prefillTarget = intent.getStringExtra("PREFILL_TARGET") ?: return
        val prefillLineId = intent.getStringExtra("PREFILL_LINE_ID")

        if (prefillLineId != null) {
            viewModel.selectLineById(prefillLineId)
        }
        inputStart.setText(prefillStart)
        inputEnd.setText(prefillTarget)
    }

    private fun setupObservers() {
        viewModel.nearestStop.observe(this) { stop ->
            stop?.let {
                if (inputStart.text.isNullOrBlank()) {
                    inputStart.setText(it.name)
                    inputStart.dismissDropDown()
                    Toast.makeText(this, getString(R.string.msg_nearest_station_detected, it.name), Toast.LENGTH_SHORT).show()
                }
            }
        }

        viewModel.selectedLine.observe(this) { line ->
            line?.let {
                val city = AppData.cities.find { city -> city.transportSystems.any { sys -> sys.lines.any { l -> l.id == it.id } } }
                val cityName = city?.name ?: ""
                val fullLineName = "$cityName - ${it.name}"
                if (inputLine.text.toString() != fullLineName) {
                    inputLine.setText(fullLineName, false)
                }
                updateStopAdapters(it.stops)
            }
        }

        viewModel.validationMessage.observe(this) { resId ->
            val args = viewModel.validationMessageArgs.value
            if (args != null) {
                Toast.makeText(this, getString(resId, *args), Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, getString(resId), Toast.LENGTH_SHORT).show()
            }
        }

        viewModel.navigateToJourney.observe(this) { data ->
            startJourney(data)
        }
    }

    private fun setupListeners() {
        inputLine.setOnItemClickListener { parent, _, position, _ ->
            val selectedLineName = parent.getItemAtPosition(position) as String
            viewModel.selectLine(selectedLineName)
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnContinue).setOnClickListener {
             viewModel.validateAndStart(inputStart.text.toString(), inputEnd.text.toString())
        }
        findViewById<MaterialButton>(R.id.btnSave).setOnClickListener {
             viewModel.saveRoute(inputStart.text.toString(), inputEnd.text.toString())
        }
    }

    private fun setupLineAdapter() {
        val allLines = mutableListOf<String>()
        AppData.cities.forEach { city ->
            city.transportSystems.forEach { system ->
                system.lines.forEach { line ->
                    val displayName = "${city.name} - ${line.name}"
                    allLines.add(displayName)
                }
            }
        }
        val lineAdapter = ArrayAdapter(this, R.layout.item_dropdown, allLines)
        inputLine.setAdapter(lineAdapter)

         if (allLines.isNotEmpty() && viewModel.selectedLine.value == null) {
             viewModel.selectLine(allLines[0])
         }
    }

    private fun restoreSavedRoute() {
        val prefs = getSharedPreferences("journey_prefs", android.content.Context.MODE_PRIVATE)
        val savedLineId = prefs.getString("saved_line_id", null)
        val savedStart = prefs.getString("saved_start_station", null)
        val savedEnd = prefs.getString("saved_target_stations", null)

        if (savedLineId != null && savedStart != null && savedEnd != null) {
            viewModel.selectLineById(savedLineId)
            inputStart.setText(savedStart)
            inputEnd.setText(savedEnd)
        }
    }

    private fun updateStopAdapters(stops: List<Stop>) {
        val stopNames = stops.map { it.name }.toMutableList()
        val startAdapter = ArrayAdapter(this, R.layout.item_dropdown, stopNames)
        inputStart.setAdapter(startAdapter)

        // For end station, we add "Add another station"
        val endStopNames = stopNames.toMutableList()
        endStopNames.add(getString(R.string.btn_add_extra))
        val endAdapter = ArrayAdapter(this, R.layout.item_dropdown, endStopNames)
        inputEnd.setAdapter(endAdapter)
    }

    private fun detectLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Intent(this, RequestPermissionActivity::class.java))
            return
        }

        fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
            if (location != null) {
                viewModel.findNearestStop(location)
            } else {
                val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000)
                    .setMaxUpdates(1)
                    .build()
                
                fusedLocationClient.requestLocationUpdates(locationRequest, object : LocationCallback() {
                    override fun onLocationResult(result: LocationResult) {
                        result.lastLocation?.let { 
                            viewModel.findNearestStop(it)
                            fusedLocationClient.removeLocationUpdates(this)
                        }
                    }
                }, Looper.getMainLooper())
            }
        }
    }

    private fun startJourney(data: Map<String, String>) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Intent(this, RequestPermissionActivity::class.java))
            return
        }

        val start = data["start"]
        val end = data["end"]

        Toast.makeText(this, getString(R.string.msg_journey_starting, start, end), Toast.LENGTH_SHORT).show()

        val intent = Intent(this, JourneyTrackingActivity::class.java).apply {
            putExtra(JourneyService.EXTRA_START_STATION, start)
            putExtra(JourneyService.EXTRA_TARGET_STATION, end?.split(",")?.map { it.trim() }?.toTypedArray())
            putExtra("EXTRA_LINE_ID", data["lineId"])
            putExtra("EXTRA_CITY_ID", data["cityId"])
        }
        startActivity(intent)
        finish()
    }
}
