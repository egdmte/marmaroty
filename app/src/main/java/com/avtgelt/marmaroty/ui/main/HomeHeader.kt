package com.avtgelt.marmaroty.ui.main

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.fragment.findNavController
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.data.sync.CloudSync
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
        findNavController().slideTo(R.id.profileFragment)
    }
    header.findViewById<View>(R.id.btnSettings).setOnClickListener {
        startActivity(Intent(requireContext(), SettingsActivity::class.java))
    }

    // The cloud shows whether device sync is on. Settings can turn it on or off while this
    // screen waits underneath, so it is read again on every resume.
    // Since 2026-11-10 a word says it too (user decision): the 14dp cloud alone was hard to read.
    val syncIcon = header.findViewById<ImageView>(R.id.ivHeaderSync)
    val syncText = header.findViewById<TextView>(R.id.tvHeaderSync)
    viewLifecycleOwner.lifecycle.addObserver(LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
            val on = CloudSync.isEnabled(requireContext())
            syncIcon.setImageResource(if (on) R.drawable.ic_cloud_synced else R.drawable.ic_cloud_unsynced)
            syncText.setText(if (on) R.string.header_sync_on else R.string.header_sync_off)
        }
    })
}
