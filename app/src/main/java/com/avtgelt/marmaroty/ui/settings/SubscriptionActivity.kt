package com.avtgelt.marmaroty.ui.settings

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.viewpager2.widget.ViewPager2
import com.android.billingclient.api.ProductDetails
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.billing.BillingClientWrapper
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.databinding.ActivitySubscriptionBinding
import kotlinx.coroutines.launch

/**
 * Swipeable subscription carousel: one page per offer (Tek Seferlik -> Aylık
 * -> Yıllık), each with its own short looping meter video reinforcing the
 * tier, mirroring the AlarmDistanceActivity pattern (ViewPager2 + one
 * dedicated ExoPlayer per page, played from the start whenever a page becomes
 * visible and left frozen on its last frame otherwise).
 *
 * The three pages, their order, and their videos are static local design —
 * they're built immediately in onCreate() and never depend on Play Billing
 * actually connecting (which it doesn't on an emulator, and can briefly fail
 * or be slow on a real device too). Only the price text and the ability to
 * actually purchase depend on live ProductDetails: real prices layer on top
 * of the "Loading price…" placeholder once Google responds, and tapping the
 * buy button before that resolves shows a toast instead of silently no-oping.
 *
 * Trial/first-time-discount eligibility is read directly from what Google
 * actually returns for the current signed-in Play Store account, not
 * assumed — Google only includes a free-trial pricing phase (or the
 * first-time-buying-plus offer) in the query result for users who are
 * genuinely eligible for it.
 */
class SubscriptionActivity : AppCompatActivity() {

    private enum class OfferKind { ONE_TIME, MONTHLY, YEARLY }

    private data class OfferSlot(
        val kind: OfferKind,
        val badgeRes: Int,
        val videoRawRes: Int
    )

    private data class ResolvedOffer(
        val kind: OfferKind,
        val isFirstMemberFraming: Boolean,
        val primaryPriceText: String,
        val secondaryPriceText: String?,
        val isTrialEligible: Boolean,
        val productDetails: ProductDetails,
        val offerToken: String?
    )

    private lateinit var binding: ActivitySubscriptionBinding
    private lateinit var billingClientWrapper: BillingClientWrapper
    private lateinit var billingRepository: BillingRepository

    private val accessGrantingStates = setOf(
        "SUBSCRIPTION_STATE_ACTIVE",
        "SUBSCRIPTION_STATE_IN_GRACE_PERIOD"
    )

    // Fixed display order/design: one-time, monthly, yearly. Known up front,
    // independent of whatever Play Billing does or doesn't return.
    private val slots = listOf(
        OfferSlot(OfferKind.ONE_TIME, R.string.subscription_offer_badge_onetime, R.raw.monthlynorec),
        OfferSlot(OfferKind.MONTHLY, R.string.subscription_offer_badge_monthly, R.raw.monthlywrec),
        OfferSlot(OfferKind.YEARLY, R.string.subscription_offer_badge_yearly, R.raw.yearly)
    )

    private var resolvedByKind: Map<OfferKind, ResolvedOffer> = emptyMap()
    private var currentOfferIndex = 0
    private val players = mutableListOf<ExoPlayer>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySubscriptionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyTopSystemBarPadding()

        billingRepository = BillingRepository(this)
        billingClientWrapper = BillingClientWrapper(this)
        billingClientWrapper.startConnection()

        binding.btnBack.setOnClickListener { finish() }

        binding.btnPrimaryAction.setOnClickListener {
            val kind = slots.getOrNull(currentOfferIndex)?.kind ?: return@setOnClickListener
            val offer = resolvedByKind[kind]
            if (offer == null) {
                Toast.makeText(this, getString(R.string.subscription_price_loading), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            billingClientWrapper.launchPurchaseFlow(this, offer.productDetails, offer.offerToken)
        }

        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                currentOfferIndex = position
                playPage(position)
                updatePrimaryActionText()
            }
        })

        setUpPagerShell()
        observeProductDetails()
        observePurchaseLinkEvents()
        checkSubscriptionStatus()
    }

    /**
     * Google's own purchase result isn't the last word - our backend still
     * has to accept the purchase before the user actually gets the plan
     * (see BillingClientWrapper.PurchaseLinkEvent). Previously this step
     * only logged on failure with nothing shown on screen, which is exactly
     * how someone could pay, have Google confirm it, and still find a
     * feature like Aile Planı locked with no explanation anywhere.
     */
    private fun observePurchaseLinkEvents() {
        lifecycleScope.launch {
            billingClientWrapper.purchaseLinkEvents.collect { event ->
                when (event) {
                    is BillingClientWrapper.PurchaseLinkEvent.Success -> showPurchaseConfirmation(event.plan)
                    is BillingClientWrapper.PurchaseLinkEvent.Error -> showPurchaseLinkError(event.message)
                }
            }
        }
    }

    private fun showPurchaseConfirmation(plan: String) {
        val planLabel = when (plan) {
            "aylik" -> getString(R.string.subscription_period_monthly)
            "yillik" -> getString(R.string.subscription_period_yearly)
            else -> plan
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.subscription_confirm_title)
            .setMessage(getString(R.string.subscription_confirm_message, planLabel))
            .setCancelable(false)
            .setPositiveButton(R.string.btn_ok) { _, _ -> finish() }
            .show()
    }

    private fun showPurchaseLinkError(message: String) {
        AlertDialog.Builder(this)
            .setTitle(R.string.subscription_link_error_title)
            .setMessage(getString(R.string.subscription_link_error_message, message))
            .setCancelable(false)
            .setPositiveButton(R.string.subscription_link_retry) { _, _ -> billingClientWrapper.retryLinkPurchase() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /**
     * Builds the pager and its videos immediately from the static slot list,
     * with placeholder price text, so the screen never renders blank while
     * waiting on (or in the absence of) real Play Billing data.
     */
    private fun setUpPagerShell() {
        releasePlayers()

        slots.forEach { slot ->
            players.add(
                ExoPlayer.Builder(this).build().apply {
                    setMediaItem(MediaItem.fromUri("android.resource://$packageName/${slot.videoRawRes}"))
                    repeatMode = Player.REPEAT_MODE_OFF
                    prepare()
                }
            )
        }

        binding.pager.adapter = SubscriptionOfferAdapter(buildPages()) { position -> players[position] }
        binding.pager.setCurrentItem(currentOfferIndex, false)
        playPage(currentOfferIndex)
        updatePrimaryActionText()
    }

    private fun buildPages(): List<SubscriptionOfferPage> = slots.map { slot ->
        val offer = resolvedByKind[slot.kind]
        SubscriptionOfferPage(
            badge = getString(slot.badgeRes),
            eyebrow = if (offer?.isFirstMemberFraming == true) getString(R.string.subscription_offer_eyebrow_first_members) else "",
            primaryPriceText = offer?.primaryPriceText ?: getString(R.string.subscription_price_loading),
            secondaryPriceText = offer?.secondaryPriceText,
            videoRawRes = slot.videoRawRes
        )
    }

    private fun observeProductDetails() {
        lifecycleScope.launch {
            billingClientWrapper.productDetails.collect { productDetailsList ->
                if (productDetailsList.isNotEmpty()) {
                    buildOffers(productDetailsList)
                }
            }
        }
    }

    private fun buildOffers(productDetailsList: List<ProductDetails>) {
        val monthlyCandidates = productDetailsList.filter {
            it.productId == "mart_plus_month"
        }
        val yearlyCandidates = productDetailsList.filter {
            it.productId == "mart_plus_yearly"
        }
        val oneTime = productDetailsList.firstOrNull { it.productId == "ontimpurch" }

        val resolved = mutableMapOf<OfferKind, ResolvedOffer>()

        oneTime?.let { resolveOneTimeOffer(it) }?.let { resolved[OfferKind.ONE_TIME] = it }
        resolveSubsOffer(
            monthlyCandidates,
            kind = OfferKind.MONTHLY,
            badge = getString(R.string.subscription_offer_badge_monthly),
            periodLabel = getString(R.string.subscription_period_monthly)
        )?.let { resolved[OfferKind.MONTHLY] = it }
        resolveSubsOffer(
            yearlyCandidates,
            kind = OfferKind.YEARLY,
            badge = getString(R.string.subscription_offer_badge_yearly),
            periodLabel = getString(R.string.subscription_period_yearly)
        )?.let { resolved[OfferKind.YEARLY] = it }

        if (resolved.isEmpty()) {
            Log.w("SubscriptionActivity", "No offers resolved from ${productDetailsList.size} products")
            return
        }

        resolvedByKind = resolved

        // Text-only refresh: real prices replace the "Loading price…"
        // placeholders without touching the players, so whatever video is
        // already playing/frozen on the current page isn't restarted.
        (binding.pager.adapter as? SubscriptionOfferAdapter)?.updatePages(buildPages())
        updatePrimaryActionText()
    }

    /**
     * Picks whichever candidate product currently shows a genuine free-trial
     * pricing phase for this account (priceAmountMicros == 0 in the first
     * phase means Google itself determined this user is trial-eligible right
     * now), falling back to the plain base price if neither candidate does.
     */
    private fun resolveSubsOffer(
        candidates: List<ProductDetails>,
        kind: OfferKind,
        badge: String,
        periodLabel: String
    ): ResolvedOffer? {
        for (pd in candidates) {
            val trialOffer = pd.subscriptionOfferDetails?.firstOrNull { offerDetail ->
                offerDetail.pricingPhases.pricingPhaseList.firstOrNull()?.priceAmountMicros == 0L
            }
            if (trialOffer != null) {
                val phases = trialOffer.pricingPhases.pricingPhaseList
                val basePhase = phases.getOrNull(1)
                return ResolvedOffer(
                    kind = kind,
                    isFirstMemberFraming = true,
                    primaryPriceText = getString(R.string.subscription_trial_free_month),
                    secondaryPriceText = basePhase?.let { getString(R.string.subscription_then_price_format, it.formattedPrice, periodLabel) },
                    isTrialEligible = true,
                    productDetails = pd,
                    offerToken = trialOffer.offerToken
                )
            }
        }

        val fallback = candidates.firstOrNull() ?: return null
        val offer = fallback.subscriptionOfferDetails?.firstOrNull() ?: return null
        val phase = offer.pricingPhases.pricingPhaseList.firstOrNull() ?: return null
        return ResolvedOffer(
            kind = kind,
            isFirstMemberFraming = false,
            primaryPriceText = phase.formattedPrice,
            secondaryPriceText = null,
            isTrialEligible = false,
            productDetails = fallback,
            offerToken = offer.offerToken
        )
    }

    /**
     * ontimpurch (INAPP) in standard Billing Library 5.0+ has exactly one
     * OneTimePurchaseOfferDetails object, which contains the price.
     * Unlike SUBS, it does not support multiple offers or offer tokens.
     */
    private fun resolveOneTimeOffer(productDetails: ProductDetails): ResolvedOffer? {
        val offer = productDetails.oneTimePurchaseOfferDetails ?: return null

        return ResolvedOffer(
            kind = OfferKind.ONE_TIME,
            isFirstMemberFraming = false,
            primaryPriceText = offer.formattedPrice,
            secondaryPriceText = null,
            isTrialEligible = false,
            productDetails = productDetails,
            offerToken = null // INAPP products don't use offer tokens.
        )
    }

    private fun playPage(position: Int) {
        players.forEachIndexed { index, player ->
            if (index == position) {
                player.seekTo(0)
                player.playWhenReady = true
            } else {
                player.playWhenReady = false
                player.seekTo(0)
            }
        }
    }

    private fun updatePrimaryActionText() {
        val kind = slots.getOrNull(currentOfferIndex)?.kind ?: return
        val offer = resolvedByKind[kind]
        binding.btnPrimaryAction.text = if (offer?.isTrialEligible == true) {
            getString(R.string.subscription_start_trial)
        } else {
            getString(R.string.subscription_buy)
        }
    }

    private fun releasePlayers() {
        players.forEach { it.release() }
        players.clear()
    }

    private fun checkSubscriptionStatus() {
        lifecycleScope.launch {
            val result = billingRepository.getSubscriptionStatus()
            if (result is BillingRepository.BillingResult.Success && accessGrantingStates.contains(result.state)) {
                val planLabel = when (result.plan) {
                    "aylik" -> getString(R.string.subscription_period_monthly)
                    "yillik" -> getString(R.string.subscription_period_yearly)
                    else -> result.plan
                }
                Toast.makeText(
                    this@SubscriptionActivity,
                    getString(R.string.subscription_current_plan_format, planLabel),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onDestroy() {
        releasePlayers()
        super.onDestroy()
        billingClientWrapper.endConnection()
    }
}
