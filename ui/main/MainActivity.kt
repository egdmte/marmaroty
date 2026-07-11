package com.avtgelt.marmaroty.ui.main

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.SavedJourneyAdapter
import com.avtgelt.marmaroty.data.local.JourneyLog
import com.avtgelt.marmaroty.databinding.ActivityMainBinding
import com.avtgelt.marmaroty.remote.WeatherService
import com.avtgelt.marmaroty.service.JourneyService
import com.avtgelt.marmaroty.ui.journey.CreateJourneyActivity
import com.avtgelt.marmaroty.ui.journey.JourneyTrackingActivity
import com.avtgelt.marmaroty.ui.settings.SettingsActivity
import com.avtgelt.marmaroty.util.ShakeDetector
import kotlinx.coroutines.*
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class MainActivity : BaseActivity() {

    private lateinit var viewModel: MainViewModel
    private lateinit var adapter: SavedJourneyAdapter
    private lateinit var shakeDetector: ShakeDetector
    private lateinit var binding: ActivityMainBinding
    private var currentTargetStation: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Initial setup for default preferences
        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        if (!prefs.contains("pref_alarm_mode")) {
            prefs.edit().putBoolean("pref_alarm_mode", true).apply()
        }
        
        binding = androidx.databinding.DataBindingUtil.setContentView(this, R.layout.activity_main)
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        setupUI()
        setupObservers()

        handleIntent(intent)

        fetchWeather()
    }

    private fun setupUI() {
        // Apply Window Insets for transparent status bar
        binding.main?.let { mainView ->
            ViewCompat.setOnApplyWindowInsetsListener(mainView) { view, windowInsets ->
                val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
                view.updatePadding(top = insets.top, bottom = insets.bottom)
                val density = resources.displayMetrics.density
                val paddingV = (24 * density).toInt()
                view.setPadding(view.paddingLeft, insets.top + paddingV, view.paddingRight, insets.bottom + paddingV)
                WindowInsetsCompat.CONSUMED
            }
        }

        adapter = SavedJourneyAdapter { journey ->
            startSavedJourney(journey)
        }

        binding.recyclerSavedJourneys?.let {
            it.layoutManager = LinearLayoutManager(this)
            it.adapter = adapter
        }

        binding.btnSettings?.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        binding.btnAction?.setOnClickListener {
            viewModel.onActionButtonClick()
        }

        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("pref_shake_to_report", true)) {
            shakeDetector = ShakeDetector(this)
            shakeDetector.start {
                // Implement feedback logic here (e.g. show dialog)
            }
        }
    }

    private fun setupObservers() {
        viewModel.greetingText.observe(this) { greeting ->
            binding.tvGreeting?.text = greeting
        }

        viewModel.savedJourneys.observe(this) { journeys ->
            adapter.submitList(journeys)
        }

        viewModel.journeyActive.observe(this) { active ->
            if (active) {
                // UI updates for active journey
            } else {
                stopTrackingService()
                Toast.makeText(this, getString(R.string.msg_journey_stopped), Toast.LENGTH_SHORT).show()
            }
        }

        viewModel.analyticsConsentNeeded.observe(this) { needed ->
            if (needed) showAnalyticsConsentDialog()
        }

        viewModel.navigateToCreateJourney.observe(this) { navigate ->
            if (navigate) {
                startActivity(Intent(this, CreateJourneyActivity::class.java))
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        intent?.let {
            if (it.getBooleanExtra("JOURNEY_ACTIVE", false)) {
                viewModel.setJourneyActive(true)
                // You might need to pass target station to VM if needed
                startTrackingService()
            }
            viewModel.handleDeepLink(it)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun showAnalyticsConsentDialog() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.analytics_consent_title))
            .setMessage(getString(R.string.analytics_consent_desc))
            .setPositiveButton(getString(R.string.btn_allow_analytics)) { _, _ ->
                viewModel.setAnalyticsConsent(true)
            }
            .setNegativeButton(getString(R.string.btn_deny_analytics)) { _, _ ->
                viewModel.setAnalyticsConsent(false)
            }
            .setCancelable(false)
            .show()
    }

    override fun onResume() {
        super.onResume()
        viewModel.loadJourneys()

        if (::shakeDetector.isInitialized) {
            shakeDetector.start {
                // Implement feedback logic here
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (::shakeDetector.isInitialized) {
            shakeDetector.stop()
        }
    }

    private fun fetchWeather() {
        val retrofit = Retrofit.Builder()
            .baseUrl("https://wttr.in/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()

        val weatherService = retrofit.create(WeatherService::class.java)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val weather = weatherService.getWeather("Istanbul", "j1")
                val temp = weather.current_condition.firstOrNull()?.temp_C
                if (temp != null) {
                    withContext(Dispatchers.Main) {
                        try {
                            // Using reflection to find view if binding fails or direct ID
                            val tvWeather = findViewById<TextView>(R.id.tvWeather)
                            tvWeather?.text = getString(R.string.weather_template, temp)
                        } catch (e: Exception) {
                             // Fallback or ignore
                        }
                    }
                }
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    private fun startSavedJourney(journey: JourneyLog) {
        val intent = Intent(this, JourneyTrackingActivity::class.java).apply {
            putExtra(JourneyService.EXTRA_START_STATION, journey.startStation)
            putExtra(JourneyService.EXTRA_TARGET_STATION, journey.startStation.split(",").toTypedArray())
            putExtra("EXTRA_LINE_ID", journey.lineId)
            putExtra("EXTRA_CITY_ID", journey.cityId)
        }
        startActivity(intent)
    }

    private fun startTrackingService() {
        if (currentTargetStation != null) {
            val serviceIntent = Intent(this, JourneyService::class.java)
            serviceIntent.putExtra(JourneyService.EXTRA_TARGET_STATION, currentTargetStation)

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }
    }

    private fun stopTrackingService() {
        val serviceIntent = Intent(this, JourneyService::class.java)
        stopService(serviceIntent)
    }
}