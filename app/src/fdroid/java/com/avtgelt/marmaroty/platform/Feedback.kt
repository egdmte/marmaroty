package com.avtgelt.marmaroty.platform

import android.content.Context

/**
 * The shake-to-report feedback. F-Droid build: not available yet (it goes to Firestore; it moves to
 * our own API later, user 2026-11-03), so the shake never opens it.
 */
@Suppress("UNUSED_PARAMETER")
object Feedback {
    const val AVAILABLE = false

    fun send(context: Context, fields: Map<String, Any>, done: (Boolean) -> Unit) = done(false)
}
