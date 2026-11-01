package com.avtgelt.marmaroty.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.avtgelt.marmaroty.util.SessionCipher
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Avar ID session storage.
 *
 * Login itself no longer happens here at all — it happens inside
 * WebLoginActivity, which loads the real Marmarotay web login page
 * (the same one avartech.net/marmarotay/panel/giris.html uses) in a
 * WebView. That page authenticates directly against /api/auth/login,
 * then hands the resulting token/user data back to the app via a
 * marmarotay://auth-success redirect that WebLoginActivity intercepts.
 *
 * This class stores whatever WebLoginActivity gives it, keeps the session
 * alive (refresh before the token runs out) and signs out on the server.
 */
class AvarIdRepository(private val context: Context? = null) {

    companion object {
        private const val PREF_NAME = "avar_id_prefs"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_USER_JSON = "user_json"
        private const val API_URL = "https://api.avartech.net/api"

        // The server's access token and refresh token both default to 30 days and are issued
        // together, so waiting for a 401 is too late: the refresh token would be dead as well.
        // Refresh while at least this much time is left.
        private const val REFRESH_MARGIN_MS = 7L * 24 * 60 * 60 * 1000

        /** One refresh at a time: the server rotates the refresh token, so a second one would fail. */
        private val refreshLock = Any()
    }

    data class AvarIdUser(
        val userId: String,
        val username: String,
        val email: String,
        val displayName: String,
        val avatarUrl: String?,
        val accessToken: String
    )

    /**
     * Called by WebLoginActivity once it's extracted token/refresh_token/user
     * from the marmarotay://auth-success redirect.
     */
    fun saveSession(accessToken: String, refreshToken: String?, userJson: JSONObject) {
        try {
            prefs()?.edit()
                ?.putSealed(KEY_ACCESS_TOKEN, accessToken)
                ?.putSealed(KEY_REFRESH_TOKEN, refreshToken)
                ?.putSealed(KEY_USER_JSON, userJson.toString())
                ?.apply()
        } catch (e: Exception) {
            // No working keystore: keep no session rather than a readable one
            Log.w("AvarIdRepository", "Session not saved: ${e.javaClass.simpleName}")
        }
    }

    private fun prefs(): SharedPreferences? = context?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private fun SharedPreferences.Editor.putSealed(key: String, value: String?): SharedPreferences.Editor =
        putString(key, value?.let { SessionCipher.seal(it) })

    /**
     * A session value, decrypted (SessionCipher). A plain value saved by an older version is
     * encrypted in place the first time it's read, so updating doesn't sign anyone out. One that
     * can't be decrypted ends the session instead of being trusted.
     */
    private fun read(key: String): String? {
        val prefs = prefs() ?: return null
        val stored = prefs.getString(key, null) ?: return null
        if (!SessionCipher.isSealed(stored)) {
            return try {
                prefs.edit().putString(key, SessionCipher.seal(stored)).apply()
                stored
            } catch (e: Exception) {
                clearAccessToken()
                null
            }
        }
        return SessionCipher.open(stored) ?: run { clearAccessToken(); null }
    }

    /**
     * The access token, refreshed first when it is close to expiry. The refresh is a network
     * call, so it only happens off the main thread; on the main thread this returns the stored
     * token as is.
     */
    fun getAccessToken(): String? {
        val stored = storedAccessToken() ?: return null
        if (Looper.myLooper() == Looper.getMainLooper()) return stored
        if (!expiresSoon(stored)) return stored
        return synchronized(refreshLock) {
            val current = storedAccessToken() ?: return null
            if (expiresSoon(current)) refreshSession(current) else current
        }
    }

    private fun storedAccessToken(): String? = read(KEY_ACCESS_TOKEN)

    /** Milliseconds since epoch when the JWT expires, from its "exp" claim (null if unreadable). */
    private fun expiryMillis(token: String): Long? = try {
        val payload = token.split(".")[1]
        val json = JSONObject(String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)))
        json.optLong("exp", 0L).takeIf { it > 0 }?.times(1000)
    } catch (e: Exception) {
        null
    }

    private fun expiresSoon(token: String): Boolean {
        val expiry = expiryMillis(token) ?: return false
        return expiry - System.currentTimeMillis() < REFRESH_MARGIN_MS
    }

    /**
     * POST /auth/refresh. On success stores the new token pair and returns the new access
     * token. If the server rejects the refresh token and the access token has already expired,
     * the session is over: it is cleared so the app shows the logged-out state. On a network
     * error the old token is returned and the refresh is tried again next time.
     */
    private fun refreshSession(current: String): String? {
        val refreshToken = getRefreshToken() ?: return current
        return try {
            val conn = (URL("$API_URL/auth/refresh").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 15_000
            }
            OutputStreamWriter(conn.outputStream).use {
                it.write(JSONObject().put("refresh_token", refreshToken).toString())
            }
            val code = conn.responseCode
            if (code == 200) {
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val newToken = json.optString("token").takeIf { it.isNotBlank() } ?: return current
                prefs()?.edit()
                    ?.putSealed(KEY_ACCESS_TOKEN, newToken)
                    ?.putSealed(KEY_REFRESH_TOKEN, json.optString("refresh_token").takeIf { it.isNotBlank() } ?: refreshToken)
                    ?.apply()
                newToken
            } else {
                val expired = (expiryMillis(current) ?: Long.MAX_VALUE) <= System.currentTimeMillis()
                if (code == 401 && expired) {
                    clearAccessToken()
                    null
                } else {
                    current
                }
            }
        } catch (e: Exception) {
            Log.w("AvarIdRepository", "Token refresh failed: ${e.message}")
            current
        }
    }

    fun getRefreshToken(): String? = read(KEY_REFRESH_TOKEN)

    /**
     * Reconstructs the last-saved user from SharedPreferences, if any.
     * Returns null if nobody's ever logged in on this device yet.
     */
    fun getSavedUser(): AvarIdUser? {
        val accessToken = read(KEY_ACCESS_TOKEN) ?: return null
        val userJsonStr = read(KEY_USER_JSON) ?: return null

        return try {
            val json = JSONObject(userJsonStr)
            AvarIdUser(
                userId = json.optString("user_id"),
                username = json.optString("handle"),
                email = json.optString("email"),
                displayName = json.optString("display_name").ifBlank { json.optString("handle") },
                avatarUrl = json.optString("avatar_url").takeIf { it.isNotBlank() },
                accessToken = accessToken
            )
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Signs out: clears the session here at once, then revokes it on the server and sends this
     * phone's push token, so emergency alerts for this account stop arriving on this device.
     */
    fun signOut() {
        val refreshToken = getRefreshToken()
        clearAccessToken()
        if (refreshToken == null) return
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val pushToken = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
                val conn = (URL("$API_URL/auth/logout").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 15_000
                    readTimeout = 15_000
                }
                val body = JSONObject().put("refresh_token", refreshToken)
                if (pushToken != null) body.put("push_token", pushToken)
                OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
                conn.responseCode
            } catch (e: Exception) {
                Log.w("AvarIdRepository", "Server sign-out failed: ${e.message}")
            }
        }
    }

    fun clearAccessToken() {
        prefs()
            ?.edit()
            ?.remove(KEY_ACCESS_TOKEN)
            ?.remove(KEY_REFRESH_TOKEN)
            ?.remove(KEY_USER_JSON)
            ?.apply()
    }
}
