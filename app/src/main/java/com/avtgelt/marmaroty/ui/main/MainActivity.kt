package com.avtgelt.marmaroty.ui.main

import android.content.Intent
import android.content.res.ColorStateList
import android.view.animation.AnimationUtils
import android.widget.ImageView
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.navigation.fragment.NavHostFragment
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.ActivityMainBinding

import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.data.automation.AutomationRepository
import com.avtgelt.marmaroty.data.OnboardingStore
import com.avtgelt.marmaroty.data.sync.CloudSync
import com.avtgelt.marmaroty.ui.onboarding.IntroActivity
import kotlinx.coroutines.launch

class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private val billingRepository by lazy { BillingRepository(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // First run: the intro (and its Privacy Policy / Terms acceptance) comes first.
        // IntroActivity starts MainActivity again once the user taps Continue.
        if (!OnboardingStore(this).isIntroCompleted) {
            startActivity(Intent(this, IntroActivity::class.java))
            finish()
            return
        }

        // Transparent bars with light icons, like the intro: the floating nav bar is
        // drawn by us and must not get Android's gray 3-button contrast scrim
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        binding = androidx.databinding.DataBindingUtil.setContentView(this, R.layout.activity_main)

        val navHost = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as NavHostFragment
        val navController = navHost.navController

        setupCustomBottomNav(navController)
        applyNavBarInsets()
    }

    /**
     * Figma (393x852): the nav icons' centre line is 34dp above the screen bottom and
     * 35dp below the bar's top edge; the "Seyahat başlat" button ends 11dp above the
     * bar. On Android the icons must also clear the system navigation bar, so the
     * centre line moves up to (inset + 18dp) when that is higher. The bar is drawn
     * 33dp taller than visible (translationY in XML) to hide its bottom corners.
     */
    private fun applyNavBarInsets() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { _, windowInsets ->
            val navInset = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val iconCentreFromBottom = maxOf(dp(34), navInset + dp(18))
            val visibleBarHeight = iconCentreFromBottom + dp(35)

            binding.bottomNavCard.updateLayoutParams<ConstraintLayout.LayoutParams> {
                height = visibleBarHeight + dp(33)
            }
            binding.navHostFragment.updateLayoutParams<ConstraintLayout.LayoutParams> {
                bottomMargin = visibleBarHeight + dp(11)
            }
            // Fragments still need the status bar inset for their own headers
            windowInsets
        }
    }

    private fun setupCustomBottomNav(navController: androidx.navigation.NavController) {
        // Tab switches slide toward the tapped tab (PageSlide.kt)
        binding.tabAuto.setOnClickListener {
            // The list once an automation exists, the name page before that
            val hasAutomations = AutomationRepository.getInstance(this).rules.value.isNotEmpty()
            navController.slideTo(if (hasAutomations) R.id.automationListFragment else R.id.automationNameFragment)
        }
        binding.tabHome.setOnClickListener {
            // Clears the stack down to a fresh main screen instead of stacking a second
            // copy (a plain popBackStack would slide in the direction of the page
            // under the current one, not toward Home)
            navController.slideTo(R.id.mainFragment, popUpToInclusive = R.id.mainFragment)
        }
        binding.tabProfile.setOnClickListener { navController.slideTo(R.id.profileFragment) }

        navController.addOnDestinationChangedListener { _, destination, _ ->
            updateBottomNavIcons(destination.id)
        }
    }

    /**
     * Figma draws every tab icon at white 44% (the profile picture at 61% opacity)
     * and has no selected style yet; the current tab is shown at full white / full
     * opacity until a design for it exists.
     */
    private fun updateBottomNavIcons(activeDestinationId: Int) {
        val normal = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.ds_nav_icon))
        val selected = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.ds_nav_icon_selected))

        val autoTab = activeDestinationId == R.id.automationNameFragment || activeDestinationId == R.id.automationListFragment ||
            activeDestinationId == R.id.paywallFragment
        tintTab(binding.ivTabAuto, if (autoTab) selected else normal)
        val homeTab = activeDestinationId == R.id.mainFragment || activeDestinationId == R.id.journeyPlanFragment
        tintTab(binding.ivTabHome, if (homeTab) selected else normal)
        val profileTab = activeDestinationId == R.id.profileFragment
        val profileAlpha = if (profileTab) 1f else 0.61f
        if (binding.ivTabProfile.alpha != profileAlpha) {
            binding.ivTabProfile.animate().alpha(profileAlpha)
                .setInterpolator(AnimationUtils.loadInterpolator(this, R.interpolator.ds_selection))
                .setDuration(resources.getInteger(R.integer.ds_motion_selection).toLong()).start()
        }
        selectTab(
            when {
                autoTab -> 0
                homeTab -> 1
                profileTab -> 2
                else -> -1 // pages outside the tabs (emergency setup): nothing selected
            }
        )
    }

    private var selectedTab = -2
    private var pillMotion: android.animation.Animator? = null

    /**
     * 2026-11-10 build: the selected tab shows its label next to the icon, on one pill that
     * slides and resizes from the old tab to the new one (ds_selection, 400 ms). The labels
     * change the tabs' sizes, so the pill's target is read after the next layout.
     */
    private fun selectTab(index: Int) {
        if (index == selectedTab) return
        val first = selectedTab == -2
        selectedTab = index
        val labels = listOf(binding.tvTabAuto, binding.tvTabHome, binding.tvTabProfile)
        val contents = listOf(binding.tabAutoContent, binding.tabHomeContent, binding.tabProfileContent)
        labels.forEachIndexed { i, label ->
            val show = i == index
            if (show && label.visibility != android.view.View.VISIBLE) {
                label.visibility = android.view.View.VISIBLE
                label.alpha = 0f
                label.animate().alpha(1f)
                    .setInterpolator(AnimationUtils.loadInterpolator(this, R.interpolator.ds_selection))
                    .setDuration(resources.getInteger(R.integer.ds_motion_selection).toLong()).start()
            } else if (!show) {
                label.animate().cancel()
                label.visibility = android.view.View.GONE
            }
        }
        // A third of the bar is too narrow for icon + label ("Ana sayfa" was cut to "Ana" on the
        // phone): the selected tab takes the width its content needs, the other two share the rest
        contents.forEachIndexed { i, content ->
            (content.parent as android.view.View).updateLayoutParams<android.widget.LinearLayout.LayoutParams> {
                width = if (i == index) android.widget.LinearLayout.LayoutParams.WRAP_CONTENT else 0
                weight = if (i == index) 0f else 1f
            }
        }
        val pill = binding.navPill
        pillMotion?.cancel()
        if (index < 0) {
            pill.visibility = android.view.View.INVISIBLE
            return
        }
        val target = contents[index]
        binding.bottomNavCard.requestLayout()
        binding.bottomNavCard.doOnPreDraw {
            // The content's left edge inside the bar: tab (in the row) + content (in the tab)
            val tab = target.parent as android.view.View
            val toX = (binding.bottomNavContainer.left + tab.left + target.left).toFloat()
            val toWidth = target.width
            val wasHidden = pill.visibility != android.view.View.VISIBLE
            pill.visibility = android.view.View.VISIBLE
            if (first || wasHidden || pill.width == 0) {
                pill.translationX = toX
                pill.updateLayoutParams { width = toWidth }
                return@doOnPreDraw
            }
            val fromX = pill.translationX
            val fromWidth = pill.width
            pillMotion = Motion.animator(pill, R.interpolator.ds_selection, R.integer.ds_motion_selection) { f ->
                pill.translationX = fromX + (toX - fromX) * f
                pill.updateLayoutParams { width = (fromWidth + (toWidth - fromWidth) * f).toInt().coerceAtLeast(1) }
            }.also { it.start() }
        }
    }

    /** Tab icon tint, changing on the selection curve (user spec 2026-10-29). */
    private fun tintTab(icon: ImageView, target: ColorStateList) {
        val from = ImageViewCompat.getImageTintList(icon)?.defaultColor ?: target.defaultColor
        Motion.animateColor(icon, from, target.defaultColor, R.interpolator.ds_selection, R.integer.ds_motion_selection) {
            ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(it))
        }
    }

    override fun onResume() {
        super.onResume()
        refreshSubscriptionStatus()
        CloudSync.requestSync(this)
    }

    private fun refreshSubscriptionStatus() {
        lifecycleScope.launch {
            // Periodic sync as recommended by spec
            billingRepository.getSubscriptionStatus()
            // Here we could update some global Pro state if we had one
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Deep link handling: MainFragment kendi içinde handle eder
        val navHost = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as? NavHostFragment
        navHost?.navController?.handleDeepLink(intent)
    }
}