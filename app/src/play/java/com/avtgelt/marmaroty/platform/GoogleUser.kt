package com.avtgelt.marmaroty.platform

import com.google.firebase.auth.FirebaseAuth

/**
 * The old Firebase (Google) sign-in, still read as a fallback for sessions from before Avar ID.
 * Play build: Firebase Auth.
 */
object GoogleUser {
    private val user get() = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val uid: String? get() = user?.uid
    val displayName: String? get() = user?.displayName
    val email: String? get() = user?.email
}
