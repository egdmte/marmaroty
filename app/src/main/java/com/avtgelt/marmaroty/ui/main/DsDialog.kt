package com.avtgelt.marmaroty.ui.main

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.avtgelt.marmaroty.R
import com.google.android.material.button.MaterialButton

/**
 * The app's dialog (user's design, 2026-10-29): a black card with a 1dp #383838 outline and
 * 20dp corners, a heading (18sp SemiBold) and body (18sp Regular; Haskoy has no Light) centred,
 * then full-width 48dp buttons 5dp apart: [Style.NORMAL] grey, [Style.DANGER] dark red with red
 * text, [Style.PRIMARY] white. The design's icon is a placeholder and isn't used. An optional
 * [content] view (e.g. [field]) goes between the text and the buttons.
 * Placement isn't in the design: the card floats 16dp above the bottom and from the sides, and
 * slides in and out with the sheet curves. Like AlertDialog it isn't kept across rotation.
 */
class DsDialog(private val context: Context) {

    enum class Style { NORMAL, DANGER, PRIMARY }

    private class Button(val text: CharSequence, val style: Style, val onClick: (() -> Unit)?)

    private var title: CharSequence? = null
    private var body: CharSequence? = null
    private var content: View? = null
    private val buttons = mutableListOf<Button>()
    private var cancelable = true

    fun title(@StringRes text: Int) = apply { title = context.getString(text) }
    fun title(text: CharSequence) = apply { title = text }
    fun body(@StringRes text: Int) = apply { body = context.getString(text) }
    fun body(text: CharSequence) = apply { body = text }
    fun content(view: View) = apply { content = view }
    fun cancelable(value: Boolean) = apply { cancelable = value }

    /** Buttons stack in the order added. [onClick] runs after the dialog closes; null just closes. */
    fun button(@StringRes text: Int, style: Style = Style.NORMAL, onClick: (() -> Unit)? = null) =
        button(context.getString(text), style, onClick)

    fun button(text: CharSequence, style: Style = Style.NORMAL, onClick: (() -> Unit)? = null) =
        apply { buttons += Button(text, style, onClick) }

    fun show(): Dialog {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        lateinit var card: LinearLayout
        var leaving = false

        val dialog = object : Dialog(context) {
            override fun dismiss() {
                val activity = context as? Activity
                if (leaving || !isShowing || activity?.isFinishing == true || !card.isLaidOut) {
                    if (isShowing) super.dismiss()
                    return
                }
                leaving = true
                card.animate().cancel()
                card.animate()
                    .translationY((card.height + dp(16)).toFloat())
                    .setDuration(context.resources.getInteger(R.integer.ds_motion_sheet_out).toLong())
                    .setInterpolator(AnimationUtils.loadInterpolator(context, R.interpolator.ds_sheet_out))
                    .withEndAction { if (isShowing) super.dismiss() }
                    .start()
            }
        }

        card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(R.drawable.bg_ds_dialog)
            setPadding(dp(20), dp(33), dp(20), dp(19))
            isClickable = true // taps on the card don't reach the outside-tap handler
        }
        title?.let { card.addView(text(it, R.font.haskoy_semibold, R.color.ds_text_primary)) }
        body?.let {
            card.addView(text(it, R.font.haskoy_regular, R.color.ds_text_primary), wrap().apply { topMargin = dp(10) })
        }
        content?.let {
            card.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(20)
            })
        }
        buttons.forEachIndexed { i, b ->
            card.addView(button(b) {
                dialog.dismiss()
                b.onClick?.invoke()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
                topMargin = if (i == 0) dp(32) else dp(5)
            })
        }

        val root = FrameLayout(context).apply {
            setOnClickListener { if (cancelable) dialog.cancel() }
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(dp(16), 0, dp(16), dp(16))
            })
        }
        dialog.setContentView(root)
        dialog.setCancelable(cancelable)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setDimAmount(0.6f)
            setWindowAnimations(R.style.Animation_Marmaroty_None)
            // Fields (edit name, password, e-mail) stay above the keyboard
            @Suppress("DEPRECATION")
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()

        // Slide in with the sheet curve, starting off screen so nothing flashes in place
        card.translationY = context.resources.displayMetrics.heightPixels.toFloat()
        card.post {
            card.translationY = (card.height + dp(16)).toFloat()
            card.animate()
                .translationY(0f)
                .setDuration(context.resources.getInteger(R.integer.ds_motion_sheet_in).toLong())
                .setInterpolator(AnimationUtils.loadInterpolator(context, R.interpolator.ds_sheet_in))
                .start()
        }
        return dialog
    }

    private fun text(value: CharSequence, font: Int, color: Int) = TextView(context).apply {
        text = value
        gravity = Gravity.CENTER
        typeface = ResourcesCompat.getFont(context, font)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTextColor(ContextCompat.getColor(context, color))
    }

    private fun wrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun button(b: Button, onClick: () -> Unit) = MaterialButton(context).apply {
        text = b.text
        isAllCaps = false
        letterSpacing = 0f
        insetTop = 0
        insetBottom = 0
        setPadding(0, 0, 0, 0)
        cornerRadius = (24 * context.resources.displayMetrics.density).toInt()
        elevation = 0f
        stateListAnimator = null
        typeface = ResourcesCompat.getFont(context, R.font.haskoy_semibold)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        val (bg, fg) = when (b.style) {
            Style.NORMAL -> R.color.ds_dialog_neutral to R.color.ds_text_primary
            Style.DANGER -> R.color.ds_dialog_danger to R.color.ds_dialog_danger_text
            Style.PRIMARY -> R.color.ds_button_primary to R.color.ds_on_button_primary
        }
        backgroundTintList = ContextCompat.getColorStateList(context, bg)
        setTextColor(ContextCompat.getColor(context, fg))
        setOnClickListener { onClick() }
    }

    companion object {
        /**
         * An error or a warning, as a dialog instead of a toast (user, 2026-11-01): "Bir sorun
         * oluştu" (or "Uyarı" when [warning]), the message, and "Tamam". With [onClose] it can't be
         * dismissed by tapping outside, so [onClose] always runs. Nothing shows once the screen is
         * going away (a toast would have; such callers keep their toast).
         */
        fun notice(context: Context, message: CharSequence, warning: Boolean = false, onClose: (() -> Unit)? = null) {
            val activity = context.findActivity()
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                onClose?.invoke()
                return
            }
            DsDialog(activity)
                .title(if (warning) R.string.dialog_warning_title else R.string.dialog_error_title)
                .body(message)
                .cancelable(onClose == null)
                .button(R.string.ok, Style.PRIMARY, onClose)
                .show()
        }

        fun notice(context: Context, @StringRes message: Int, warning: Boolean = false, onClose: (() -> Unit)? = null) =
            notice(context, context.getString(message), warning, onClose)

        private fun Context.findActivity(): Activity? {
            var current: Context? = this
            while (current is ContextWrapper) {
                if (current is Activity) return current
                current = current.baseContext
            }
            return null
        }

        /** A pill text field (the automation pickers' 44dp field) for [content]. */
        fun field(context: Context, @StringRes hint: Int, inputType: Int = InputType.TYPE_CLASS_TEXT, text: CharSequence? = null): EditText =
            EditText(context).apply {
                val density = context.resources.displayMetrics.density
                setBackgroundResource(R.drawable.bg_ds_input_pill)
                gravity = Gravity.CENTER
                setPadding((20 * density).toInt(), 0, (20 * density).toInt(), 0)
                minimumHeight = (44 * density).toInt()
                isSingleLine = true
                typeface = ResourcesCompat.getFont(context, R.font.haskoy_regular)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(ContextCompat.getColor(context, R.color.ds_text_secondary))
                setHintTextColor(ContextCompat.getColor(context, R.color.ds_text_placeholder))
                setHint(hint)
                this.inputType = inputType
                setText(text)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) setTextCursorDrawable(R.drawable.bg_ds_cursor)
            }
    }
}
