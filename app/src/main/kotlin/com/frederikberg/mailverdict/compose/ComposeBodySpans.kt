package com.frederikberg.mailverdict.compose

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan

/**
 * Every span the composer draws with. They are presentation only: the body's formatting lives in
 * the editor's own text, and these are all removed and drawn again from it after each edit, so no
 * other span on the field is ever touched.
 */
sealed interface ComposeBodySpan

class BodyStyleSpan(
    style: Int,
) : StyleSpan(style),
    ComposeBodySpan

class BodyUnderlineSpan :
    UnderlineSpan(),
    ComposeBodySpan

class BodyStrikethroughSpan :
    StrikethroughSpan(),
    ComposeBodySpan

class BodyColorSpan(
    color: Int,
) : ForegroundColorSpan(color),
    ComposeBodySpan

class BodyBackgroundSpan(
    color: Int,
) : BackgroundColorSpan(color),
    ComposeBodySpan

class BodyMonospaceSpan :
    TypefaceSpan("monospace"),
    ComposeBodySpan

class BodySizeSpan(
    proportion: Float,
) : RelativeSizeSpan(proportion),
    ComposeBodySpan

/** An inline image; [contentId] names the bytes it was drawn from. */
class BodyImageSpan(
    drawable: Drawable,
    val contentId: String,
) : ImageSpan(drawable, ALIGN_BOTTOM),
    ComposeBodySpan

/**
 * A list item's or quote's indent, with what it draws in the margin: the list marker on the
 * paragraph's first line, or the quote bar down every line.
 */
class BodyBlockSpan(
    private val indent: Int,
    private val marker: String?,
    private val bar: Boolean,
    private val color: Int,
    private val barWidth: Float,
    private val gap: Float,
) : LeadingMarginSpan,
    ComposeBodySpan {
    override fun getLeadingMargin(first: Boolean): Int = indent

    override fun drawLeadingMargin(
        canvas: Canvas,
        paint: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout?,
    ) {
        val savedColor = paint.color
        val savedStyle = paint.style
        paint.color = color
        if (bar) {
            paint.style = Paint.Style.FILL
            val left = if (dir > 0) x.toFloat() else x - barWidth
            canvas.drawRect(left, top.toFloat(), left + barWidth, bottom.toFloat(), paint)
        }
        val opensParagraph = (text as? Spanned)?.getSpanStart(this) == start
        if (marker != null && opensParagraph) {
            val width = paint.measureText(marker)
            val markerX = if (dir > 0) x + indent - gap - width else x - indent + gap
            canvas.drawText(marker, markerX, baseline.toFloat(), paint)
        }
        paint.color = savedColor
        paint.style = savedStyle
    }
}
