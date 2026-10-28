package com.avtgelt.marmaroty.ui.main

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.avtgelt.marmaroty.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * The redesign's bottom sheet (station sheet, automation step sheet): black with rounded top
 * corners, no dim (Figma shows the page unchanged behind it), its top edge at [topFraction]
 * of the whole screen, sliding in with interpolator/ds_sheet_in and out with ds_sheet_out
 * (the user's cubic-bezier curves) on every exit: dismiss(), back, a tap outside.
 */
abstract class DsBottomSheet : BottomSheetDialogFragment() {

    /** Where the sheet's top edge sits, as a fraction of the screen height (Figma y / 852). */
    protected open val topFraction: Float = 0.5f

    /**
     * The sheet's height in px; by default from [topFraction]. [parentBottom] is where the
     * sheet's bottom edge sits on screen, [navInset] the navigation bar height under it.
     */
    protected open fun sheetHeight(parentBottom: Int, screenHeight: Int, navInset: Int): Int =
        parentBottom - (screenHeight * topFraction).toInt()

    private var hasSlidIn = false
    private var leaving = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        object : BottomSheetDialog(requireContext(), theme) {
            // Back, a tap outside and a drag to the bottom all cancel the dialog
            override fun cancel() = slideOutThen { super.cancel() }
        }.apply {
            // The default window slide would run on top of ours. Set before show(),
            // which DialogFragment calls in onStart.
            window?.setWindowAnimations(R.style.Animation_Marmaroty_None)
        }

    /** The sheet slides out with its own curve before the dialog goes away. */
    override fun dismiss() = slideOutThen {
        if (!isAdded) return@slideOutThen
        if (isStateSaved) super.dismissAllowingStateLoss() else super.dismiss()
    }

    override fun onStart() {
        super.onStart()
        // The sheet is black down to the screen edge, so the dialog's nav bar area must be too
        dialog?.window?.apply {
            setDimAmount(0f)
            @Suppress("DEPRECATION")
            navigationBarColor = ContextCompat.getColor(requireContext(), R.color.ds_sheet)
        }
        val sheet = sheetView() ?: return
        // The Material container re-applies its surface colour as a tinted shape; a
        // transparent tint keeps only our rounded black background visible
        sheet.background = null
        ViewCompat.setBackgroundTintList(sheet, ColorStateList.valueOf(Color.TRANSPARENT))
        // Keep the sheet off screen until it slides in (only on the first show, not
        // every time the app comes back to the foreground)
        val slideIn = !hasSlidIn
        if (slideIn) sheet.translationY = resources.displayMetrics.heightPixels.toFloat()
        sheet.post {
            // Put the sheet's top edge at the Figma position measured on the whole screen
            val screenHeight = requireActivity().window.decorView.height
            val parent = sheet.parent as View
            val location = IntArray(2)
            parent.getLocationOnScreen(location)
            val parentBottom = location[1] + parent.height
            val navInset = ViewCompat.getRootWindowInsets(requireActivity().window.decorView)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            sheet.layoutParams = sheet.layoutParams.apply {
                height = sheetHeight(parentBottom, screenHeight, navInset)
            }
            BottomSheetBehavior.from(sheet).apply {
                skipCollapsed = true
                state = BottomSheetBehavior.STATE_EXPANDED
            }
            if (slideIn) {
                hasSlidIn = true
                sheet.translationY = sheet.layoutParams.height.toFloat()
                sheet.animate()
                    .translationY(0f)
                    .setDuration(resources.getInteger(R.integer.ds_motion_sheet_in).toLong())
                    .setInterpolator(AnimationUtils.loadInterpolator(requireContext(), R.interpolator.ds_sheet_in))
                    .start()
            }
        }
    }

    private fun sheetView(): FrameLayout? =
        dialog?.findViewById(com.google.android.material.R.id.design_bottom_sheet)

    private fun slideOutThen(done: () -> Unit) {
        if (leaving) return
        val sheet = sheetView()
        // Already off screen (dragged down) or never shown: nothing to animate
        if (sheet == null || !sheet.isLaidOut || BottomSheetBehavior.from(sheet).state == BottomSheetBehavior.STATE_HIDDEN) {
            done()
            return
        }
        leaving = true
        sheet.animate().cancel()
        sheet.animate()
            .translationY(sheet.height.toFloat())
            .setDuration(resources.getInteger(R.integer.ds_motion_sheet_out).toLong())
            .setInterpolator(AnimationUtils.loadInterpolator(requireContext(), R.interpolator.ds_sheet_out))
            .withEndAction(done)
            .start()
    }
}
