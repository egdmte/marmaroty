package com.avtgelt.marmaroty.util

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import android.text.style.StyleSpan
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat

/**
 * Like android.text.style.TypefaceSpan(Typeface), which needs API 28 (minSdk is 24).
 * Applies a real font file instead of letting Android fake-bold the regular weight.
 */
class FontSpan(private val typeface: Typeface) : MetricAffectingSpan() {
    override fun updateDrawState(paint: TextPaint) = apply(paint)
    override fun updateMeasureState(paint: TextPaint) = apply(paint)

    private fun apply(paint: Paint) {
        paint.typeface = typeface
    }
}

/**
 * Loads a string resource that marks words with <b>...</b> and swaps each bold
 * span for [boldFont] (e.g. Haskoy SemiBold), so translators keep control of
 * which words are emphasized and the design's exact weight is used.
 */
fun Context.textWithBoldFont(@StringRes resId: Int, @FontRes boldFont: Int): CharSequence {
    val source = getText(resId)
    if (source !is Spanned) return source
    val typeface = ResourcesCompat.getFont(this, boldFont) ?: return source

    val result = SpannableStringBuilder(source)
    result.getSpans(0, result.length, StyleSpan::class.java)
        .filter { it.style == Typeface.BOLD }
        .forEach { span ->
            val start = result.getSpanStart(span)
            val end = result.getSpanEnd(span)
            result.removeSpan(span)
            result.setSpan(FontSpan(typeface), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    return result
}
