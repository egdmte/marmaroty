package com.avtgelt.marmaroty.ui.family

import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.data.FamilyRepository
import com.avtgelt.marmaroty.ui.settings.SubscriptionActivity
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Standalone "everyone's live station" view, entered from the home screen.
 * Read-only — turning your own sharing on/off, inviting people, and leaving
 * the group all stay in FamilyActivity; this screen only ever shows the
 * result of FamilyRepository.getStatus(), filtered down to members who
 * currently have a non-null currentStation (i.e. someone explicitly opted
 * in AND has an active/just-finished background journey). Polls while
 * visible so it stays "live" without the user having to pull to refresh.
 */
class FamilyLiveActivity : BaseActivity() {

    private val familyRepository by lazy { FamilyRepository(this) }
    private val billingRepository by lazy { BillingRepository(this) }
    private val avarIdRepo by lazy { AvarIdRepository(this) }

    private val eligiblePlans = setOf("aylik", "yillik")
    private var pollJob: Job? = null

    companion object {
        private const val POLL_INTERVAL_MS = 15_000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_family_live)
        applyTopSystemBarPadding()

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnManageFamily).setOnClickListener { openFamilySettings() }

        findViewById<MaterialButton>(R.id.btnFamilyUpgrade).setOnClickListener {
            startActivity(Intent(this, com.avtgelt.marmaroty.ui.plus.PaywallActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnGoToFamily).setOnClickListener { openFamilySettings() }
        findViewById<MaterialButton>(R.id.btnManageFamilyFromEmpty).setOnClickListener { openFamilySettings() }
    }

    override fun onResume() {
        super.onResume()
        startPolling()
    }

    override fun onPause() {
        super.onPause()
        pollJob?.cancel()
    }

    private fun openFamilySettings() {
        startActivity(Intent(this, FamilyActivity::class.java))
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = lifecycleScope.launch {
            while (isActive) {
                loadStatus()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun showState(
        loading: Boolean = false,
        notEligible: Boolean = false,
        noFamily: Boolean = false,
        empty: Boolean = false,
        members: Boolean = false
    ) {
        findViewById<View>(R.id.layoutLoading).visibility = if (loading) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutNotEligible).visibility = if (notEligible) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutNoFamily).visibility = if (noFamily) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutEmpty).visibility = if (empty) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutMembers).visibility = if (members) View.VISIBLE else View.GONE
        findViewById<View>(R.id.btnManageFamily).visibility = if (empty || members) View.VISIBLE else View.GONE
    }

    private suspend fun loadStatus() {
        // Only show the full-screen spinner on the very first load; later
        // polls should update silently so the list doesn't flicker back to
        // a loading state every 15 seconds while the user is looking at it.
        val isFirstLoad = findViewById<View>(R.id.layoutLoading).visibility == View.VISIBLE &&
            findViewById<View>(R.id.layoutMembers).visibility != View.VISIBLE &&
            findViewById<View>(R.id.layoutEmpty).visibility != View.VISIBLE
        if (isFirstLoad) showState(loading = true)

        when (val result = familyRepository.getStatus()) {
            is FamilyRepository.FamilyResult.Success -> {
                val status = result.data
                if (!status.inFamily) {
                    renderEligibilityGate()
                    return
                }
                val liveMembers = status.members.filter { !it.currentStation.isNullOrBlank() }
                if (liveMembers.isEmpty()) {
                    showState(empty = true)
                } else {
                    showState(members = true)
                    renderLiveMembers(liveMembers)
                }
            }
            is FamilyRepository.FamilyResult.Error -> {
                // Don't clobber a currently-shown list with an error state on
                // a background poll failure (e.g. a dropped connection) -
                // only fall back to the gate on the very first load.
                if (isFirstLoad) {
                    Toast.makeText(this, getString(R.string.family_error_format, result.message), Toast.LENGTH_SHORT).show()
                    renderEligibilityGate()
                }
            }
        }
    }

    private fun renderEligibilityGate() {
        val plan = billingRepository.getLocalPlan()
        if (plan in eligiblePlans) {
            showState(noFamily = true)
        } else {
            showState(notEligible = true)
        }
    }

    private fun renderLiveMembers(members: List<FamilyRepository.FamilyMember>) {
        val container = findViewById<LinearLayout>(R.id.containerLiveMembers)
        container.removeAllViews()

        val myUserId = avarIdRepo.getSavedUser()?.userId

        for (member in members) {
            val row = layoutInflater.inflate(R.layout.item_family_live_member, container, false)

            val label = member.displayName?.takeIf { it.isNotBlank() }
                ?: member.handle?.takeIf { it.isNotBlank() }
                ?: getString(R.string.user_name_placeholder)

            val isSelf = myUserId != null && myUserId == member.userId

            row.findViewById<TextView>(R.id.tvInitial).text =
                label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            row.findViewById<TextView>(R.id.tvMemberName).text =
                if (isSelf) label + getString(R.string.family_you_suffix) else label
            row.findViewById<TextView>(R.id.tvMemberStation).text =
                getString(R.string.family_member_current_station_format, member.currentStation.orEmpty())

            val tvUpdatedAt = row.findViewById<TextView>(R.id.tvUpdatedAt)
            val relative = formatRelativeStationTime(member.stationUpdatedAt)
            if (relative != null) {
                tvUpdatedAt.text = getString(R.string.family_live_updated_format, relative)
                tvUpdatedAt.visibility = View.VISIBLE
            } else {
                tvUpdatedAt.visibility = View.GONE
            }

            container.addView(row)
        }
    }

    private fun formatRelativeStationTime(iso: String?): CharSequence? {
        if (iso.isNullOrBlank()) return null
        return try {
            val millis = Instant.parse(iso).toEpochMilli()
            DateUtils.getRelativeTimeSpanString(
                millis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            )
        } catch (e: Exception) {
            null
        }
    }
}
