package com.avtgelt.marmaroty.ui.main

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.ui.settings.SettingsActivity

/**
 * Binds the shared home header (layout/view_home_header.xml, included as [header]).
 * Figma puts it 36dp from the top of the screen; it moves to 8dp below the status
 * bar when that is taller. The profile chip opens the Profile tab, the gear opens
 * Settings.
 */
fun Fragment.bindHomeHeader(root: View, header: View) {
    ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
        val statusTop = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()).top
        val density = resources.displayMetrics.density
        header.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = maxOf((36 * density).toInt(), statusTop + (8 * density).toInt())
        }
        windowInsets
    }

    header.findViewById<View>(R.id.pillProfileStatus).setOnClickListener {
        findNavController().navigate(R.id.profileFragment)
    }
    header.findViewById<View>(R.id.btnSettings).setOnClickListener {
        startActivity(Intent(requireContext(), SettingsActivity::class.java))
    }
}
