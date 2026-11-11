package com.avtgelt.marmaroty.ui.main

import android.animation.Animator
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.animation.doOnEnd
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
    // A tap on the cloud says it in words for a few seconds (user, 2026-11-11: the word
    // shown all the time, as in the 2026-11-10 build, took room for nothing).
    val syncArea = header.findViewById<View>(R.id.syncArea)
    val syncIcon = header.findViewById<ImageView>(R.id.ivHeaderSync)
    val syncText = header.findViewById<TextView>(R.id.tvHeaderSync)
    val fold = Runnable { syncText.foldSyncWord(open = false) }
    syncArea.setOnClickListener {
        syncText.removeCallbacks(fold)
        syncText.foldSyncWord(open = true)
        syncText.postDelayed(fold, SYNC_WORD_SHOWN_MS)
    }
    viewLifecycleOwner.lifecycle.addObserver(LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
            val on = CloudSync.isEnabled(requireContext())
            syncIcon.setImageResource(if (on) R.drawable.ic_cloud_synced else R.drawable.ic_cloud_unsynced)
            syncText.setText(if (on) R.string.header_sync_on else R.string.header_sync_off)
            syncArea.contentDescription = syncText.text
        } else if (event == Lifecycle.Event.ON_PAUSE) {
            // Coming back to the screen shows the plain cloud again
            syncText.removeCallbacks(fold)
            (syncText.getTag(R.id.tvHeaderSync) as? Animator)?.cancel()
            syncText.visibility = View.GONE
        }
    })
}

private const val SYNC_WORD_SHOWN_MS = 3000L

/** Slides the sync word out of (or back behind) the cloud: width, gap and fade on ds_selection. */
private fun TextView.foldSyncWord(open: Boolean) {
    // Read before cancelling: a cancelled fold runs its end action and hides the word
    val from = if (visibility == View.VISIBLE) alpha else 0f
    (getTag(R.id.tvHeaderSync) as? Animator)?.cancel()
    val gap = (12 * resources.displayMetrics.density).toInt()
    measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
    val fullWidth = measuredWidth
    val to = if (open) 1f else 0f
    if (from == to) return
    visibility = View.VISIBLE
    val motion = Motion.animator(this, R.interpolator.ds_selection, R.integer.ds_motion_selection) { f ->
        val shown = (from + (to - from) * f).coerceIn(0f, 1f)
        alpha = shown
        updateLayoutParams<ViewGroup.MarginLayoutParams> {
            width = (fullWidth * shown).toInt()
            marginStart = (gap * shown).toInt()
        }
    }
    motion.doOnEnd { if (!open && getTag(R.id.tvHeaderSync) === motion) visibility = View.GONE }
    setTag(R.id.tvHeaderSync, motion)
    motion.start()
}
