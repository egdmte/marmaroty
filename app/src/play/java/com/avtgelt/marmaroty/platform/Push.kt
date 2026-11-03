package com.avtgelt.marmaroty.platform

import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

/** Push messages (emergency and family alerts). Play build: Firebase Cloud Messaging. */
object Push {
    const val AVAILABLE = true

    /** This phone's push token, or null when there is none yet. */
    suspend fun token(): String? = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
}
