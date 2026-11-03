package com.avtgelt.marmaroty.platform

import android.content.Context

/** Diagnostics and usage data. F-Droid build: none is collected or sent. */
@Suppress("UNUSED_PARAMETER")
object Telemetry {
    const val AVAILABLE = false

    fun apply(context: Context, diagnostics: Boolean, analytics: Boolean) {}

    fun forgetDevice(context: Context) {}
}
