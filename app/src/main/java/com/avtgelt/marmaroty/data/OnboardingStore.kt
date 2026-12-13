package com.avtgelt.marmaroty.data

import android.content.Context

/**
 * First-run state for the intro flow (ui/onboarding/IntroActivity).
 *
 * Kept in app_prefs like the rest of the app's settings, so it survives a
 * backup/restore and a reinstalled app doesn't ask again.
 */
class OnboardingStore(context: Context) {

    companion object {
        private const val PREF_NAME = "app_prefs"
        private const val KEY_INTRO_COMPLETED = "intro_completed"
        // When the user tapped the button under "you accept our Privacy Policy and Terms of Use"
        private const val KEY_TERMS_ACCEPTED_AT = "terms_accepted_at"
    }

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    val isIntroCompleted: Boolean get() = prefs.getBoolean(KEY_INTRO_COMPLETED, false)

    /** True once the welcome page's button was tapped; the intro then resumes after it. */
    val hasAcceptedTerms: Boolean get() = prefs.contains(KEY_TERMS_ACCEPTED_AT)

    fun acceptTerms() {
        prefs.edit().putLong(KEY_TERMS_ACCEPTED_AT, System.currentTimeMillis()).apply()
    }

    fun completeIntro() {
        prefs.edit().putBoolean(KEY_INTRO_COMPLETED, true).apply()
    }
}
