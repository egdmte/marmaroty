package com.avtgelt.marmaroty.platform

/**
 * Push messages (emergency and family alerts). F-Droid build: none (no Firebase Cloud Messaging), so
 * this phone can send alerts but not receive them.
 */
object Push {
    const val AVAILABLE = false

    suspend fun token(): String? = null
}
