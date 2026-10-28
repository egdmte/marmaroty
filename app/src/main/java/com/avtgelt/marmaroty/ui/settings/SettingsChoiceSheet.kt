package com.avtgelt.marmaroty.ui.settings


import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.ui.main.DsBottomSheet

/**
 * Settings "Arayüz dili" / "Arayüz yazı tipi" choice, in the automation picker-card frame (no
 * design of its own): handle at +15, 20sp title at +55, "label →" rows (14sp SemiBold, 30dp, like
 * the contacts card) from +100, 345dp tall. The current option is white, the others 70%.
 * Returns the picked value with setFragmentResult([REQUEST_KEY]).
 */
class SettingsChoiceSheet : DsBottomSheet() {

    companion object {
        const val REQUEST_KEY = "settings_choice"
        const val RESULT_KEY = "key"
        const val RESULT_VALUE = "value"
        const val TAG = "settings_choice"

        private const val ARG_TITLE = "title"
        private const val ARG_KEY = "key"
        private const val ARG_VALUES = "values"
        private const val ARG_LABELS = "labels"
        private const val ARG_CURRENT = "current"

        /** [options]: stored value to label. */
        fun newInstance(title: String, key: String, options: List<Pair<String, String>>, current: String?) =
            SettingsChoiceSheet().apply {
                arguments = bundleOf(
                    ARG_TITLE to title,
                    ARG_KEY to key,
                    ARG_VALUES to options.map { it.first }.toTypedArray(),
                    ARG_LABELS to options.map { it.second }.toTypedArray(),
                    ARG_CURRENT to current
                )
            }
    }

    private var picked = false

    /** The picker cards' 345dp, plus the nav bar part Material's padding doesn't already cover. */
    override fun sheetHeight(parentBottom: Int, screenHeight: Int, navInset: Int): Int {
        val padding = (view?.parent as? View)?.paddingBottom ?: 0
        return dp(345) + padding
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val args = requireArguments()
        val context = requireContext()
        val font = ResourcesCompat.getFont(context, R.font.haskoy_semibold)
        val white = ContextCompat.getColor(context, R.color.ds_text_primary)
        val root = FrameLayout(context).apply { setBackgroundResource(R.drawable.bg_ds_sheet) }

        root.addView(View(context).apply { setBackgroundResource(R.drawable.bg_ds_sheet_handle) },
            FrameLayout.LayoutParams(dp(75), dp(4), Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(15) })
        root.addView(TextView(context).apply {
            text = args.getString(ARG_TITLE)
            typeface = font
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(white)
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(55) })

        val values = args.getStringArray(ARG_VALUES).orEmpty()
        val labels = args.getStringArray(ARG_LABELS).orEmpty()
        val current = args.getString(ARG_CURRENT)
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        values.forEachIndexed { i, value ->
            rows.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                alpha = if (value == current || current == null) 1f else 0.7f
                addView(TextView(context).apply {
                    text = labels.getOrNull(i)
                    typeface = font
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(white)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(context).apply {
                    text = "→"
                    typeface = font
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(white)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
                setOnClickListener { pick(args.getString(ARG_KEY).orEmpty(), value) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)))
        }
        root.addView(rows, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(100); marginStart = dp(47); marginEnd = dp(65)
        })
        return root
    }

    private fun pick(key: String, value: String) {
        if (picked) return
        picked = true
        parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_KEY to key, RESULT_VALUE to value))
        dismiss()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
