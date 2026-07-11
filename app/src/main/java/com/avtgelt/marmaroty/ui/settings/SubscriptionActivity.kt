package com.avtgelt.marmaroty.ui.settings

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.viewpager2.widget.ViewPager2
import com.android.billingclient.api.ProductDetails
import com.avtgelt.marmaroty.R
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
 * Trial/first-time-discount eligibility is read directly from what Google
 * actually returns for the current signed-in Play Store account, not
 * assumed — Google only includes a free-trial pricing phase (or the
 * first-time-buying-plus offer) in the query result for users who are
 * genuinely eligible for it.
 */
class SubscriptionActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySubscriptionBinding
    private lateinit var billingClientWrapper: BillingClientWrapper
    private lateinit var billingRepository: BillingRepository

    private val accessGrantingStates = setOf(
        "SUBSCRIPTION_STATE_ACTIVE",
        "SUBSCRIPTION_STATE_IN_GRACE_PERIOD"
    )

    private data class ResolvedOffer(
        val badge: String,
        val isFirstMemberFraming: Boolean,
        val primaryPriceText: String,
        val secondaryPriceText: String?,
        val isTrialEligible: Boolean,
        val productDetails: ProductDetails,
        val offerToken: String?,
        val videoRawRes: Int
    )

    private var offers: List<ResolvedOffer> = emptyList()
    private var currentOfferIndex = 0
    private val players = mutableListOf<ExoPlayer>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySubscriptionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        billingRepository = BillingRepository(this)
        billingClientWrapper = BillingClientWrapper(this)
        billingClientWrapper.startConnection()

        binding.btnBack.setOnClickListener { finish() }

        binding.btnPrimaryAction.setOnClickListener {
            val offer = offers.getOrNull(currentOfferIndex) ?: return@setOnClickListener
            billingClientWrapper.launchPurchaseFlow(this, offer.productDetails, offer.offerToken)
        }

        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                currentOfferIndex = position
                playPage(position)
                updatePrimaryActionText()
            }
        })

        observeProductDetails()
        checkSubscriptionStatus()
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
            it.productId == "marmtmonth" || it.productId == "marmt-newusertier-monthly"
        }
        val yearlyCandidates = productDetailsList.filter {
            it.productId == "mart-yearly-sub" || it.productId == "yearly-discount"
        }
        val oneTime = productDetailsList.firstOrNull { it.productId == "ontimpurch" }

        // Display order: one-time, monthly, yearly.
        val resolved = mutableListOf<ResolvedOffer>()

        oneTime?.let { resolveOneTimeOffer(it) }?.let { resolved.add(it) }
        resolveSubsOffer(
            monthlyCandidates,
            badge = getString(R.string.subscription_offer_badge_monthly),
            periodLabel = getString(R.string.subscription_period_monthly),
            videoRawRes = R.raw.monthlywrec
        )?.let { resolved.add(it) }
        resolveSubsOffer(
            yearlyCandidates,
            badge = getString(R.string.subscription_offer_badge_yearly),
            periodLabel = getString(R.string.subscription_period_yearly),
            videoRawRes = R.raw.yearly
        )?.let { resolved.add(it) }

        if (resolved.isEmpty()) {
            Log.w("SubscriptionActivity", "No offers resolved from ${productDetailsList.size} products")
            return
        }

        offers = resolved
        currentOfferIndex = 0
        setUpPager()
    }

    /**
     * Picks whichever candidate product currently shows a genuine free-trial
     * pricing phase for this account (priceAmountMicros == 0 in the first
     * phase means Google itself determined this user is trial-eligible right
     * now), falling back to the plain base price if neither candidate does.
     */
    private fun resolveSubsOffer(
        candidates: List<ProductDetails>,
        badge: String,
        periodLabel: String,
        videoRawRes: Int
    ): ResolvedOffer? {
        for (pd in candidates) {
            val trialOffer = pd.subscriptionOfferDetails?.firstOrNull { offerDetail ->
                offerDetail.pricingPhases.pricingPhaseList.firstOrNull()?.priceAmountMicros == 0L
            }
            if (trialOffer != null) {
                val phases = trialOffer.pricingPhases.pricingPhaseList
                val basePhase = phases.getOrNull(1)
                return ResolvedOffer(
                    badge = badge,
                    isFirstMemberFraming = true,
                    primaryPriceText = getString(R.string.subscription_trial_free_month),
                    secondaryPriceText = basePhase?.let { getString(R.string.subscription_then_price_format, it.formattedPrice, periodLabel) },
                    isTrialEligible = true,
                    productDetails = pd,
                    offerToken = trialOffer.offerToken,
                    videoRawRes = videoRawRes
                )
            }
        }

        val fallback = candidates.firstOrNull() ?: return null
        val offer = fallback.subscriptionOfferDetails?.firstOrNull() ?: return null
        val phase = offer.pricingPhases.pricingPhaseList.firstOrNull() ?: return null
        return ResolvedOffer(
            badge = badge,
            isFirstMemberFraming = false,
            primaryPriceText = phase.formattedPrice,
            secondaryPriceText = null,
            isTrialEligible = false,
            productDetails = fallback,
            offerToken = offer.offerToken,
            videoRawRes = videoRawRes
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
            badge = getString(R.string.subscription_offer_badge_onetime),
            isFirstMemberFraming = false,
            primaryPriceText = offer.formattedPrice,
            secondaryPriceText = null,
            isTrialEligible = false,
            productDetails = productDetails,
            offerToken = null, // INAPP products don't use offer tokens.
            videoRawRes = R.raw.monthlynorec
        )
    }

    private fun setUpPager() {
        releasePlayers()

        offers.forEach { offer ->
            players.add(
                ExoPlayer.Builder(this).build().apply {
                    setMediaItem(MediaItem.fromUri("android.resource://$packageName/${offer.videoRawRes}"))
                    repeatMode = Player.REPEAT_MODE_OFF
                    prepare()
                }
            )
        }

        val pages = offers.map { offer ->
            SubscriptionOfferPage(
                badge = offer.badge,
                eyebrow = if (offer.isFirstMemberFraming) getString(R.string.subscription_offer_eyebrow_first_members) else "",
                primaryPriceText = offer.primaryPriceText,
                secondaryPriceText = offer.secondaryPriceText,
                videoRawRes = offer.videoRawRes
            )
        }

        binding.pager.adapter = SubscriptionOfferAdapter(pages) { position -> players[position] }
        binding.pager.setCurrentItem(currentOfferIndex, false)
        playPage(currentOfferIndex)
        updatePrimaryActionText()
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
        val offer = offers.getOrNull(currentOfferIndex) ?: return
        binding.btnPrimaryAction.text = if (offer.isTrialEligible) {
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
