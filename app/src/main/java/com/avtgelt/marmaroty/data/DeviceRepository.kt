package com.avtgelt.marmaroty.data

import android.content.Context
import com.avtgelt.marmaroty.R
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class DeviceRepository(private val context: Context) {

    private val avarIdRepo = AvarIdRepository(context)
    private val BASE_URL = "https://api.avartech.net/api"

    suspend fun getConnectedDevices(): List<DeviceInfo> {
        val accessToken = avarIdRepo.getAccessToken() ?: return emptyList()

        return try {
            val url = URL("$BASE_URL/users/me/sessions")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $accessToken")
                connectTimeout = 10_000
                readTimeout = 10_000
            }

            if (conn.responseCode != 200) return emptyList()

            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            val sessionsArray: JSONArray = JSONObject(responseText).optJSONArray("sessions") ?: JSONArray()

            (0 until sessionsArray.length()).map { i ->
                val s = sessionsArray.getJSONObject(i)
                DeviceInfo(
                    id = s.optString("id"),
                    label = describeDevice(s.optString("user_agent")),
                    ipAddress = s.optString("ip").takeIf { it.isNotBlank() },
                    lastSeen = parseIsoToMillis(s.optString("created_at")),
                    isCurrentDevice = s.optBoolean("is_current", false)
                )
            }.sortedWith(compareByDescending<DeviceInfo> { it.isCurrentDevice }.thenByDescending { it.lastSeen })
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    /**
     * Actually revokes the session server-side (not a local-only removal).
     * Returns true only if the backend confirmed the revoke succeeded.
     */
    suspend fun removeDevice(sessionId: String): Boolean {
        val accessToken = avarIdRepo.getAccessToken() ?: return false

        return try {
            val url = URL("$BASE_URL/users/me/sessions/$sessionId")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                setRequestProperty("Authorization", "Bearer $accessToken")
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            conn.responseCode == 200
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun describeDevice(userAgent: String): String {
        val ua = userAgent.lowercase()
        val browser = when {
            ua.contains("edg") -> "Edge"
            ua.contains("chrome") -> "Chrome"
            ua.contains("firefox") -> "Firefox"
            ua.contains("safari") -> "Safari"
            else -> context.getString(R.string.device_unknown_browser)
        }
        val os = when {
            ua.contains("android") -> "Android"
            ua.contains("windows") -> "Windows"
            ua.contains("mac os") -> "macOS"
            ua.contains("iphone") || ua.contains("ipad") -> "iOS"
            ua.contains("linux") -> "Linux"
            else -> null
        }
        return if (os != null) "$browser, $os" else browser
    }

    private fun parseIsoToMillis(iso: String): Long {
        return try {
            java.time.Instant.parse(iso).toEpochMilli()
        } catch (e: Exception) {
            System.currentTimeMillis()
        }
    }
}
