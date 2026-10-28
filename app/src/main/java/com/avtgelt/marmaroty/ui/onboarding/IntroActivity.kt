package com.avtgelt.marmaroty.ui.onboarding

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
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
 * when already logged in) -> [IntroCheckFragment] (device check) ->
 * [IntroUnavailableFragment] only if something is missing -> MainActivity.
 * If the app is closed after the terms, the next launch resumes after them.
 *
 * No fragment back stack: Back on the sync page returns to the welcome page; on the
 * other pages it leaves the app as usual (the intro resumes on the next launch).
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
                startDeviceCheck()
            }
        }

    private val backToWelcome = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            showPage(IntroWelcomeFragment(), back = true)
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

        onBackPressedDispatcher.addCallback(this, backToWelcome)
        supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
                backToWelcome.isEnabled = f is IntroSyncFragment
            }
        }, false)

        // On rotation/process restore the FragmentManager brings back the current page
        if (savedInstanceState == null) {
            val firstPage = when {
                !onboardingStore.hasAcceptedTerms -> IntroWelcomeFragment()
                isLoggedIn() -> IntroCheckFragment()
                else -> IntroSyncFragment()
            }
            supportFragmentManager.commit { replace(R.id.introContainer, firstPage) }
        }
    }

    /** Welcome page button: records the terms acceptance, then goes to the next page. */
    fun onTermsAccepted() {
        onboardingStore.acceptTerms()
        if (isLoggedIn()) {
            // Already linked to an Avar account (e.g. an existing user after an update)
            startDeviceCheck()
        } else {
            showPage(IntroSyncFragment())
        }
    }

    /** After the sync page ("Sonra" or a successful login). */
    fun startDeviceCheck() {
        showPage(IntroCheckFragment())
    }

    fun onDeviceCheckFinished(canDetectFalls: Boolean) {
        if (canDetectFalls) {
            finishIntro()
        } else {
            showPage(IntroUnavailableFragment())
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

    private fun isLoggedIn() = avarIdRepo.getSavedUser() != null

    private fun showPage(page: Fragment, back: Boolean = false) {
        // A page can finish its work (e.g. the device check) while we're stopped;
        // committing then would throw, and the page reruns its check when shown again
        if (supportFragmentManager.isStateSaved) return
        supportFragmentManager.commit {
            // The same page slide as the nav bar tabs; back (sync → welcome) slides the other way
            if (back) setCustomAnimations(R.anim.ds_page_enter_from_left, R.anim.ds_page_exit_to_right)
            else setCustomAnimations(R.anim.ds_page_enter_from_right, R.anim.ds_page_exit_to_left)
            replace(R.id.introContainer, page)
        }
    }
}
