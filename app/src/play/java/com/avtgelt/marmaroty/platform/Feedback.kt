package com.avtgelt.marmaroty.platform

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase

/** The shake-to-report feedback. Play build: Firestore ("feedback" collection). */
object Feedback {
    const val AVAILABLE = true

    /** [done] gets true when stored; false when Firebase isn't set up or the write failed. */
    fun send(context: Context, fields: Map<String, Any>, done: (Boolean) -> Unit) {
        if (FirebaseApp.getApps(context).isEmpty()) return done(false)
        Firebase.firestore.collection("feedback").add(fields)
            .addOnSuccessListener { done(true) }
            .addOnFailureListener { done(false) }
    }
}
