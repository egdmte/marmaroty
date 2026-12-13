package com.avtgelt.marmaroty.util

import android.app.Activity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/**
 * targetSdk 35 (Android 15) enforces edge-to-edge for every screen in this
 * app - there is no theme flag left to opt out of it. Every layout was
 * designed assuming content starts below the status bar, so without this,
 * page titles render partially under or right against the status bar.
 *
 * Pads [this] view by the system bars' top inset plus [extraDp] of normal
 * breathing room. 24dp is the same cushion already used on the Home,
 * Profile and Tools tabs, so every screen in the app reserves the same
 * amount of top space and nothing jumps when navigating between them.
 */
fun View.applyTopSystemBarPadding(extraDp: Int = 24) {
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, windowInsets ->
        val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
        val density = resources.displayMetrics.density
        v.updatePadding(top = insets.top + (extraDp * density).toInt())
        WindowInsetsCompat.CONSUMED
    }
}

/**
 * Same as [View.applyTopSystemBarPadding], for a plain Activity that doesn't
 * expose its own root view id (setContentView(R.layout...) without
 * ViewBinding). android.R.id.content is the FrameLayout the platform itself
 * creates to hold whatever setContentView() sets, so padding it pushes down
 * every Activity's content uniformly regardless of how it was inflated.
 */
fun Activity.applyTopSystemBarPadding(extraDp: Int = 24) {
    findViewById<View>(android.R.id.content).applyTopSystemBarPadding(extraDp)
}
