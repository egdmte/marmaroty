package com.avtgelt.marmaroty.data

// Mirrors a real session from GET /api/users/me/sessions — replaces the old
// self-reported Firestore device record entirely. "id" is the real session
// id needed to actually revoke it via DELETE /api/users/me/sessions/{id}.
data class DeviceInfo(
    val id: String = "",
    val label: String = "",
    val ipAddress: String? = null,
    val lastSeen: Long = System.currentTimeMillis(),
    val isCurrentDevice: Boolean = false
)
