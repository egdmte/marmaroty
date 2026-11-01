package com.avtgelt.marmaroty.data

import android.content.Context
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.perf.FirebasePerformance

/**
 * The user's data-sharing choices (Settings "Verileriniz"; the first-run consent screen was
 * removed in v4.0, so both stay off until the user turns them on there).
 * - Diagnostics = Crashlytics + Performance: the existing "analytics_consent" key.
 * - Analytics = Firebase Analytics: "analytics_usage_consent". The old single switch never covered
 *   Analytics, which collected from the first launch; the manifest now keeps it off until [apply]
 *   turns it on. Until the user answers it follows the diagnostics answer they already gave.
 * Crashlytics and Performance are off in the manifest too, so nothing is sent before [apply].
 */
object DataSharing {

    private const val PREFS = "app_prefs"
    private const val KEY_DIAGNOSTICS = "analytics_consent"
    private const val KEY_ANALYTICS = "analytics_usage_consent"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun diagnostics(context: Context): Boolean = prefs(context).getBoolean(KEY_DIAGNOSTICS, false)

    fun analytics(context: Context): Boolean = prefs(context).getBoolean(KEY_ANALYTICS, diagnostics(context))

    fun setDiagnostics(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_DIAGNOSTICS, on).apply()
        apply(context)
    }

    fun setAnalytics(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ANALYTICS, on).apply()
        apply(context)
    }

    /** The first-run consent screen answers both at once. */
    fun setBoth(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_DIAGNOSTICS, on).putBoolean(KEY_ANALYTICS, on).apply()
        apply(context)
    }

    /** Applies the saved choices to Firebase (each launch and on every change). */
    fun apply(context: Context) {
        val diagnostics = diagnostics(context)
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(diagnostics)
        FirebasePerformance.getInstance().isPerformanceCollectionEnabled = diagnostics
        FirebaseAnalytics.getInstance(context).setAnalyticsCollectionEnabled(analytics(context))
    }

    /**
     * "Veri paylaşımından bu cihazı muaf tut": both off, this device's analytics ID reset and any
     * crash reports not sent yet deleted.
     */
    fun exemptDevice(context: Context) {
        setBoth(context, false)
        FirebaseAnalytics.getInstance(context).resetAnalyticsData()
        FirebaseCrashlytics.getInstance().deleteUnsentReports()
    }
}
