package com.avtgelt.marmaroty.ui.automation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.R
import kotlin.math.abs

/**
 * One column of the automation wheels (user's cards "00:00:01", "ÖS 12:01" and "12 Şubat 2021"):
 * three rows, the middle one white and the others dimmed, snapping to a row. Time wheels: 64dp
 * rows, 60sp SemiBold (the design's 43dp digits); the date wheel: 60dp rows, 45sp (32dp digits),
 * #4C4C4C. [onChanged] gets the centred index.
 */
@SuppressLint("ViewConstructor")
class WheelColumn(
    context: Context,
    private val items: List<String>,
    initial: Int,
    /** Gravity.END keeps "8" next to its colon in a column sized for "12". */
    private val alignment: Int = Gravity.CENTER,
    /** Row height and text size: the time wheels (default) or the date wheel's smaller style. */
    val rowDp: Int = ROW_DP,
    val textSp: Float = TEXT_SP,
    dimColor: Int = R.color.ds_wheel_dim,
    private val onChanged: (Int) -> Unit
) : RecyclerView(context) {

    companion object {
        /** Time wheels (cards "00:00:01", "ÖS 12:01"): 64dp rows, 60sp, unselected #2F2F2F. */
        const val ROW_DP = 64
        const val TEXT_SP = 60f
    }

    private val rowPx = (rowDp * resources.displayMetrics.density).toInt()
    private val white = ContextCompat.getColor(context, R.color.ds_text_primary)
    private val dim = ContextCompat.getColor(context, dimColor)
    private val font = ResourcesCompat.getFont(context, R.font.haskoy_semibold)

    var selected = initial.coerceIn(0, items.lastIndex)
        private set

    /** Width of the widest item, so all columns line up. */
    val columnWidth: Int = run {
        val paint = Paint().apply {
            typeface = font
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSp, resources.displayMetrics)
        }
        // No extra padding: "00:00:01" is 232dp wide in the design
        kotlin.math.ceil(items.maxOf { paint.measureText(it) }).toInt()
    }

    init {
        layoutManager = LinearLayoutManager(context)
        overScrollMode = OVER_SCROLL_NEVER
        clipToPadding = false
        // One empty row's worth of padding above and below so the first/last item can sit in the middle
        setPadding(0, rowPx, 0, rowPx)
        adapter = Adapter()
        LinearSnapHelper().attachToRecyclerView(this)
        (layoutManager as LinearLayoutManager).scrollToPositionWithOffset(selected, 0)
        addOnScrollListener(object : OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = recolor()
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == SCROLL_STATE_IDLE) {
                    val centred = centredPosition()
                    if (centred != NO_POSITION && centred != selected) {
                        selected = centred
                        onChanged(centred)
                    }
                }
            }
        })
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> recolor() }
    }

    /**
     * The bottom sheet's drag only knows its first scrolling child, so a swipe on the second
     * or third column dragged the sheet instead (user report). Every column claims its touch.
     */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        return super.dispatchTouchEvent(ev)
    }

    /** Glyph centre of the middle row, measured from the column top (to line the wheel up). */
    fun middleGlyphCentre(): Float {
        val paint = Paint().apply {
            typeface = font
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSp, resources.displayMetrics)
        }
        val fm = paint.fontMetrics
        val baseline = rowPx + (rowPx - (fm.descent - fm.ascent)) / 2f - fm.ascent
        val bounds = android.graphics.Rect().also { paint.getTextBounds("0", 0, 1, it) }
        return baseline + bounds.exactCenterY()
    }

    private fun centredPosition(): Int {
        val middle = height / 2f
        var best = NO_POSITION
        var bestDistance = Float.MAX_VALUE
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val distance = abs((child.top + child.bottom) / 2f - middle)
            if (distance < bestDistance) {
                bestDistance = distance
                best = getChildAdapterPosition(child)
            }
        }
        return best
    }

    private fun recolor() {
        val middle = height / 2f
        for (i in 0 until childCount) {
            val child = getChildAt(i) as TextView
            val centred = abs((child.top + child.bottom) / 2f - middle) < rowPx / 2f
            child.setTextColor(if (centred) white else dim)
        }
    }

    private inner class Adapter : RecyclerView.Adapter<ViewHolder>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = TextView(context).apply {
                layoutParams = LayoutParams(columnWidth, rowPx)
                gravity = alignment or Gravity.CENTER_VERTICAL
                includeFontPadding = false
                typeface = font
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
                setTextColor(dim)
            }
            return object : ViewHolder(view) {}
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            (holder.itemView as TextView).text = items[position]
        }
    }
}
