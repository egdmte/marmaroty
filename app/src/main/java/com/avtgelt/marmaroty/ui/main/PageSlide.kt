package com.avtgelt.marmaroty.ui.main

import android.os.Bundle
import androidx.navigation.NavController
import androidx.navigation.NavOptions
import com.avtgelt.marmaroty.R

/**
 * Page switches slide sideways with the user's curve (anim/ds_page_*, interpolator
 * ds_page_slide = CSS cubic-bezier(.84, -0.01, 0, 1)). Pages are ordered like the nav
 * bar, so the new page comes in from the side of the tab that was tapped. "Nereye?"
 * sits just right of the main screen because it opens from it. Pages outside this
 * list (old emergency setup etc.) count as the home tab.
 */
private const val HOME_POSITION = 2f

private fun pagePosition(destinationId: Int?): Float = when (destinationId) {
    R.id.toolsFragment -> 0f
    R.id.gamesHubFragment -> 0.5f // opened from Tools → Oyunlar
    R.id.automationListFragment -> 1f
    R.id.automationNameFragment -> 1.5f // the name page opens from the list
    R.id.paywallFragment -> 1.6f // opens from the list's upsell
    R.id.mainFragment -> HOME_POSITION
    R.id.journeyPlanFragment -> 2.5f
    R.id.profileFragment -> 3f
    else -> HOME_POSITION
}

/**
 * Opens [destinationId] with the page slide; nothing happens if it is already shown.
 * With [popUpToInclusive] the back stack is cleared down to (and including) that page
 * first, e.g. the Home tab rebuilds the main screen instead of stacking another copy.
 * Back reverses the slide.
 */
fun NavController.slideTo(destinationId: Int, popUpToInclusive: Int? = null, args: Bundle? = null) {
    val current = currentDestination?.id
    if (current == destinationId) return
    val forward = pagePosition(destinationId) > pagePosition(current)
    val options = NavOptions.Builder().apply {
        if (forward) {
            setEnterAnim(R.anim.ds_page_enter_from_right)
            setExitAnim(R.anim.ds_page_exit_to_left)
            setPopEnterAnim(R.anim.ds_page_enter_from_left)
            setPopExitAnim(R.anim.ds_page_exit_to_right)
        } else {
            setEnterAnim(R.anim.ds_page_enter_from_left)
            setExitAnim(R.anim.ds_page_exit_to_right)
            setPopEnterAnim(R.anim.ds_page_enter_from_right)
            setPopExitAnim(R.anim.ds_page_exit_to_left)
        }
        if (popUpToInclusive != null) setPopUpTo(popUpToInclusive, inclusive = true)
    }.build()
    navigate(destinationId, args, options)
}
