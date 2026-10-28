package com.avtgelt.marmaroty.ui.family

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.data.FamilyRepository
import com.avtgelt.marmaroty.ui.settings.SubscriptionActivity
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.launch

/**
 * UI for "Aile Takibi" — a door into the family-group endpoints that
 * already exist and already work on the backend (see FamilyRepository's
 * KDoc; marmarotay/panel/aile.html on the website is the reference
 * implementation these same routes already power). Nothing here is new
 * backend behavior, just the Android screen that was never built for it.
 */
class FamilyActivity : BaseActivity() {

    private val familyRepository by lazy { FamilyRepository(this) }
    private val billingRepository by lazy { BillingRepository(this) }
    private val avarIdRepo by lazy { AvarIdRepository(this) }

    // Mirrors the backend's FAMILY_ELIGIBLE_PLANS exactly. A one-time
    // purchase plan wouldn't be accepted server-side either, so the looser
    // "not free" check used elsewhere (e.g. FareUsageActivity) isn't
    // narrow enough here.
    private val eligiblePlans = setOf("aylik", "yillik")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_family)
        applyTopSystemBarPadding()

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<MaterialButton>(R.id.btnFamilyUpgrade).setOnClickListener {
            startActivity(Intent(this, com.avtgelt.marmaroty.ui.plus.PaywallActivity::class.java))
        }

        findViewById<MaterialButton>(R.id.btnCreateFamily).setOnClickListener {
            createFamily()
        }

        findViewById<MaterialButton>(R.id.btnInvite).setOnClickListener {
            showInviteDialog()
        }

        findViewById<MaterialButton>(R.id.btnLeaveFamily).setOnClickListener {
            confirmLeave()
        }

        findViewById<MaterialButton>(R.id.btnDeleteFamily).setOnClickListener {
            confirmDelete()
        }

        loadStatus()
    }

    override fun onResume() {
        super.onResume()
        // Plan or membership could have changed elsewhere (Subscription
        // screen, another device, an accepted invite) since this screen
        // was last on top.
        loadStatus()
    }

    private fun showState(
        loading: Boolean = false,
        notEligible: Boolean = false,
        noFamily: Boolean = false,
        inFamily: Boolean = false
    ) {
        findViewById<View>(R.id.layoutLoading).visibility = if (loading) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutNotEligible).visibility = if (notEligible) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutNoFamily).visibility = if (noFamily) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutInFamily).visibility = if (inFamily) View.VISIBLE else View.GONE
    }

    private fun loadStatus() {
        showState(loading = true)

        lifecycleScope.launch {
            when (val result = familyRepository.getStatus()) {
                is FamilyRepository.FamilyResult.Success -> {
                    val status = result.data
                    if (status.inFamily) {
                        renderInFamily(status)
                    } else {
                        renderEligibilityGate()
                    }
                }
                is FamilyRepository.FamilyResult.Error -> {
                    Toast.makeText(
                        this@FamilyActivity,
                        getString(R.string.family_error_format, result.message),
                        Toast.LENGTH_SHORT
                    ).show()
                    renderEligibilityGate()
                }
            }
        }
    }

    /** Not (or no longer) in a family: gate on plan, same order the backend checks in. */
    private fun renderEligibilityGate() {
        val plan = billingRepository.getLocalPlan()
        if (plan in eligiblePlans) {
            showState(noFamily = true)
        } else {
            showState(notEligible = true)
        }
    }

    private fun renderInFamily(status: FamilyRepository.FamilyStatus) {
        showState(inFamily = true)

        findViewById<TextView>(R.id.tvMemberCount).text =
            getString(R.string.family_member_count_format, status.memberCount, status.maxMembers)

        val tvTracking = findViewById<TextView>(R.id.tvTrackingStatus)
        if (status.trackingActive) {
            tvTracking.text = getString(R.string.family_tracking_active)
            tvTracking.setTextColor(0xFF4CAF50.toInt())
        } else {
            tvTracking.text = getString(R.string.family_tracking_inactive)
            tvTracking.setTextColor(0xFFF44336.toInt())
        }

        val switchShareStation = findViewById<MaterialSwitch>(R.id.switchShareStation)
        // Clear any listener before setting the checked state from the server
        // response, so restoring the real value doesn't itself fire a PATCH
        // call back to the server.
        switchShareStation.setOnCheckedChangeListener(null)
        switchShareStation.isChecked = status.shareStationEnabled
        switchShareStation.setOnCheckedChangeListener { _, isChecked -> toggleStationSharing(isChecked) }

        renderMembers(status)

        findViewById<MaterialButton>(R.id.btnInvite).visibility =
            if (status.isOwner && status.memberCount < status.maxMembers) View.VISIBLE else View.GONE
        findViewById<MaterialButton>(R.id.btnLeaveFamily).visibility =
            if (!status.isOwner) View.VISIBLE else View.GONE
        findViewById<MaterialButton>(R.id.btnDeleteFamily).visibility =
            if (status.isOwner) View.VISIBLE else View.GONE
    }

    private fun renderMembers(status: FamilyRepository.FamilyStatus) {
        val container = findViewById<LinearLayout>(R.id.containerMembers)
        container.removeAllViews()

        val myUserId = avarIdRepo.getSavedUser()?.userId

        for (member in status.members) {
            val row = layoutInflater.inflate(R.layout.item_family_member, container, false)

            val label = member.displayName?.takeIf { it.isNotBlank() }
                ?: member.handle?.takeIf { it.isNotBlank() }
                ?: getString(R.string.user_name_placeholder)

            val isSelf = myUserId != null && myUserId == member.userId

            row.findViewById<TextView>(R.id.tvInitial).text =
                label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            row.findViewById<TextView>(R.id.tvMemberName).text =
                if (isSelf) label + getString(R.string.family_you_suffix) else label
            row.findViewById<TextView>(R.id.tvMemberRole).text = if (member.role == "owner") {
                getString(R.string.family_role_owner)
            } else {
                getString(R.string.family_role_member)
            }

            val tvStation = row.findViewById<TextView>(R.id.tvMemberStation)
            if (!member.currentStation.isNullOrBlank()) {
                tvStation.text = getString(R.string.family_member_current_station_format, member.currentStation)
                tvStation.visibility = View.VISIBLE
            } else {
                tvStation.visibility = View.GONE
            }

            val btnRemove = row.findViewById<View>(R.id.btnRemove)
            if (status.isOwner && !isSelf) {
                btnRemove.visibility = View.VISIBLE
                btnRemove.setOnClickListener { confirmRemoveMember(member.userId, label) }
            } else {
                btnRemove.visibility = View.GONE
            }

            container.addView(row)
        }
    }

    /**
     * PATCHes the explicit station-sharing opt-in. On failure, flips the
     * switch back and shows the real error rather than leaving the UI
     * showing a state the backend never actually accepted.
     */
    private fun toggleStationSharing(enabled: Boolean) {
        lifecycleScope.launch {
            when (val result = familyRepository.updateStationSharing(enabled)) {
                is FamilyRepository.FamilyResult.Success -> { /* local cache already updated by the repository */ }
                is FamilyRepository.FamilyResult.Error -> {
                    showError(result.message)
                    val switchShareStation = findViewById<MaterialSwitch>(R.id.switchShareStation)
                    switchShareStation.setOnCheckedChangeListener(null)
                    switchShareStation.isChecked = !enabled
                    switchShareStation.setOnCheckedChangeListener { _, isChecked -> toggleStationSharing(isChecked) }
                }
            }
        }
    }

    private fun createFamily() {
        lifecycleScope.launch {
            when (val result = familyRepository.createFamily()) {
                is FamilyRepository.FamilyResult.Success -> loadStatus()
                is FamilyRepository.FamilyResult.Error -> showError(result.message)
            }
        }
    }

    private fun showInviteDialog() {
        val input = EditText(this)
        input.hint = getString(R.string.family_invite_dialog_hint)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS

        val container = FrameLayout(this)
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val margin16dp = (16 * resources.displayMetrics.density).toInt()
        params.leftMargin = margin16dp
        params.rightMargin = margin16dp
        input.layoutParams = params
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle(R.string.family_invite_dialog_title)
            .setView(container)
            .setPositiveButton(R.string.family_invite_button) { _, _ ->
                val email = input.text.toString().trim()
                if (email.isEmpty()) {
                    Toast.makeText(this, R.string.family_invite_email_empty, Toast.LENGTH_SHORT).show()
                } else {
                    sendInvite(email)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun sendInvite(email: String) {
        lifecycleScope.launch {
            when (val result = familyRepository.invite(email)) {
                is FamilyRepository.FamilyResult.Success -> {
                    val messageRes = if (result.data) {
                        R.string.family_invite_sent
                    } else {
                        R.string.family_invite_created_no_email
                    }
                    Toast.makeText(this@FamilyActivity, messageRes, Toast.LENGTH_SHORT).show()
                    loadStatus()
                }
                is FamilyRepository.FamilyResult.Error -> showError(result.message)
            }
        }
    }

    private fun confirmLeave() {
        val myUserId = avarIdRepo.getSavedUser()?.userId ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.family_leave_confirm_title)
            .setMessage(R.string.family_leave_confirm_message)
            .setPositiveButton(R.string.family_leave_button) { _, _ -> removeMember(myUserId) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setTitle(R.string.family_delete_confirm_title)
            .setMessage(R.string.family_delete_confirm_message)
            .setPositiveButton(R.string.family_delete_button) { _, _ -> deleteFamily() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmRemoveMember(userId: String, label: String) {
        AlertDialog.Builder(this)
            .setTitle(R.string.family_remove_confirm_title)
            .setMessage(getString(R.string.family_remove_confirm_message, label))
            .setPositiveButton(R.string.family_remove_button) { _, _ -> removeMember(userId) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun removeMember(userId: String) {
        lifecycleScope.launch {
            when (val result = familyRepository.removeMember(userId)) {
                is FamilyRepository.FamilyResult.Success -> loadStatus()
                is FamilyRepository.FamilyResult.Error -> showError(result.message)
            }
        }
    }

    private fun deleteFamily() {
        lifecycleScope.launch {
            when (val result = familyRepository.deleteFamily()) {
                is FamilyRepository.FamilyResult.Success -> loadStatus()
                is FamilyRepository.FamilyResult.Error -> showError(result.message)
            }
        }
    }

    private fun showError(message: String) {
        Toast.makeText(this, getString(R.string.family_error_format, message), Toast.LENGTH_SHORT).show()
    }
}
