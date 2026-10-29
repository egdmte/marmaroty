package com.avtgelt.marmaroty.ui.main

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.avtgelt.marmaroty.R

/**
 * The user's list micro-interactions (2026-10-28), for lists rebuilt from scratch on every change
 * (automation editor steps, "Nereye?" stops).
 */
object ListMotion {

    /**
     * Delete: [removed] rows vanish and leave their gap; the rows below, then the [below] views
     * (e.g. the dashed "add" box), slide up into it with interpolator/ds_list_realign over 0.7s,
     * each 0.2s after the one above (top first). Nothing is rebuilt until they have arrived, so
     * every row moves inside the list's current bounds (a list rebuilt first had already shrunk
     * and the rows below its new end were not drawn: seen on the device). Then [onDone] rebuilds
     * the list, which ends up exactly where the rows stopped. Taps are off meanwhile.
     * [belowShift] overrides how far the [below] views move, for lists whose spacing changes too.
     * [stagger] (ms) replaces the 0.2s step (the trip panel's station list uses 0.1s); moves past
     * [staggerCap] start with the last capped one, so rows off screen add no delay.
     */
    fun removeRows(
        rows: List<View>,
        removed: Set<Int>,
        below: List<View>,
        belowShift: Int? = null,
        stagger: Long? = null,
        staggerCap: Int = Int.MAX_VALUE,
        onDone: () -> Unit
    ) {
        val context = rows.firstOrNull()?.context ?: return onDone()
        val resources = context.resources
        // How far everything after each removed row moves up
        fun space(r: Int): Int = when {
            r + 1 <= rows.lastIndex -> rows[r + 1].top - rows[r].top
            r > 0 -> rows[r].bottom - rows[r - 1].bottom
            else -> rows[r].bottom - (rows[r].parent as View).paddingTop
        }
        var shift = 0
        val moves = mutableListOf<Pair<View, Int>>()
        rows.forEachIndexed { i, row ->
            if (i in removed) {
                row.visibility = View.INVISIBLE
                shift += space(i)
            } else if (shift > 0) {
                moves += row to shift
            }
        }
        // [belowShift]: when the list's own spacing changes too (e.g. it hides once empty)
        val belowBy = belowShift ?: shift
        if (belowBy > 0) below.forEach { moves += it to belowBy }

        val interactive = (rows + below).filter { it.isEnabled }
        interactive.forEach { it.isEnabled = false }
        val interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.ds_list_realign)
        val duration = resources.getInteger(R.integer.ds_motion_list_realign).toLong()
        val step = stagger ?: resources.getInteger(R.integer.ds_motion_list_realign_stagger).toLong()
        moves.forEachIndexed { i, (view, dy) ->
            view.animate().translationY(-dy.toFloat()).setInterpolator(interpolator)
                .setDuration(duration).setStartDelay(minOf(i, staggerCap) * step).start()
        }
        val total = if (moves.isEmpty()) 0L else duration + step * minOf(moves.size - 1, staggerCap)
        rows.first().postDelayed({
            below.forEach { it.animate().cancel(); it.translationY = 0f }
            interactive.forEach { it.isEnabled = true }
            onDone()
        }, total)
    }

    /** Where each keyed row is seen before an add (a slide still running included). */
    fun snapshot(views: Map<Any, View>): Map<Any, Int> =
        views.filterValues { it.isLaidOut && it.visibility == View.VISIBLE }.mapValues { seenY(it.value) }

    /**
     * Add: after the rebuild, rows already there (same key in [before]) slide from where they were
     * and new keys come in, with interpolator/ds_item_add over 0.5s. Set before the first frame, so
     * nothing flashes at its new place.
     */
    fun playAdd(before: Map<Any, Int>, after: Map<Any, View>) {
        val anyView = after.values.firstOrNull() ?: return
        val context = anyView.context
        val resources = anyView.resources
        val observer = anyView.rootView.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                val interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.ds_item_add)
                val duration = resources.getInteger(R.integer.ds_motion_item_add).toLong()
                after.forEach { (key, view) ->
                    val oldY = before[key] ?: return@forEach
                    val dy = oldY - layoutY(view)
                    if (dy == 0) return@forEach
                    view.translationY = dy.toFloat()
                    view.animate().translationY(0f).setInterpolator(interpolator)
                        .setDuration(duration).setStartDelay(0).start()
                }
                // New rows: slide down a little into place while fading in
                val lift = 16 * resources.displayMetrics.density
                after.filterKeys { it !in before }.values.forEach { view ->
                    view.alpha = 0f
                    view.translationY = -lift
                    view.animate().alpha(1f).translationY(0f).setInterpolator(interpolator)
                        .setDuration(duration).setStartDelay(0).start()
                }
                return true
            }
        })
    }

    private fun seenY(view: View): Int {
        val location = IntArray(2)
        view.getLocationInWindow(location)
        return location[1]
    }

    /** The laid-out place, without a slide that may still be running on a kept view. */
    private fun layoutY(view: View): Int = seenY(view) - view.translationY.toInt()
}

/**
 * Chip jump in the sheets (station list, automation steps): scrolls [position] to the top with
 * interpolator/ds_chip_scroll over 0.5s (user spec). Rows off screen have unknown heights, so the
 * distance is estimated from the rows on screen and corrected with a short finishing scroll.
 */
fun RecyclerView.smoothScrollToTop(position: Int) {
    val manager = layoutManager as? LinearLayoutManager ?: return
    val interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.ds_chip_scroll)
    val duration = resources.getInteger(R.integer.ds_motion_chip_scroll)
    stopScroll()

    fun startOf(view: View): Int =
        manager.getDecoratedTop(view) - ((view.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0)

    val target = manager.findViewByPosition(position)
    if (target != null) {
        smoothScrollBy(0, startOf(target) - paddingTop, interpolator, duration)
        return
    }
    val first = manager.findFirstVisibleItemPosition()
    val firstView = manager.findViewByPosition(first) ?: run { manager.scrollToPositionWithOffset(position, 0); return }
    val heights = (0 until childCount).map { getChildAt(it) }.map {
        manager.getDecoratedMeasuredHeight(it) + ((it.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp -> lp.topMargin + lp.bottomMargin } ?: 0)
    }
    val average = heights.average().takeIf { !it.isNaN() } ?: return
    val estimate = ((position - first) * average).toInt() + startOf(firstView) - paddingTop
    smoothScrollBy(0, estimate, interpolator, duration)
    // Finish exactly on the row once it is on screen
    postDelayed({
        val landed = manager.findViewByPosition(position) ?: return@postDelayed
        val rest = startOf(landed) - paddingTop
        if (rest != 0) smoothScrollBy(0, rest, interpolator, 200)
    }, duration + 32L)
}
