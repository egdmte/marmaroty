package com.avtgelt.marmaroty.ui.main

import android.content.Intent
import android.os.Bundle
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.ActivityMainBinding

import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.data.BillingRepository
import com.avtgelt.marmaroty.data.OnboardingStore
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

        binding = androidx.databinding.DataBindingUtil.setContentView(this, R.layout.activity_main)

        val navHost = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as NavHostFragment
        val navController = navHost.navController

        setupCustomBottomNav(navController)

        // Handle navigation bar insets so the bottom navigation card sits cleanly
        // above the device's system gesture/button bar without squashing icons
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNavCard) { _, windowInsets ->
            val navBars = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars())
            binding.bottomNavCard.updatePadding(bottom = navBars.bottom)
            binding.navHostFragment.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                bottomMargin = (76 * resources.displayMetrics.density).toInt() + navBars.bottom
            }
            windowInsets
        }
    }

    private fun setupCustomBottomNav(navController: androidx.navigation.NavController) {
        binding.tabTools.setOnClickListener {
            if (navController.currentDestination?.id != R.id.toolsFragment) {
                navController.navigate(R.id.toolsFragment)
            }
        }
        binding.tabAuto.setOnClickListener {
            if (navController.currentDestination?.id != R.id.gamesHubFragment) {
                navController.navigate(R.id.gamesHubFragment)
            }
        }
        binding.tabHome.setOnClickListener {
            if (navController.currentDestination?.id != R.id.mainFragment) {
                navController.navigate(R.id.mainFragment)
            }
        }
        binding.tabProfile.setOnClickListener {
            if (navController.currentDestination?.id != R.id.profileFragment) {
                navController.navigate(R.id.profileFragment)
            }
        }

        navController.addOnDestinationChangedListener { _, destination, _ ->
            updateBottomNavIcons(destination.id)
        }
    }

    private fun updateBottomNavIcons(activeDestinationId: Int) {
        val activeAlpha = 1.0f
        val inactiveAlpha = 0.5f

        binding.ivTabTools.alpha = if (activeDestinationId == R.id.toolsFragment) activeAlpha else inactiveAlpha
        binding.ivTabAuto.alpha = if (activeDestinationId == R.id.gamesHubFragment) activeAlpha else inactiveAlpha
        binding.ivTabHome.alpha = if (activeDestinationId == R.id.mainFragment) activeAlpha else inactiveAlpha
        binding.ivTabProfile.alpha = if (activeDestinationId == R.id.profileFragment) activeAlpha else inactiveAlpha
    }

    override fun onResume() {
        super.onResume()
        refreshSubscriptionStatus()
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