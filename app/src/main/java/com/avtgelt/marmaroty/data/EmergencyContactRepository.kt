package com.avtgelt.marmaroty.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Wraps the /api/integrations/marmarotay/emergency-contacts* endpoints.
 * Same shape as FamilyRepository on purpose — same auth model (a normal
 * Avar ID login already carries marmarotay:read/write), same invite-link
 * mechanism (create link, share it however, recipient accepts while
 * logged in) instead of looking someone up by exact handle.
 *
 * This is what replaces raw SMS: an emergency contact here is always a
 * real Avar ID account reachable by push, not a phone number.
 *
 * The fall-detection -> alert pipeline this feeds is branded IMDAT
 * internally (and in the push title itself) - see
 * buildEmergencyAlertContent() on the backend.
 */
class EmergencyContactRepository(private val context: Context) {

    private val avarIdRepo = AvarIdRepository(context)
    private val BASE_URL = "https://api.avartech.net/api/integrations/marmarotay/emergency-contacts"

    data class EmergencyContact(
        val userId: String,
        val handle: String?,
        val displayName: String?,
        val avatarUrl: String?,
        val linkedAt: String?
    )

    data class InvitePreview(
        val valid: Boolean,
        val ownerHandle: String? = null,
        val ownerDisplayName: String? = null,
        val ownerAvatarUrl: String? = null,
        val error: String? = null
    )

    data class TriggerResult(
        val contactsNotified: Int,
        val contactsTotal: Int
    )

    sealed class EmergencyResult<out T> {
        data class Success<T>(val data: T) : EmergencyResult<T>()
        data class Error(val message: String) : EmergencyResult<Nothing>()
    }

    /** GET /emergency-contacts - people I've linked (who gets alerted about me). */
    suspend fun getContacts(): EmergencyResult<Pair<List<EmergencyContact>, Int>> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection(BASE_URL, "GET", accessToken)
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext EmergencyResult.Error(errorMessage(text, code))

            val json = JSONObject(text)
            val contactsJson = json.optJSONArray("contacts")
            val contacts = mutableListOf<EmergencyContact>()
            if (contactsJson != null) {
                for (i in 0 until contactsJson.length()) {
                    val c = contactsJson.getJSONObject(i)
                    contacts.add(
                        EmergencyContact(
                            userId = c.optString("user_id"),
                            handle = c.optString("handle").takeIf { it.isNotBlank() },
                            displayName = c.optString("display_name").takeIf { it.isNotBlank() },
                            avatarUrl = c.optString("avatar_url").takeIf { it.isNotBlank() },
                            linkedAt = c.optString("linked_at").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
            EmergencyResult.Success(contacts to json.optInt("max_contacts", 5))
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "getContacts error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** POST /emergency-contacts/invite - creates a shareable link (native share sheet handles the rest). */
    suspend fun createInvite(): EmergencyResult<String> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/invite", "POST", accessToken, hasBody = true)
            writeBody(conn, "{}")
            val (code, text) = readResponse(conn)
            if (code != 201) return@withContext EmergencyResult.Error(errorMessage(text, code))
            EmergencyResult.Success(JSONObject(text).optString("invite_url"))
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "createInvite error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** GET /emergency-contacts/invite/:token - no auth needed; the token itself is the credential. */
    suspend fun previewInvite(token: String): EmergencyResult<InvitePreview> = withContext(Dispatchers.IO) {
        try {
            val conn = openConnection("$BASE_URL/invite/$token", "GET", accessToken = null)
            val (_, text) = readResponse(conn)
            val json = JSONObject(text)
            EmergencyResult.Success(
                InvitePreview(
                    valid = json.optBoolean("valid", false),
                    ownerHandle = json.optString("owner_handle").takeIf { it.isNotBlank() },
                    ownerDisplayName = json.optString("owner_display_name").takeIf { it.isNotBlank() },
                    ownerAvatarUrl = json.optString("owner_avatar_url").takeIf { it.isNotBlank() },
                    error = json.optString("error").takeIf { it.isNotBlank() }
                )
            )
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "previewInvite error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** POST /emergency-contacts/accept - the invited person must be logged in with their own Avar ID first. */
    suspend fun acceptInvite(token: String): EmergencyResult<String> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/accept", "POST", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply { put("token", token) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext EmergencyResult.Error(errorMessage(text, code))
            EmergencyResult.Success(JSONObject(text).optString("owner_id"))
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "acceptInvite error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** DELETE /emergency-contacts/:contactUserId - owner removes a linked contact. */
    suspend fun removeContact(contactUserId: String): EmergencyResult<Unit> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/$contactUserId", "DELETE", accessToken)
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext EmergencyResult.Error(errorMessage(text, code))
            EmergencyResult.Success(Unit)
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "removeContact error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** POST /emergency-contacts/push-token - registers/refreshes the token this device receives alerts on. */
    suspend fun registerPushToken(pushToken: String): EmergencyResult<Unit> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/push-token", "POST", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply { put("push_token", pushToken) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext EmergencyResult.Error(errorMessage(text, code))
            EmergencyResult.Success(Unit)
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "registerPushToken error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * POST /emergency-contacts/trigger - fires the actual alert to every linked
     * contact. Called by FallAlertActivity (fall_detected) or a manual SOS
     * button (manual). Replaces the old raw-SMS send.
     */
    suspend fun triggerAlert(triggerSource: String = "fall_detected"): EmergencyResult<TriggerResult> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/trigger", "POST", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply { put("trigger_source", triggerSource) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext EmergencyResult.Error(errorMessage(text, code))
            val json = JSONObject(text)
            EmergencyResult.Success(
                TriggerResult(
                    contactsNotified = json.optInt("contacts_notified", 0),
                    contactsTotal = json.optInt("contacts_total", 0)
                )
            )
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "triggerAlert error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** GET /emergency-contacts/notification-settings - current detail-level preference. */
    suspend fun getNotificationSettings(): EmergencyResult<String> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/notification-settings", "GET", accessToken)
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext EmergencyResult.Error(errorMessage(text, code))
            EmergencyResult.Success(JSONObject(text).optString("detail_level", "standart"))
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "getNotificationSettings error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** PATCH /emergency-contacts/notification-settings - detailLevel is one of "minimal"/"standart"/"full". */
    suspend fun updateNotificationSettings(detailLevel: String): EmergencyResult<Unit> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/notification-settings", "PATCH", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply { put("detail_level", detailLevel) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext EmergencyResult.Error(errorMessage(text, code))
            EmergencyResult.Success(Unit)
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "updateNotificationSettings error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * POST /emergency-contacts/test-notification - sends the exact push a real
     * contact would get, to this device, so the owner can see it before
     * committing to a detail level. Requires a push token to already be
     * registered (registerPushToken()).
     */
    suspend fun sendTestNotification(detailLevel: String): EmergencyResult<String> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext EmergencyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/test-notification", "POST", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply { put("detail_level", detailLevel) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext EmergencyResult.Error(errorMessage(text, code))
            EmergencyResult.Success(JSONObject(text).optString("detail_level", detailLevel))
        } catch (e: Exception) {
            Log.e("EmergencyContactRepository", "sendTestNotification error", e)
            EmergencyResult.Error(e.message ?: "Unknown error")
        }
    }

    private fun openConnection(urlStr: String, method: String, accessToken: String?, hasBody: Boolean = false): HttpURLConnection {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        if (hasBody) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
        }
        if (accessToken != null) {
            conn.setRequestProperty("Authorization", "Bearer $accessToken")
        }
        return conn
    }

    private fun writeBody(conn: HttpURLConnection, body: String) {
        OutputStreamWriter(conn.outputStream).use { it.write(body) }
    }

    /** Returns (responseCode, bodyText) - reading from errorStream instead of inputStream on non-2xx. */
    private fun readResponse(conn: HttpURLConnection): Pair<Int, String> {
        val code = conn.responseCode
        val text = if (code in 200..299) {
            conn.inputStream.bufferedReader().use { it.readText() }
        } else {
            conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
        }
        return code to text
    }

    /**
     * Also surfaces an optional "detail" field some endpoints (like
     * test-notification) include for the *underlying* cause - e.g. a Firebase
     * Admin misconfiguration server-side - which otherwise gets silently
     * dropped, showing up as a generic message with nothing in logcat since
     * a clean non-2xx HTTP response never hits a catch block.
     */
    private fun errorMessage(body: String, code: Int): String {
        val json = runCatching { JSONObject(body) }.getOrNull()
        val fromServer = json?.optString("error")?.takeIf { it.isNotBlank() }
        val detail = json?.optString("detail")?.takeIf { it.isNotBlank() }
        val message = fromServer ?: "HTTP $code"
        val full = if (detail != null) "$message ($detail)" else message
        Log.e("EmergencyContactRepository", "server error [$code]: $full")
        return full
    }
}
