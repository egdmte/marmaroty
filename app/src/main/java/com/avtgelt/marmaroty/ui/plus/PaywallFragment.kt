package com.avtgelt.marmaroty.ui.plus

import android.content.Intent
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.Toast
import com.avtgelt.marmaroty.ui.main.DsDialog
import com.avtgelt.marmaroty.ui.main.Motion
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.android.billingclient.api.ProductDetails
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.billing.BillingClientWrapper
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.databinding.FragmentPaywallBinding
import kotlinx.coroutines.launch

/**
 * Plus paywall (user's design, 2026-10-28). Monthly and yearly Play subscriptions; the one-time
 * product of the old SubscriptionActivity is no longer sold here (user decision). The monthly card
 * shows "1 ay ücretsiz, ardından …" and the "Yeni kullanıcı fırsatı!" pill only when Google offers
 * this account the free trial. Plus members get "Aboneliği yönet" (Google Play's subscription
 * page) instead of "Satın al". Purchases are acknowledged and linked to the Avar account by
 * BillingClientWrapper, as before.
 *
 * Lives in the Automations tab (nav graph) and in PaywallActivity ([ARG_STANDALONE]) for the old
 * screens that used to open SubscriptionActivity.
 */
class PaywallFragment : Fragment() {

    companion object {
        const val ARG_STANDALONE = "standalone"
        private const val REFUND_URL = "https://support.google.com/googleplay/answer/2479637"

        /** Access-granting backend states, as in the old SubscriptionActivity. */
        private val ACTIVE_STATES = setOf("SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD")

        fun args(standalone: Boolean) = bundleOf(ARG_STANDALONE to standalone)
    }

    private enum class Plan(val productId: String, val backendName: String) {
        MONTHLY("mart_plus_month", "aylik"),
        YEARLY("mart_plus_yearly", "yillik")
    }

    private class Offer(val details: ProductDetails, val offerToken: String, val price: String, val trial: Boolean)

    private var _binding: FragmentPaywallBinding? = null
    private val binding get() = _binding!!
    private lateinit var billing: BillingClientWrapper
    private lateinit var repository: BillingRepository
    private var offers: Map<Plan, Offer> = emptyMap()
    private var selected = Plan.MONTHLY
    /** The plan this account already has, or null for a free user. */
    private var currentPlan: Plan? = null
    private var restoring = false
    // What the cards and the button show, so only a change animates (render() runs for every price update)
    private var shownSelected: Plan? = null
    private var shownBuyEnabled: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        billing = BillingClientWrapper(requireContext())
        repository = BillingRepository(requireContext())
        currentPlan = Plan.entries.firstOrNull { it.backendName == repository.getLocalPlan() }
        currentPlan?.let { selected = it }
        billing.startConnection()
    }

    override fun onDestroy() {
        billing.endConnection()
        super.onDestroy()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPaywallBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (arguments?.getBoolean(ARG_STANDALONE) == true) applyStandaloneInsets()

        binding.tvFine.text = finePrint()
        binding.tvFine.movementMethod = LinkMovementMethod.getInstance()
        binding.tvFine.highlightColor = android.graphics.Color.TRANSPARENT
        binding.cardMonthly.setOnClickListener { select(Plan.MONTHLY) }
        binding.cardYearly.setOnClickListener { select(Plan.YEARLY) }
        binding.btnBuy.setOnClickListener { onBuy() }
        binding.tvRestore.setOnClickListener { restore() }
        // A new view starts in its final state; only later changes animate
        shownSelected = null
        shownBuyEnabled = null
        render()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { billing.productDetails.collect { offers = resolveOffers(it); render() } }
                launch {
                    billing.purchaseLinkEvents.collect { event ->
                        when (event) {
                            is BillingClientWrapper.PurchaseLinkEvent.Success -> onPurchased(event.plan)
                            is BillingClientWrapper.PurchaseLinkEvent.Error -> showLinkError(event.message)
                        }
                    }
                }
            }
        }
        refreshPlan()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // ---------------------------------------------------------------- offers

    private fun resolveOffers(products: List<ProductDetails>): Map<Plan, Offer> =
        Plan.entries.mapNotNull { plan ->
            val details = products.firstOrNull { it.productId == plan.productId } ?: return@mapNotNull null
            val all = details.subscriptionOfferDetails.orEmpty()
            // A first pricing phase at 0 means Google offers this account the free trial now
            val trial = all.firstOrNull { it.pricingPhases.pricingPhaseList.firstOrNull()?.priceAmountMicros == 0L }
            val offer = trial ?: all.firstOrNull { it.offerId == null } ?: all.firstOrNull() ?: return@mapNotNull null
            val paid = offer.pricingPhases.pricingPhaseList.firstOrNull { it.priceAmountMicros > 0 } ?: return@mapNotNull null
            plan to Offer(details, offer.offerToken, paid.formattedPrice, trial != null)
        }.toMap()

    // ---------------------------------------------------------------- rendering

    private fun select(plan: Plan) {
        selected = plan
        render()
    }

    private fun render() {
        val b = _binding ?: return
        val monthly = offers[Plan.MONTHLY]
        val yearly = offers[Plan.YEARLY]
        b.tvMonthlyPrice.text = when {
            monthly == null -> getString(R.string.subscription_price_loading)
            monthly.trial && currentPlan == null -> getString(R.string.plus_trial_then, monthly.price)
            else -> getString(R.string.plus_per_month, monthly.price)
        }
        b.tvYearlyPrice.text = yearly?.let { getString(R.string.plus_per_year, it.price) }
            ?: getString(R.string.subscription_price_loading)
        b.tvPill.isVisible = monthly?.trial == true && currentPlan == null

        // Unselected card: its text at 70% (user spec). Picking a plan cross-fades the cards and
        // their text on the selection curve (user spec 2026-10-29)
        val selectionChanged = shownSelected != null && shownSelected != selected
        for ((plan, card, texts) in listOf(
            Triple(Plan.MONTHLY, b.cardMonthly, listOf(b.tvMonthlyLabel, b.tvMonthlyPrice)),
            Triple(Plan.YEARLY, b.cardYearly, listOf(b.tvYearlyLabel, b.tvYearlyPrice))
        )) {
            val on = plan == selected
            card.isSelected = on
            val selectedLook = (card.background?.mutate() as? LayerDrawable)?.findDrawableByLayerId(R.id.plus_card_on)
            if (selectionChanged) {
                selectedLook?.let { look ->
                    val from = look.alpha
                    val to = if (on) 255 else 0
                    Motion.animator(card, R.interpolator.ds_selection, R.integer.ds_motion_selection) { f ->
                        look.alpha = (from + (to - from) * f).toInt().coerceIn(0, 255)
                    }.start()
                }
                texts.forEach { fade(it, if (on) 1f else 0.7f) }
            } else if (shownSelected == null) {
                selectedLook?.alpha = if (on) 255 else 0
                texts.forEach { it.alpha = if (on) 1f else 0.7f }
            }
            card.contentDescription = texts.joinToString(", ") { it.text } +
                if (plan == currentPlan) ", " + getString(R.string.plus_current) else ""
        }
        shownSelected = selected

        b.btnBuy.setText(if (currentPlan != null) R.string.plus_manage else R.string.plus_buy)
        b.btnBuy.isEnabled = currentPlan != null || offers[selected] != null
        val buyAlpha = if (b.btnBuy.isEnabled) 1f else 0.5f
        if (shownBuyEnabled == null) b.btnBuy.alpha = buyAlpha
        else if (shownBuyEnabled != b.btnBuy.isEnabled) fade(b.btnBuy, buyAlpha)
        shownBuyEnabled = b.btnBuy.isEnabled
    }

    private fun fade(view: View, alpha: Float) {
        view.animate().alpha(alpha)
            .setInterpolator(AnimationUtils.loadInterpolator(view.context, R.interpolator.ds_selection))
            .setDuration(resources.getInteger(R.integer.ds_motion_selection).toLong()).start()
    }

    /** The fine print with "Google İade Platformu" underlined and opening Google's refund help. */
    private fun finePrint(): CharSequence {
        val link = getString(R.string.plus_refund_link)
        val text = getString(R.string.plus_fine_print, link)
        val start = text.indexOf(link)
        return SpannableStringBuilder(text).apply {
            if (start >= 0) {
                val end = start + link.length
                setSpan(object : ClickableSpan() {
                    override fun onClick(widget: View) = openUrl(REFUND_URL)
                    override fun updateDrawState(ds: android.text.TextPaint) {
                        ds.color = ds.linkColor
                        ds.isUnderlineText = true
                    }
                }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    // ---------------------------------------------------------------- actions

    private fun onBuy() {
        val plan = currentPlan
        if (plan != null) {
            // Google Play's own page to change or cancel the subscription
            openUrl("https://play.google.com/store/account/subscriptions?sku=${plan.productId}&package=${requireContext().packageName}")
            return
        }
        val offer = offers[selected]
        if (offer == null) {
            DsDialog.notice(requireContext(), R.string.plus_store_unavailable)
            return
        }
        billing.launchPurchaseFlow(requireActivity(), offer.details, offer.offerToken)
    }

    private fun restore() {
        if (restoring) return
        restoring = true
        viewLifecycleOwner.lifecycleScope.launch {
            val result = billing.restorePurchases()
            val message = when (result) {
                is BillingClientWrapper.RestoreResult.Restored -> {
                    applyPlan(result.plan)
                    getString(R.string.plus_restored, planLabel(result.plan))
                }
                BillingClientWrapper.RestoreResult.NothingFound -> getString(R.string.plus_restore_none)
                is BillingClientWrapper.RestoreResult.Failed -> getString(R.string.plus_restore_error, result.message)
            }
            restoring = false
            // Restored: a toast; nothing found or failed: a dialog
            if (_binding == null) return@launch
            if (result is BillingClientWrapper.RestoreResult.Restored) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            } else {
                DsDialog.notice(requireContext(), message, warning = result is BillingClientWrapper.RestoreResult.NothingFound)
            }
        }
    }

    /** The cached plan is shown at once; the backend's answer replaces it when it arrives. */
    private fun refreshPlan() {
        viewLifecycleOwner.lifecycleScope.launch {
            val status = repository.getSubscriptionStatus()
            if (status is BillingRepository.BillingResult.Success) {
                applyPlan(if (status.state in ACTIVE_STATES) status.plan else "free")
            }
        }
    }

    private fun applyPlan(plan: String) {
        currentPlan = Plan.entries.firstOrNull { it.backendName == plan }
        currentPlan?.let { selected = it }
        render()
    }

    private fun onPurchased(plan: String) {
        applyPlan(plan)
        if (_binding == null) return
        DsDialog(requireContext())
            .title(R.string.subscription_confirm_title)
            .body(getString(R.string.subscription_confirm_message, planLabel(plan)))
            .button(R.string.ok, DsDialog.Style.PRIMARY)
            .show()
    }

    /** Google has the payment but the Avar account didn't get the plan yet: offer a retry. */
    private fun showLinkError(message: String) {
        if (_binding == null) return
        DsDialog(requireContext())
            .title(R.string.subscription_link_error_title)
            .body(getString(R.string.subscription_link_error_message, message))
            .button(R.string.cancel)
            .button(R.string.subscription_link_retry, DsDialog.Style.PRIMARY) { billing.retryLinkPurchase() }
            .show()
    }

    private fun planLabel(plan: String) = when (plan) {
        "aylik" -> getString(R.string.subscription_period_monthly)
        "yillik" -> getString(R.string.subscription_period_yearly)
        "tek_seferlik" -> getString(R.string.subscription_period_onetime)
        else -> plan
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: android.content.ActivityNotFoundException) {
            Toast.makeText(requireContext(), url, Toast.LENGTH_LONG).show()
        }
    }

    /** In PaywallActivity there is no nav bar card: the button keeps 16dp above the system nav bar. */
    private fun applyStandaloneInsets() {
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            binding.btnBuy.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = maxOf((16 * density).toInt(), bottom + (12 * density).toInt())
            }
            insets
        }
    }
}
