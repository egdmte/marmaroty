package com.avtgelt.marmaroty.data

import android.content.Context
import android.util.Log
import com.avtgelt.marmaroty.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Wraps the /api/integrations/marmarotay/family* endpoints in the real
 * backend (avartech-monorepo). This is a thin client for something that
 * already exists and already works — marmarotay/panel/aile.html on the
 * website calls these exact same routes. Nothing here is new backend
 * behavior, just a Kotlin door into it.
 *
 * Auth follows the same pattern as BillingRepository: a regular Avar ID
 * login already carries the marmarotay:read/marmarotay:write scopes these
 * endpoints require (see createSession()'s default scopes on the backend),
 * so the normal AvarIdRepository access token is all that's needed — no
 * separate OAuth step.
 */
class FamilyRepository(private val context: Context) {

    private val avarIdRepo = AvarIdRepository(context)
    private val BASE_URL = "https://api.avartech.net/api/integrations/marmarotay/family"
    private val prefs = context.getSharedPreferences("family_prefs", Context.MODE_PRIVATE)

    data class FamilyMember(
        val userId: String,
        val handle: String?,
        val displayName: String?,
        val avatarUrl: String?,
        val role: String,
        val joinedAt: String?,
        // Only ever non-null if this member has explicitly turned on station
        // sharing server-side - being in the family alone never exposes it.
        val currentStation: String? = null,
        val stationUpdatedAt: String? = null
    )

    data class FamilyStatus(
        val inFamily: Boolean,
        val familyId: String? = null,
        val isOwner: Boolean = false,
        val ownerHandle: String? = null,
        val trackingActive: Boolean = false,
        val shareStationEnabled: Boolean = false,
        val memberCount: Int = 0,
        val maxMembers: Int = 5,
        val members: List<FamilyMember> = emptyList()
    )

    data class InvitePreview(
        val valid: Boolean,
        val inviterHandle: String? = null,
        val memberCount: Int = 0,
        val maxMembers: Int = 5,
        val error: String? = null
    )

    sealed class FamilyResult<out T> {
        data class Success<T>(val data: T) : FamilyResult<T>()
        data class Error(val message: String) : FamilyResult<Nothing>()
    }

    /**
     * Family responses carry other people's names, avatars and live stations.
     * Release logcat is readable by anyone with adb, so raw bodies are only
     * logged in debug builds.
     */
    private fun bodyForLog(body: String?): String =
        if (BuildConfig.DEBUG) body.toString() else "<${body?.length ?: 0} chars, hidden in release>"

    /** GET /family - current user's family status, or { in_family: false }. */
    suspend fun getStatus(): FamilyResult<FamilyStatus> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
        if (accessToken == null) {
            // This return happened silently before - no network call, no
            // log line - which looked identical to "the roster came back
            // empty" from the UI's perspective. If you're seeing this now,
            // the device genuinely has no saved Avar ID session (fresh
            // install/cleared app data/never logged in here), not a parsing
            // bug - log back in via Account settings and retry.
            Log.w("FamilyRepository", "getStatus: no saved access token - not logged in on this device")
            return@withContext FamilyResult.Error("User not logged in")
        }

        // Kept outside the try so the catch block below can still log
        // whatever the server actually sent back, even if the failure
        // happens while parsing it.
        var rawResponseForLogging: String? = null

        try {
            val conn = openConnection(BASE_URL, "GET", accessToken)
            val (code, text) = readResponse(conn)
            rawResponseForLogging = text
            if (code != 200) {
                Log.e("FamilyRepository", "getStatus: HTTP $code, body=${bodyForLog(text)}")
                return@withContext FamilyResult.Error(errorMessage(text, code))
            }

            val json = JSONObject(text)
            if (!json.optBoolean("in_family", false)) {
                Log.d("FamilyRepository", "getStatus: server says in_family=false, raw body=${bodyForLog(text)}")
                return@withContext FamilyResult.Success(FamilyStatus(inFamily = false))
            }

            val membersJson = json.optJSONArray("members")
            val members = mutableListOf<FamilyMember>()
            if (membersJson != null) {
                for (i in 0 until membersJson.length()) {
                    // One malformed member entry used to fail the *entire*
                    // getStatus() call (the exception propagated out of this
                    // loop into the outer catch, turning a perfectly good
                    // "you're in a family" response into a generic Error that
                    // both FamilyActivity and FamilyLiveActivity then treated
                    // as "not in a family" / "not eligible" - which looked
                    // exactly like an empty roster with no indication why.
                    // Skip just the bad entry instead so one odd record can't
                    // take down everyone else's rows.
                    try {
                        val m = membersJson.getJSONObject(i)
                        members.add(
                            FamilyMember(
                                userId = m.optString("user_id"),
                                handle = m.optStringOrNull("handle"),
                                displayName = m.optStringOrNull("display_name"),
                                avatarUrl = m.optStringOrNull("avatar_url"),
                                role = m.optString("role"),
                                joinedAt = m.optStringOrNull("joined_at"),
                                currentStation = m.optStringOrNull("current_station"),
                                stationUpdatedAt = m.optStringOrNull("station_updated_at")
                            )
                        )
                    } catch (e: Exception) {
                        Log.e("FamilyRepository", "getStatus: skipping malformed member at index $i: ${bodyForLog(membersJson.opt(i)?.toString())}", e)
                    }
                }
            }

            val shareStationEnabled = json.optBoolean("share_station_enabled", false)
            saveLocalStationSharing(shareStationEnabled)

            FamilyResult.Success(
                FamilyStatus(
                    inFamily = true,
                    familyId = json.optString("family_id"),
                    isOwner = json.optBoolean("is_owner", false),
                    ownerHandle = json.optStringOrNull("owner_handle"),
                    trackingActive = json.optBoolean("tracking_active", false),
                    shareStationEnabled = shareStationEnabled,
                    memberCount = json.optInt("member_count", members.size),
                    maxMembers = json.optInt("max_members", 5),
                    members = members
                )
            )
        } catch (e: Exception) {
            Log.e("FamilyRepository", "getStatus error, raw body=${bodyForLog(rawResponseForLogging)}", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * PATCH /family/station-sharing - the explicit opt-in toggle. Cached
     * locally on success so JourneyService can check it without a network
     * round-trip on every station arrival (see isStationSharingEnabledLocal).
     */
    suspend fun updateStationSharing(enabled: Boolean): FamilyResult<Unit> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext FamilyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/station-sharing", "PATCH", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply { put("enabled", enabled) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext FamilyResult.Error(errorMessage(text, code))
            saveLocalStationSharing(enabled)
            FamilyResult.Success(Unit)
        } catch (e: Exception) {
            Log.e("FamilyRepository", "updateStationSharing error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * POST /family/station - called by JourneyService on station arrival.
     * Fire-and-forget from the caller's perspective (a missed update just
     * means a stale station shown to family until the next arrival), so
     * this intentionally doesn't surface errors to any UI - just logs.
     */
    suspend fun pushCurrentStation(stationName: String, lineId: String?): FamilyResult<Unit> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext FamilyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/station", "POST", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply {
                put("station_name", stationName)
                if (lineId != null) put("line_id", lineId)
            }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext FamilyResult.Error(errorMessage(text, code))
            FamilyResult.Success(Unit)
        } catch (e: Exception) {
            Log.e("FamilyRepository", "pushCurrentStation error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * Local, no-network read of whether station sharing is on - kept in sync
     * by getStatus()/updateStationSharing() so JourneyService can check this
     * on every station arrival without a network call in the hot path.
     * Defaults closed (false) so a never-synced cache fails toward privacy.
     */
    fun isStationSharingEnabledLocal(): Boolean = prefs.getBoolean("share_station_enabled", false)

    private fun saveLocalStationSharing(enabled: Boolean) {
        prefs.edit().putBoolean("share_station_enabled", enabled).apply()
    }

    /** POST /family - create a new group. Fails if already in one, or without an active aylik/yillik plan. */
    suspend fun createFamily(): FamilyResult<String> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext FamilyResult.Error("User not logged in")

        try {
            val conn = openConnection(BASE_URL, "POST", accessToken, hasBody = true)
            writeBody(conn, "{}")
            val (code, text) = readResponse(conn)
            if (code != 201) return@withContext FamilyResult.Error(errorMessage(text, code))
            FamilyResult.Success(JSONObject(text).optString("family_id"))
        } catch (e: Exception) {
            Log.e("FamilyRepository", "createFamily error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** POST /family/invite - owner only. Returns whether the invite email actually sent. */
    suspend fun invite(email: String): FamilyResult<Boolean> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext FamilyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/invite", "POST", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply { put("email", email) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 201) return@withContext FamilyResult.Error(errorMessage(text, code))
            FamilyResult.Success(JSONObject(text).optBoolean("email_sent", false))
        } catch (e: Exception) {
            Log.e("FamilyRepository", "invite error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** GET /family/invite/:token - no auth needed; the token itself is the credential. */
    suspend fun previewInvite(token: String): FamilyResult<InvitePreview> = withContext(Dispatchers.IO) {
        try {
            val conn = openConnection("$BASE_URL/invite/$token", "GET", accessToken = null)
            val (_, text) = readResponse(conn)
            val json = JSONObject(text)
            FamilyResult.Success(
                InvitePreview(
                    valid = json.optBoolean("valid", false),
                    inviterHandle = json.optString("inviter_handle").takeIf { it.isNotBlank() },
                    memberCount = json.optInt("member_count", 0),
                    maxMembers = json.optInt("max_members", 5),
                    error = json.optString("error").takeIf { it.isNotBlank() }
                )
            )
        } catch (e: Exception) {
            Log.e("FamilyRepository", "previewInvite error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** POST /family/decline - no auth needed, same token-is-the-credential model as preview. */
    suspend fun declineInvite(token: String): FamilyResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val conn = openConnection("$BASE_URL/decline", "POST", accessToken = null, hasBody = true)
            writeBody(conn, JSONObject().apply { put("token", token) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext FamilyResult.Error(errorMessage(text, code))
            FamilyResult.Success(Unit)
        } catch (e: Exception) {
            Log.e("FamilyRepository", "declineInvite error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** POST /family/accept - the invited person must be logged in with their own Avar ID first. */
    suspend fun acceptInvite(token: String): FamilyResult<String> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext FamilyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/accept", "POST", accessToken, hasBody = true)
            writeBody(conn, JSONObject().apply { put("token", token) }.toString())
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext FamilyResult.Error(errorMessage(text, code))
            FamilyResult.Success(JSONObject(text).optString("family_id"))
        } catch (e: Exception) {
            Log.e("FamilyRepository", "acceptInvite error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** DELETE /family/members/:userId - owner removes anyone; a member can remove themself (leave). */
    suspend fun removeMember(userId: String): FamilyResult<Unit> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext FamilyResult.Error("User not logged in")

        try {
            val conn = openConnection("$BASE_URL/members/$userId", "DELETE", accessToken)
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext FamilyResult.Error(errorMessage(text, code))
            FamilyResult.Success(Unit)
        } catch (e: Exception) {
            Log.e("FamilyRepository", "removeMember error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
    }

    /** DELETE /family - owner only, dissolves the whole group. */
    suspend fun deleteFamily(): FamilyResult<Unit> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext FamilyResult.Error("User not logged in")

        try {
            val conn = openConnection(BASE_URL, "DELETE", accessToken)
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext FamilyResult.Error(errorMessage(text, code))
            FamilyResult.Success(Unit)
        } catch (e: Exception) {
            Log.e("FamilyRepository", "deleteFamily error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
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

    private fun errorMessage(body: String, code: Int): String {
        val fromServer = runCatching { JSONObject(body).optString("error") }.getOrNull()
        return fromServer?.takeIf { it.isNotBlank() } ?: "HTTP $code"
    }
}

/**
 * org.json's JSONObject.optString() stringifies an explicit JSON `null`
 * value (as opposed to a missing key) to the literal text "null" rather
 * than returning "" - the backend sends `current_station`/`station_updated_at`
 * as explicit null for members who aren't sharing, so the plain
 * .optString().takeIf { isNotBlank() } pattern used to let that literal
 * "null" string through and show up as-is in the UI. isNull() correctly
 * treats "missing" and "explicit null" the same way, which is what every
 * caller here actually wants.
 */
private fun JSONObject.optStringOrNull(key: String): String? {
    if (isNull(key)) return null
    return optString(key).takeIf { it.isNotBlank() }
}
