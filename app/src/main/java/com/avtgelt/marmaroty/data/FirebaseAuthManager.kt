package com.avtgelt.marmaroty.data

import android.content.Context
import android.content.Intent
import com.avtgelt.marmaroty.R
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

class FirebaseAuthManager(private val context: Context) {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val googleSignInClient: GoogleSignInClient

    init {
        // default_web_client_id, google-services.json'dan build sırasında üretilir
        val webClientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            ""
        }
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
        googleSignInClient = GoogleSignIn.getClient(context, gso)
    }

    fun getCurrentUser(): FirebaseUser? = auth.currentUser

    fun getSignInIntent(): Intent = googleSignInClient.signInIntent

    suspend fun firebaseAuthWithGoogle(idToken: String): FirebaseUser? {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        return try {
            val authResult = auth.signInWithCredential(credential).await()
            authResult.user
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * REMOVED: signInWithAvarId() used to derive a Firebase password as
     * SHA256("avar_firebase_" + avarUserId). That was a real vulnerability,
     * not just bad practice: avarUserId is not a secret anywhere else in
     * this system (it's returned in ordinary API responses and embedded in
     * plain, decodable JWT payloads), so anyone who knew a user's email and
     * Avar user ID could compute the identical password and sign directly
     * into that person's Firebase account, bypassing Avar ID login entirely.
     *
     * Avar ID login now happens via WebLoginActivity (a WebView loading the
     * real web login page) instead. If something still needs a stable
     * per-user identifier for Firestore/games/leaderboards, use the real
     * Avar user_id directly rather than bridging through a fabricated
     * Firebase identity — don't reintroduce this pattern.
     */

    fun signOut() {
        auth.signOut()
        googleSignInClient.signOut()
    }

    suspend fun signInWithEmail(email: String, pass: String): FirebaseUser? {
        return try {
            val result = auth.signInWithEmailAndPassword(email, pass).await()
            result.user
        } catch (e: Exception) {
            null
        }
    }
}
