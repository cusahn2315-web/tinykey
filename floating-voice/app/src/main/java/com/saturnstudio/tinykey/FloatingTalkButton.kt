package com.saturnstudio.tinykey

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.PI
import kotlin.math.sin

/**
 * The floating "누르고 말하기" capsule: tinykey's mint-to-cyan pill, 114x99 dp in 0.1.2 (1.3× the
 * 88x76 dp of 0.1.1), so it is easier to hit and read above or on the Samsung keyboard. Every glyph size below is
 * multiplied by [OverlayPlacement.SCALE] to stay in proportion. Only the mic glyph at rest; red with a pulsing
 * dot while listening; three moving dots while recognizing; a check when inserted.
 * Touch handling (press vs. drag) is done by FloatingVoiceService; this view only draws.
 */
class FloatingTalkButton(context: Context) : View(context) {
    /** Service takes every touch. Returning true stops this view's own handling. */
    var onGesture: (MotionEvent) -> Boolean = { false }

    var state = Talk.State()
        set(v) {
            if (field == v) return
            val changed = field.phase != v.phase
            field = v
            if (changed) { describe(); squeeze() }
            invalidate()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private var signal: Shader? = null
    private var listen: Shader? = null
    private var shown = 0.0

    init {
        isClickable = true
        describe()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (onGesture(e)) return true
        if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Button"
    }

    private fun describe() {
        contentDescription = when (state.phase) {
            Talk.Phase.IDLE -> "누르고 말하기"
            Talk.Phase.STARTING -> "마이크 켜는 중"
            Talk.Phase.LISTENING -> "듣는 중"
            Talk.Phase.PROCESSING -> "받아쓰는 중"
            Talk.Phase.DONE -> "입력했어요"
        }
    }

    private fun squeeze() {
        val s = if (state.phase == Talk.Phase.LISTENING || state.phase == Talk.Phase.STARTING) 0.94f else 1f
        animate().scaleX(s).scaleY(s).setDuration(140).start()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        signal = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Theme.MINT, Theme.CYAN, Shader.TileMode.CLAMP)
        listen = LinearGradient(0f, 0f, w.toFloat(), 0f, Theme.LISTEN, Theme.LISTEN_END, Shader.TileMode.CLAMP)
        box.set(0f, 0f, w.toFloat(), h.toFloat())
    }

    override fun onDraw(c: Canvas) {
        val listening = state.phase == Talk.Phase.LISTENING
        fill.shader = if (listening) listen else signal
        val glow = if (listening) Theme.LISTEN.alpha(0.55) else Theme.MINT.alpha(0.24)
        val k = OverlayPlacement.SCALE
        fill.setShadowLayer(dp(if (listening) (10 + 6 * shown) * k else 5 * k), 0f, dp(if (listening) 0 else 2 * k), glow)
        val r = height / 2f
        c.drawRoundRect(box, r, r, fill)
        when (state.phase) {
            Talk.Phase.IDLE -> icon(c, R.drawable.ic_mic, Theme.INK, 1f)
            Talk.Phase.STARTING -> icon(c, R.drawable.ic_mic, Theme.INK, 0.55f)
            Talk.Phase.LISTENING -> pulse(c)
            Talk.Phase.PROCESSING -> dots(c)
            Talk.Phase.DONE -> icon(c, R.drawable.ic_check, Theme.INK, 1f)
        }
        if (listening || state.phase == Talk.Phase.PROCESSING) postInvalidateOnAnimation() else shown = 0.0
    }

    private fun icon(c: Canvas, res: Int, tint: Int, alpha: Float) {
        val s = dp(30 * OverlayPlacement.SCALE)
        val left = (width - s) / 2f
        val top = (height - s) / 2f
        context.getDrawable(res)?.mutate()?.apply {
            setTint(tint.alpha(alpha.toDouble()))
            setBounds(left.toInt(), top.toInt(), (left + s).toInt(), (top + s).toInt())
            draw(c)
        }
    }

    /** Listening: a white dot (●) breathing on the red capsule; louder speech makes it a little bigger. */
    private fun pulse(c: Canvas) {
        shown += (state.level - shown) * 0.45
        val t = SystemClock.uptimeMillis() / 1000.0
        val breath = 0.5 + 0.5 * sin(t * 2 * PI / 0.9)
        val level = (0.35 + 0.65 * shown).coerceIn(0.35, 1.0)
        val r = dp((5.8 + 3.4 * breath * level) * OverlayPlacement.SCALE)
        val cx = width / 2f
        val cy = height / 2f
        ink.color = 0x33FFFFFF
        c.drawCircle(cx, cy, r * 2.05f, ink)
        ink.color = Color.WHITE
        c.drawCircle(cx, cy, r, ink)
    }

    /** Recognizing: three dots brightening in turn (…). */
    private fun dots(c: Canvas) {
        val t = SystemClock.uptimeMillis() / 300.0
        val r = dp(3.0 * OverlayPlacement.SCALE)
        val gap = dp(10.0 * OverlayPlacement.SCALE)
        val cx = width / 2f
        val cy = height / 2f
        ink.color = Theme.INK
        for (i in 0..2) {
            val phase = ((t - i * 0.45) % 2.4 + 2.4) % 2.4
            val a = if (phase < 0.6) 1.0 - 0.65 * (phase / 0.6) else 0.35
            ink.alpha = (255 * a).toInt()
            c.drawCircle(cx + (i - 1) * gap, cy, r, ink)
        }
        ink.alpha = 255
    }

    private fun dp(v: Number) = v.toFloat() * resources.displayMetrics.density
}
