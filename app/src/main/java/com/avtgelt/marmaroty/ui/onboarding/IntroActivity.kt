package com.avtgelt.marmaroty.ui.onboarding

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.OnboardingStore
import com.avtgelt.marmaroty.databinding.ActivityIntroBinding
import com.avtgelt.marmaroty.ui.auth.WebLoginActivity
import com.avtgelt.marmaroty.ui.main.MainActivity

/**
 * First-run intro flow. MainActivity sends the user here until
 * [OnboardingStore.completeIntro] runs.
 *
 * Pages: [IntroWelcomeFragment] (terms) -> [IntroSyncFragment] (Avar account, skipped
 * when already logged in) -> MainActivity. If the app is closed on a later page, the
 * next launch resumes there instead of asking for the terms again.
 */
class IntroActivity : BaseActivity() {

    private lateinit var binding: ActivityIntroBinding
    private val onboardingStore by lazy { OnboardingStore(this) }
    private val avarIdRepo by lazy { AvarIdRepository(applicationContext) }

    // WebLoginActivity is the real Avar ID login (sign-up lives on the same web page).
    // RESULT_CANCELED just means the user backed out: stay on the sync page.
    private val avarLoginLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                finishIntro()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Fully transparent bars with light icons: the glows run to both screen edges in
        // the design. Without this, 3-button navigation gets a gray contrast scrim.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        binding = ActivityIntroBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // On rotation/process restore the FragmentManager brings back the current page
        if (savedInstanceState == null) {
            supportFragmentManager.commit {
                replace(
                    R.id.introContainer,
                    if (onboardingStore.hasAcceptedTerms) IntroSyncFragment() else IntroWelcomeFragment()
                )
            }
        }
    }

    /** Welcome page button: records the terms acceptance, then goes to the next page. */
    fun onTermsAccepted() {
        onboardingStore.acceptTerms()
        if (avarIdRepo.getSavedUser() != null) {
            // Already linked to an Avar account (e.g. an existing user after an update)
            finishIntro()
        } else {
            showPage(IntroSyncFragment())
        }
    }

    fun openAvarLogin() {
        avarLoginLauncher.launch(Intent(this, WebLoginActivity::class.java))
    }

    fun finishIntro() {
        onboardingStore.completeIntro()
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        finish()
    }

    private fun showPage(page: Fragment) {
        supportFragmentManager.commit {
            setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out, android.R.anim.fade_in, android.R.anim.fade_out)
            replace(R.id.introContainer, page)
            // Back from a later page returns to the previous one
            addToBackStack(null)
        }
    }
}
