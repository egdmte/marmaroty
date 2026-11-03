package com.avtgelt.marmaroty.platform

import android.content.Context
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.perf.FirebasePerformance

/** Diagnostics and usage data, sent only with the user's consent (DataSharing). Play build: Firebase. */
object Telemetry {
    const val AVAILABLE = true

    /** Diagnostics = Crashlytics + Performance; analytics = Firebase Analytics. */
    fun apply(context: Context, diagnostics: Boolean, analytics: Boolean) {
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(diagnostics)
        FirebasePerformance.getInstance().isPerformanceCollectionEnabled = diagnostics
        FirebaseAnalytics.getInstance(context).setAnalyticsCollectionEnabled(analytics)
    }

    /** This device's analytics ID reset and crash reports not sent yet deleted. */
    fun forgetDevice(context: Context) {
        FirebaseAnalytics.getInstance(context).resetAnalyticsData()
        FirebaseCrashlytics.getInstance().deleteUnsentReports()
    }
}
