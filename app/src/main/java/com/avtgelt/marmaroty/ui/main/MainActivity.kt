package com.avtgelt.marmaroty.ui.main

import android.content.Intent
import android.os.Bundle
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.databinding.ActivityMainBinding

import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.data.BillingRepository
import kotlinx.coroutines.launch

class MainActivity : BaseActivity() {

    private lateinit var binding: ActivityMainBinding
    private val billingRepository by lazy { BillingRepository(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = androidx.databinding.DataBindingUtil.setContentView(this, R.layout.activity_main)

        val navHost = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as NavHostFragment
        val navController = navHost.navController

        binding.bottomNav.setupWithNavController(navController)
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

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Deep link handling: MainFragment kendi içinde handle eder
        val navHost = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as? NavHostFragment
        navHost?.navController?.handleDeepLink(intent)
    }
}