package com.avtgelt.marmaroty.data

import android.content.Context
import org.json.JSONObject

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
 * This class's only job is storing whatever WebLoginActivity gives it.
 */
class AvarIdRepository(private val context: Context? = null) {

    companion object {
        private const val PREF_NAME = "avar_id_prefs"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_USER_JSON = "user_json"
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
        context?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_ACCESS_TOKEN, accessToken)
            ?.putString(KEY_REFRESH_TOKEN, refreshToken)
            ?.putString(KEY_USER_JSON, userJson.toString())
            ?.apply()
    }

    fun getAccessToken(): String? {
        return context?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_ACCESS_TOKEN, null)
    }

    fun getRefreshToken(): String? {
        return context?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            ?.getString(KEY_REFRESH_TOKEN, null)
    }

    /**
     * Reconstructs the last-saved user from SharedPreferences, if any.
     * Returns null if nobody's ever logged in on this device yet.
     */
    fun getSavedUser(): AvarIdUser? {
        val prefs = context?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) ?: return null
        val accessToken = prefs.getString(KEY_ACCESS_TOKEN, null) ?: return null
        val userJsonStr = prefs.getString(KEY_USER_JSON, null) ?: return null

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

    fun clearAccessToken() {
        context?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.remove(KEY_ACCESS_TOKEN)
            ?.remove(KEY_REFRESH_TOKEN)
            ?.remove(KEY_USER_JSON)
            ?.apply()
    }
}
