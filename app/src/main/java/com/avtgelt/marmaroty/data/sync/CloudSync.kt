package com.avtgelt.marmaroty.data.sync

import android.content.Context
import android.os.Build
import android.util.Base64
import android.util.Log
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.JourneyRepository
import com.avtgelt.marmaroty.data.SavedJourney
import com.avtgelt.marmaroty.data.automation.AutomationRepository
import com.avtgelt.marmaroty.data.automation.AutomationRule
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.avtgelt.marmaroty.data.local.JourneyLog
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Device sync of automations, saved routes and finished trips through the Avar API
 * (/api/integrations/marmarotay/sync-data), so the user's phones and the web dashboard see the
 * same data. Opt-in per account and off by default (Ayarlar → "Cihazlar arası senkronizasyon").
 *
 * A sync first sends what changed here, then takes what changed elsewhere (a fresh start takes
 * the account's copy first, so an old phone joining can't overwrite newer edits):
 * - Changes are found by fingerprint: each item's JSON hash is remembered when it is sent or
 *   received, so an item whose hash differs was edited here, and a remembered item that is gone
 *   was deleted here (sent as a tombstone). No repository has to track edits itself.
 * - The server keeps the newest write (client time), so the later edit wins across devices.
 * - Remote changes come in pages after a stored cursor; a new server epoch (sync turned on again
 *   or erased) makes this phone send and fetch everything again.
 * - Sync belongs to the account that turned it on: under another account it counts as off, so
 *   one person's data never lands in another's account.
 */
object CloudSync {

    private const val TAG = "CloudSync"
    private const val BASE_URL = "https://api.avartech.net/api/integrations/marmarotay/sync-data"
    private const val PREFS = "cloud_sync"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_USER = "user_id"
    private const val KEY_EPOCH = "epoch"
    private const val KEY_CURSOR = "cursor"
    private const val KEY_SENT = "sent_hashes"
    private const val BATCH = 500
    private const val DEBOUNCE_MS = 3_000L

    enum class Result { OK, OFF, SIGNED_OUT, FAILED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val gson = Gson()
    private var pending: Job? = null

    /** True while remote changes are written locally, so those writes don't ask for another sync. */
    @Volatile
    private var applyingRemote = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * The signed-in account's id, from the access token's "id" claim: the saved user JSON doesn't
     * reliably carry "user_id" (found on the phone, 2026-11-02: it was empty, which would make
     * every account look like the one that turned sync on). No id → sync counts as off.
     */
    private fun currentUserId(context: Context): String? {
        val user = AvarIdRepository(context.applicationContext).getSavedUser() ?: return null
        val fromToken = try {
            val payload = user.accessToken.split(".")[1]
            JSONObject(String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP))).optString("id")
        } catch (e: Exception) {
            ""
        }
        return fromToken.ifBlank { user.userId }.takeIf { it.isNotBlank() }
    }

    /** On for this phone and for the account signed in now. */
    fun isEnabled(context: Context): Boolean {
        val p = prefs(context)
        val user = currentUserId(context) ?: return false
        return p.getBoolean(KEY_ENABLED, false) && p.getString(KEY_USER, null) == user
    }

    /** Asks for a sync a few seconds from now (after a local change, or when the app opens). */
    fun requestSync(context: Context) {
        if (applyingRemote || !isEnabled(context)) return
        val app = context.applicationContext
        synchronized(this) {
            pending?.cancel()
            pending = scope.launch {
                delay(DEBOUNCE_MS)
                syncNow(app)
            }
        }
    }

    /**
     * Turns sync on or off on the server, then here. Off with [deleteServerCopy] erases the
     * server copy; without it the copy stays (frozen, visible on the web). Returns false when
     * the server couldn't be reached or refused.
     */
    suspend fun setEnabled(context: Context, enabled: Boolean, deleteServerCopy: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val user = currentUserId(app) ?: return@withContext false
        val body = JSONObject().put("enabled", enabled).put("delete_server_copy", deleteServerCopy)
        val (code, json) = request(app, "PATCH", "$BASE_URL/status", body) ?: return@withContext false
        if (code != 200 || json == null) return@withContext false
        mutex.withLock {
            // A fresh start either way: on sends and fetches everything, off forgets the state
            prefs(app).edit()
                .putBoolean(KEY_ENABLED, enabled)
                .putString(KEY_USER, user)
                .putLong(KEY_EPOCH, if (enabled) json.optLong("epoch", 0L) else 0L)
                .remove(KEY_CURSOR)
                .remove(KEY_SENT)
                .apply()
        }
        if (enabled) syncNow(app)
        true
    }

    /** One full sync: status, send local changes, take remote ones. Serialised. */
    suspend fun syncNow(context: Context): Result = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        mutex.withLock {
            if (!isEnabled(app)) return@withLock Result.OFF
            try {
                sync(app)
            } catch (e: Exception) {
                Log.w(TAG, "Sync failed: ${e.message}")
                Result.FAILED
            }
        }
    }

    private suspend fun sync(app: Context): Result {
        val p = prefs(app)
        val (statusCode, status) = request(app, "GET", "$BASE_URL/status") ?: return Result.FAILED
        if (statusCode == 401) return Result.SIGNED_OUT
        if (statusCode != 200 || status == null) return Result.FAILED
        if (!status.optBoolean("enabled")) {
            // Turned off or erased elsewhere (the web): stop here too
            p.edit().putBoolean(KEY_ENABLED, false).remove(KEY_CURSOR).remove(KEY_SENT).apply()
            return Result.OFF
        }
        val epoch = status.optLong("epoch", 0L)
        if (epoch != p.getLong(KEY_EPOCH, 0L)) {
            p.edit().putLong(KEY_EPOCH, epoch).remove(KEY_CURSOR).remove(KEY_SENT).apply()
        }

        val sent = readSent(p)
        // A fresh start (just turned on, or a new epoch) takes the account's copy first: pushing
        // first would date every local item "now" and overwrite newer edits made elsewhere
        if (sent.isEmpty() && p.getString(KEY_CURSOR, null) == null) {
            if (!pull(app, sent)) return Result.FAILED
            writeSent(p, sent)
        }
        if (!push(app, sent)) return Result.OFF.takeIf { !isEnabled(app) } ?: Result.FAILED
        writeSent(p, sent)
        if (!pull(app, sent)) return Result.FAILED
        writeSent(p, sent)
        return Result.OK
    }

    // ------------------------------------------------------------------ push

    /** Sends new/edited items and tombstones for deleted ones. Updates [sent]. */
    private suspend fun push(app: Context, sent: MutableMap<String, String>): Boolean {
        val local = localItems(app)
        val now = System.currentTimeMillis()
        val changes = mutableListOf<Pair<String, JSONObject>>()
        for ((key, item) in local) {
            if (sent[key] != item.hash) changes += key to item.toJson(now)
        }
        for (key in sent.keys - local.keys) {
            val (kind, id) = key.split(':', limit = 2)
            changes += key to JSONObject().put("kind", kind).put("item_id", id).put("updated_at", now).put("deleted", true)
        }
        for (chunk in changes.chunked(BATCH)) {
            val body = JSONObject()
                .put("device", Build.MODEL.take(60))
                .put("items", JSONArray(chunk.map { it.second }))
            val (code, json) = request(app, "POST", BASE_URL, body) ?: return false
            if (code == 409) {
                prefs(app).edit().putBoolean(KEY_ENABLED, false).apply()
                return false
            }
            if (code != 200 || json == null) return false
            // Applied, stale (the pull brings the newer one) and rejected (too big / over the
            // limit: retrying wouldn't help) all count as handled, so they aren't sent again
            for ((key, item) in chunk) {
                if (item.optBoolean("deleted")) sent.remove(key) else sent[key] = local.getValue(key).hash
            }
            val rejected = json.optJSONArray("rejected")
            if (rejected != null && rejected.length() > 0) Log.w(TAG, "Server rejected ${rejected.length()} item(s)")
        }
        return true
    }

    // ------------------------------------------------------------------ pull

    /** Applies remote changes after the stored cursor, page by page. Updates [sent]. */
    private suspend fun pull(app: Context, sent: MutableMap<String, String>): Boolean {
        val p = prefs(app)
        var cursor = p.getString(KEY_CURSOR, null)
        var pages = 0
        while (pages++ < 100) {
            val url = BASE_URL + (cursor?.let { "?cursor=" + URLEncoder.encode(it, "UTF-8") } ?: "")
            val (code, json) = request(app, "GET", url) ?: return false
            if (code != 200 || json == null) return false
            val items = json.optJSONArray("items") ?: JSONArray()
            applyingRemote = true
            try {
                for (i in 0 until items.length()) applyRemote(app, items.getJSONObject(i), sent)
            } finally {
                applyingRemote = false
            }
            cursor = json.optString("cursor").takeIf { it.isNotBlank() && it != "null" } ?: cursor
            p.edit().putString(KEY_CURSOR, cursor).apply()
            writeSent(p, sent)
            if (!json.optBoolean("more")) return true
        }
        return true
    }

    private suspend fun applyRemote(app: Context, item: JSONObject, sent: MutableMap<String, String>) {
        val kind = item.optString("kind")
        val id = item.optString("item_id")
        val key = "$kind:$id"
        val data = item.optJSONObject("data")
        val deleted = item.optBoolean("deleted") || data == null
        when (kind) {
            KIND_AUTOMATION -> {
                val repo = AutomationRepository.getInstance(app)
                if (deleted) repo.deleteRule(id)
                else {
                    val rule = parse(data, AutomationRule::class.java)?.takeIf { it.id == id && (it.name as String?) != null } ?: return
                    repo.addOrUpdateRule(rule)
                    sent[key] = hashOf(rule)
                }
            }
            KIND_ROUTE -> {
                val repo = JourneyRepository(app)
                if (deleted) repo.deleteJourney(id)
                else {
                    val route = parse(data, SavedJourney::class.java)
                        ?.takeIf { it.id == id && (it.startStation as String?) != null && (it.endStation as String?) != null } ?: return
                    repo.upsertFromSync(route)
                    sent[key] = hashOf(route)
                }
            }
            KIND_TRIP -> {
                val dao = AppDatabase.getDatabase(app).journeyDao()
                val trip = if (deleted) tripFromId(id) else parse(data, TripData::class.java)?.toLog()
                if (trip == null || tripId(trip) != id) return
                if (deleted) dao.deleteAt(trip.startTime, trip.endTime)
                else {
                    if (dao.countAt(trip.startTime, trip.endTime) == 0) dao.insertJourney(trip)
                    sent[key] = hashOf(TripData.of(trip))
                }
            }
            else -> return
        }
        if (deleted) sent.remove(key)
    }

    // ------------------------------------------------------------------ local data

    private class LocalItem(val kind: String, val id: String, val json: String, val hash: String) {
        fun toJson(now: Long): JSONObject = JSONObject()
            .put("kind", kind).put("item_id", id).put("updated_at", now).put("deleted", false)
            .put("data", JSONObject(json))
    }

    private suspend fun localItems(app: Context): Map<String, LocalItem> {
        val items = LinkedHashMap<String, LocalItem>()
        fun add(kind: String, id: String, value: Any) {
            if (!ITEM_ID.matches(id)) return  // ids the server would refuse
            val json = gson.toJson(value)
            items["$kind:$id"] = LocalItem(kind, id, json, sha(json))
        }
        AutomationRepository.getInstance(app).rules.value.forEach { add(KIND_AUTOMATION, it.id, it) }
        JourneyRepository(app).getJourneys().forEach { add(KIND_ROUTE, it.id, it) }
        AppDatabase.getDatabase(app).journeyDao().getSavedJourneys()
            .filter { it.status == "COMPLETED" }
            .forEach { add(KIND_TRIP, tripId(it), TripData.of(it)) }
        return items
    }

    /** What a synced trip carries: the Room row without its local auto-increment id. */
    private data class TripData(
        val startStation: String?, val targetStation: String?, val startTime: Long, val endTime: Long,
        val status: String?, val lineId: String?, val cityId: String?
    ) {
        fun toLog(): JourneyLog? {
            if (startTime <= 0 || endTime < startTime) return null
            return JourneyLog(
                startStation = startStation.orEmpty(), targetStation = targetStation.orEmpty(),
                startTime = startTime, endTime = endTime, status = status ?: "COMPLETED", lineId = lineId, cityId = cityId
            )
        }

        companion object {
            fun of(log: JourneyLog) = TripData(log.startStation, log.targetStation, log.startTime, log.endTime, log.status, log.lineId, log.cityId)
        }
    }

    /** Trips have no stable id of their own: start and end time (ms) identify one. */
    private fun tripId(log: JourneyLog) = "t-${log.startTime}-${log.endTime}"

    private fun tripFromId(id: String): JourneyLog? {
        val match = Regex("^t-(\\d+)-(\\d+)$").find(id) ?: return null
        return JourneyLog(startTime = match.groupValues[1].toLong(), endTime = match.groupValues[2].toLong())
    }

    private fun hashOf(value: Any) = sha(gson.toJson(value))

    private fun sha(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    private fun <T> parse(data: JSONObject, type: Class<T>): T? =
        try { gson.fromJson(data.toString(), type) } catch (e: Exception) { null }

    private fun readSent(p: android.content.SharedPreferences): MutableMap<String, String> {
        val json = p.getString(KEY_SENT, null) ?: return mutableMapOf()
        return try {
            val obj = JSONObject(json)
            obj.keys().asSequence().associateWith { obj.getString(it) }.toMutableMap()
        } catch (e: Exception) {
            mutableMapOf()
        }
    }

    private fun writeSent(p: android.content.SharedPreferences, sent: Map<String, String>) {
        p.edit().putString(KEY_SENT, JSONObject(sent as Map<*, *>).toString()).apply()
    }

    // ------------------------------------------------------------------ http

    /** (status code, JSON body or null); null when the server couldn't be reached or no session. */
    private fun request(app: Context, method: String, url: String, body: JSONObject? = null): Pair<Int, JSONObject?>? {
        val token = AvarIdRepository(app).getAccessToken() ?: return null
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method  // Android's implementation accepts PATCH (as the other repositories use it)
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 15_000
                readTimeout = 30_000
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
            }
            if (body != null) OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }
            code to text?.let { runCatching { JSONObject(it) }.getOrNull() }
        } catch (e: Exception) {
            Log.w(TAG, "$method failed: ${e.message}")
            null
        }
    }

    private const val KIND_AUTOMATION = "automation"
    private const val KIND_ROUTE = "route"
    private const val KIND_TRIP = "trip"
    private val ITEM_ID = Regex("^[A-Za-z0-9_.:-]{1,80}$")
}
