package com.avtgelt.marmaroty.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class BillingRepository(private val context: Context) {

    private val avarIdRepo = AvarIdRepository(context)
    private val BASE_URL = "https://api.avartech.net/api/integrations/marmarotay/billing"
    private val prefs = context.getSharedPreferences("billing_prefs", Context.MODE_PRIVATE)

    fun getLocalPlan(): String = prefs.getString("current_plan", "free") ?: "free"

    private fun saveLocalPlan(plan: String) {
        prefs.edit().putString("current_plan", normalizePlan(plan)).apply()
    }

    /**
     * The backend omits the "plan" field entirely for a free user rather than
     * sending "free" explicitly. org.json's optString("plan") then returns ""
     * (not null) for that case, and "" != "free" reads as Pro everywhere
     * getLocalPlan() is checked. Normalize any blank/whitespace plan to
     * "free" before it ever reaches the cache, so a missing or unexpected
     * field fails closed instead of silently unlocking every Pro feature.
     */
    private fun normalizePlan(plan: String): String = plan.trim().ifBlank { "free" }

    suspend fun linkPurchase(productId: String, purchaseToken: String): BillingResult = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext BillingResult.Error("User not logged in with Avar ID")

        try {
            val url = URL("$BASE_URL/link-purchase")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $accessToken")
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 15_000
            }

            val body = JSONObject().apply {
                put("product_id", productId)
                put("purchase_token", purchaseToken)
            }.toString()

            OutputStreamWriter(conn.outputStream).use { it.write(body) }

            val responseCode = conn.responseCode
            val responseText = if (responseCode in 200..299) {
                conn.inputStream.bufferedReader().readText()
            } else {
                conn.errorStream?.bufferedReader()?.readText() ?: ""
            }

            if (responseCode == 200) {
                val json = JSONObject(responseText)
                val plan = normalizePlan(json.optString("plan"))
                saveLocalPlan(plan)
                BillingResult.Success(
                    plan = plan,
                    state = json.optString("subscription_state")
                )
            } else {
                val errJson = runCatching { JSONObject(responseText) }.getOrNull()
                val errMsg = errJson?.optString("error") ?: "HTTP $responseCode"
                BillingResult.Error(errMsg)
            }
        } catch (e: Exception) {
            Log.e("BillingRepository", "linkPurchase error", e)
            BillingResult.Error(e.message ?: "Unknown error")
        }
    }

    suspend fun getSubscriptionStatus(): BillingResult = withContext(Dispatchers.IO) {
        val accessToken = avarIdRepo.getAccessToken()
            ?: return@withContext BillingResult.Error("User not logged in")

        try {
            val url = URL("$BASE_URL/status")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $accessToken")
                connectTimeout = 10_000
                readTimeout = 10_000
            }

            val responseCode = conn.responseCode
            val responseText = if (responseCode in 200..299) {
                conn.inputStream.bufferedReader().readText()
            } else {
                conn.errorStream?.bufferedReader()?.readText() ?: ""
            }

            if (responseCode == 200) {
                val json = JSONObject(responseText)
                val plan = normalizePlan(json.optString("plan"))
                saveLocalPlan(plan)
                BillingResult.Success(
                    plan = plan,
                    state = json.optString("subscription_state"),
                    expiresAt = json.optString("expires_at")
                )
            } else {
                BillingResult.Error("HTTP $responseCode")
            }
        } catch (e: Exception) {
            BillingResult.Error(e.message ?: "Unknown error")
        }
    }

    sealed class BillingResult {
        data class Success(val plan: String, val state: String, val expiresAt: String? = null) : BillingResult()
        data class Error(val message: String) : BillingResult()
    }
}
