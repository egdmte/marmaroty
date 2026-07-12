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

    data class FamilyMember(
        val userId: String,
        val handle: String?,
        val displayName: String?,
        val avatarUrl: String?,
        val role: String,
        val joinedAt: String?
    )

    data class FamilyStatus(
        val inFamily: Boolean,
        val familyId: String? = null,
        val isOwner: Boolean = false,
        val ownerHandle: String? = null,
        val trackingActive: Boolean = false,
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

    /** GET /family - current user's family status, or { in_family: false }. */
    suspend fun getStatus(): FamilyResult<FamilyStatus> = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext FamilyResult.Error("User not logged in")

        try {
            val conn = openConnection(BASE_URL, "GET", accessToken)
            val (code, text) = readResponse(conn)
            if (code != 200) return@withContext FamilyResult.Error(errorMessage(text, code))

            val json = JSONObject(text)
            if (!json.optBoolean("in_family", false)) {
                return@withContext FamilyResult.Success(FamilyStatus(inFamily = false))
            }

            val membersJson = json.optJSONArray("members")
            val members = mutableListOf<FamilyMember>()
            if (membersJson != null) {
                for (i in 0 until membersJson.length()) {
                    val m = membersJson.getJSONObject(i)
                    members.add(
                        FamilyMember(
                            userId = m.optString("user_id"),
                            handle = m.optString("handle").takeIf { it.isNotBlank() },
                            displayName = m.optString("display_name").takeIf { it.isNotBlank() },
                            avatarUrl = m.optString("avatar_url").takeIf { it.isNotBlank() },
                            role = m.optString("role"),
                            joinedAt = m.optString("joined_at").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            FamilyResult.Success(
                FamilyStatus(
                    inFamily = true,
                    familyId = json.optString("family_id"),
                    isOwner = json.optBoolean("is_owner", false),
                    ownerHandle = json.optString("owner_handle").takeIf { it.isNotBlank() },
                    trackingActive = json.optBoolean("tracking_active", false),
                    memberCount = json.optInt("member_count", members.size),
                    maxMembers = json.optInt("max_members", 5),
                    members = members
                )
            )
        } catch (e: Exception) {
            Log.e("FamilyRepository", "getStatus error", e)
            FamilyResult.Error(e.message ?: "Unknown error")
        }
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
