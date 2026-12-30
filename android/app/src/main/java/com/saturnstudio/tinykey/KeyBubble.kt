package com.saturnstudio.tinykey

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

/** A speech bubble over the keyboard that points down at a key. The cross closes it. */
@SuppressLint("ViewConstructor")
class KeyBubble(context: Context, dark: Boolean, close: () -> Unit) : View(context) {
    var words = ""
        set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }

    /** Where the tail is, from the left edge. */
    var tail = 0f
        set(v) { if (field != v) { field = v; pivotX = v; invalidate() } }

    private val ink = if (dark) Theme.INK else Color.WHITE
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (dark) Color.WHITE else Theme.INK2
        setShadowLayer(dp(5), 0f, dp(2), 0x55000000)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        textSize = dp(14.5f)
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
    }
    private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.alpha(0.6)
        strokeWidth = dp(1.6f)
        strokeCap = Paint.Cap.ROUND
    }

    init {
        setOnClickListener { close() }
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }

    private var since = 0L

    /** There are keys behind it. */
    var overKeys = false

    /** Who types means the key behind: only the cross takes a touch from it, and not in the moment the bubble comes. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) =
        if (event.actionMasked == MotionEvent.ACTION_DOWN && (event.eventTime - since < 900 || overKeys && event.x < width - dp(42))) false
        else super.onTouchEvent(event)

    /** Grows out of its key. */
    fun appear() {
        visibility = VISIBLE
        since = SystemClock.uptimeMillis()
        alpha = 0f
        scaleX = 0.8f
        scaleY = 0.8f
        animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(250).setDuration(260).setInterpolator(OvershootInterpolator(1.4f))
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension((text.measureText(words) + dp(14 + 12 + 9 + 14) + 2 * dp(MARGIN)).toInt(), dp(38 + TAIL + MARGIN).toInt())

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { pivotY = h.toFloat() }

    override fun onDraw(c: Canvas) {
        val left = dp(MARGIN)
        val right = width - left
        val top = dp(MARGIN)
        val bottom = height - dp(TAIL)
        val r = dp(12)
        val at = tail.coerceIn(left + r + dp(8), right - r - dp(8))
        c.drawPath(Path().apply {
            addRoundRect(left, top, right, bottom, r, r, Path.Direction.CW)
            op(Path().apply { moveTo(at - dp(8), bottom - 1); lineTo(at, height.toFloat()); lineTo(at + dp(8), bottom - 1); close() }, Path.Op.UNION)
        }, fill)
        val y = (top + bottom) / 2
        c.drawText(words, left + dp(14), y - (text.ascent() + text.descent()) / 2, text)
        val x = right - dp(14 + 4.5f)
        val d = dp(4)
        c.drawLine(x - d, y - d, x + d, y + d, cross)
        c.drawLine(x - d, y + d, x + d, y - d, cross)
    }

    private companion object {
        const val TAIL = 8
        const val MARGIN = 4                     // for the shadow
    }
}
