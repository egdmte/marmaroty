package com.avtgelt.marmaroty.ui.main

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.JourneyRepository
import com.avtgelt.marmaroty.data.SavedJourney
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.perf.FirebasePerformance
import kotlinx.coroutines.launch
import java.util.Calendar

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val journeyRepository = JourneyRepository(application)
    private val prefs: SharedPreferences = application.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    private val _greetingText = MutableLiveData<String>()
    val greetingText: LiveData<String> = _greetingText

    private val _savedJourneys = MutableLiveData<List<SavedJourney>>()
    val savedJourneys: LiveData<List<SavedJourney>> = _savedJourneys

    private val _journeyActive = MutableLiveData<Boolean>()
    val journeyActive: LiveData<Boolean> = _journeyActive

    private val _analyticsConsentNeeded = MutableLiveData<Boolean>()
    val analyticsConsentNeeded: LiveData<Boolean> = _analyticsConsentNeeded

    private val _navigateToCreateJourney = MutableLiveData<Boolean>()
    val navigateToCreateJourney: LiveData<Boolean> = _navigateToCreateJourney

    init {
        checkAnalyticsConsent()
        updateGreeting()
        loadJourneys()
    }

    fun checkAnalyticsConsent() {
        if (!prefs.contains("analytics_consent")) {
            _analyticsConsentNeeded.value = true
        } else {
            val allowed = prefs.getBoolean("analytics_consent", false)
            _analyticsConsentNeeded.value = false
            configureFirebase(allowed)
        }
    }

    fun setAnalyticsConsent(allowed: Boolean) {
        prefs.edit().putBoolean("analytics_consent", allowed).apply()
        _analyticsConsentNeeded.value = false
        configureFirebase(allowed)
    }

    private fun configureFirebase(allowed: Boolean) {
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(allowed)
        FirebasePerformance.getInstance().isPerformanceCollectionEnabled = allowed
    }

    private fun updateGreeting() {
        // Avar ID is the app's real login (WebLoginActivity). The Firebase user is
        // only a fallback for old sessions; reading it alone made a logged-in user
        // see "Misafir".
        val avarUser = AvarIdRepository(getApplication()).getSavedUser()
        val firebaseUser = FirebaseAuth.getInstance().currentUser
        val rawName = avarUser?.displayName?.takeIf { it.isNotBlank() }
            ?: firebaseUser?.displayName
            ?: firebaseUser?.email?.substringBefore("@")

        val c = Calendar.getInstance()
        val hour = c.get(Calendar.HOUR_OF_DAY)

        val lang = prefs.getString("language_preference", "tr") ?: "tr"
        val isTr = lang == "tr"

        val timeGreeting = when (hour) {
            in 0..5 -> if (isTr) "İyi geceler" else "Good night"
            in 6..11 -> if (isTr) "Günaydın" else "Good morning"
            in 12..16 -> if (isTr) "İyi günler" else "Good day"
            in 17..21 -> if (isTr) "İyi akşamlar" else "Good evening"
            else -> if (isTr) "İyi akşamlar" else "Good evening"
        }

        val guestText = if (isTr) "Misafir" else "Guest"
        val displayName = if (!rawName.isNullOrBlank()) rawName.trim() else guestText

        _greetingText.value = "$timeGreeting, $displayName."
    }

    fun loadJourneys() {
        viewModelScope.launch {
            val journeys = journeyRepository.getJourneys()
            _savedJourneys.value = journeys
        }
    }

    fun onActionButtonClick() {
        if (_journeyActive.value == true) {
            stopJourney()
        } else {
            startJourneyCreation()
        }
    }

    private fun startJourneyCreation() {
        _navigateToCreateJourney.value = true
    }

    /**
     * Must be called once the Create Journey navigation has been handled by
     * the observer. Without this, _navigateToCreateJourney stays stuck at
     * true, so a fresh observer (e.g. after the fragment view is recreated
     * on rotation or coming back from background) would immediately receive
     * the stale true value and silently re-trigger navigation.
     */
    fun onCreateJourneyNavigated() {
        _navigateToCreateJourney.value = false
    }

    private fun stopJourney() {
        _journeyActive.value = false
    }

    fun setJourneyActive(active: Boolean) {
        _journeyActive.value = active
    }

    fun handleDeepLink(intent: Intent?) {
        intent?.let {
            if (Intent.ACTION_VIEW == it.action && it.data != null) {
                val data = it.data
                if (data?.scheme == "marmaroty" &&
                    (data.host == "create_journey" || data.host == "open_feature")) {
                     val feature = data.getQueryParameter("feature")
                     if (data.host == "create_journey" || feature == "journey_creation" || feature == null) {
                        _navigateToCreateJourney.value = true
                     }
                }
            }
        }
    }
}
