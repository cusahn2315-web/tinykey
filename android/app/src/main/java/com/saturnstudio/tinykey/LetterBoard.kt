package com.saturnstudio.tinykey

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import kotlin.math.abs
import kotlin.math.hypot

/** A key that types a letter: a 두벌식·English letter key, or a 천지인 consonant or vowel key. */
private val Key.isLetter: Boolean get() = this is Key.Char || this is Key.Consonant || this is Key.Vowel

/** 삼성 천지인 자판의 작은 숫자(1~9, 0). 키 오른쪽 위에 보이고, 길게 누르면 그 숫자가 들어간다. */
private val CJ_DIGITS: Map<Key, Char> = mapOf(
    Key.Vowel(Cheonjiin.Stroke.I) to '1', Key.Vowel(Cheonjiin.Stroke.DOT) to '2', Key.Vowel(Cheonjiin.Stroke.EU) to '3',
    Key.Consonant(Cheonjiin.Consonant.G) to '4', Key.Consonant(Cheonjiin.Consonant.N) to '5', Key.Consonant(Cheonjiin.Consonant.D) to '6',
    Key.Consonant(Cheonjiin.Consonant.B) to '7', Key.Consonant(Cheonjiin.Consonant.S) to '8', Key.Consonant(Cheonjiin.Consonant.J) to '9',
    Key.Consonant(Cheonjiin.Consonant.O) to '0',
)
private val Key.cjDigit: Char? get() = CJ_DIGITS[this]

// 삼성 키보드(One UI) 천지인 자판의 어두운 색: 검은 바탕, 글자 키는 밝은 회색, 기능 키는 짙은 회색.
private const val CJ_KEY = 0xFF3A3A3C.toInt()
private const val CJ_KEY_DOWN = 0xFF5C5C60.toInt()
private const val CJ_SPECIAL = 0xFF171719.toInt()
private const val CJ_SPECIAL_DOWN = 0xFF333337.toInt()
private const val CJ_DIGIT = 0xFF9C9CA0.toInt()
const val CJ_BOARD = 0xFF000000.toInt()

/**
 * Draws all letter keys and follows every finger, so that two thumbs can overlap. A letter counts when the finger lifts
 * or the next one lands; until then it can slide to another key. Everything is measured in dp.
 */
class LetterBoard(context: Context) : View(context) {
    data class Look(
        val page: KeyLayout.Page = KeyLayout.Page.LETTERS,
        val hangul: Boolean = true,
        val shift: Typer.Shift = Typer.Shift.OFF,
        val returnLabel: String? = null,
        val dark: Boolean = true,
        val secret: Boolean = false,             // a password: no enlarged letters
        val target: Char? = null,                // practice: the key to hit
        val cheonjiin: Boolean = false,          // 천지인 10키 자판 (한글일 때)
    )

    /** The key, and for a letter where in it the finger landed (key sizes from its middle; null after sliding). */
    var onKey: (Key, Pt?) -> Unit = { _, _ -> }
    var onCursor: (Int) -> Unit = {}
    /** For another keyboard. [switched]: the language has just changed, because the finger came down. */
    var onHangulHeld: (switched: Boolean) -> Unit = {}
    var look = Look()
        set(v) { if (field != v) { field = v; relayout() } }

    /** The keys stay as they are, and nobody hears where in a key the finger landed. */
    var plain = false

    private class Press(val finger: Int, var key: Key, val start: Pt, var x: Double, var slid: Boolean = false) {
        var fired = false          // 길게 눌러 숫자가 이미 들어갔다
        var hold: Runnable? = null // 이 손가락에 걸린 예약 (길게 누르기·지우기 반복·스페이스 커서). 손을 떼면 취소한다
    }

    /** 지금 화면이 한글 천지인 글자 자판인지 (숫자·기호 쪽과 영문은 기존 자판). */
    private val tenKeys get() = look.cheonjiin && look.hangul && look.page == KeyLayout.Page.LETTERS

    private val presses = mutableListOf<Press>()
    private var layout = KeyLayout(KeyLayout.Page.LETTERS, 390.0, 208.0)
    private var faces = mapOf<Key, Path>()
    private var offsets = mapOf<Char, Pt>()
    private var goal = mapOf<Char, Pt>()
    private var animator: ValueAnimator? = null
    private var cursorX: Double? = null          // the space bar moves the cursor
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val medium = Typeface.create(Typeface.DEFAULT, 500, false)
    private val icons = mutableMapOf<Int, android.graphics.drawable.Drawable?>()
    private val spoken = Spoken()

    init { ViewCompat.setAccessibilityDelegate(this, spoken) }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = relayout()

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        forget()
        animator?.cancel()
    }

    /** Moves the keys to where the hand expects them, visibly when they are already on screen. */
    fun fit(to: Map<Char, Pt>) {
        if (to == goal) return
        goal = to
        animator?.cancel()
        if (!isShown || width == 0) { offsets = to; relayout(); return }
        val from = offsets
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 600
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener { a ->
                val t = (a.animatedValue as Float).toDouble()
                offsets = (from.keys + to.keys).associateWith { key ->
                    val p = from[key] ?: Pt()
                    val q = to[key] ?: Pt()
                    Pt(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t)
                }
                relayout()
            }
            start()
        }
    }

    private fun relayout() {
        if (width == 0 || height == 0) return
        val tenKeys = look.cheonjiin && look.hangul && look.page == KeyLayout.Page.LETTERS
        // 천지인 키는 손에 맞춰 옮기지 않는다: 세 칸을 꽉 채워야 손가락이 헷갈리지 않는다.
        layout = KeyLayout(look.page, width / density.toDouble(), height / density.toDouble(), if (plain || tenKeys) emptyMap() else offsets, tenKeys)
        faces = layout.rows.flatten().associate { it.key to rounded(it.corners, if (tenKeys) 6.0 else 8.5) }
        spoken.invalidateRoot()
        invalidate()
    }

    /** Where a key is drawn, in pixels. */
    fun place(key: Key, into: Rect) {
        val c = layout.cell(key)?.corners ?: return
        into.set(dp(c.minOf { it.x }).toInt(), dp(c.minOf { it.y }).toInt(), dp(c.maxOf { it.x }).toInt(), dp(c.maxOf { it.y }).toInt())
    }

    // touches

    @SuppressLint("ClickableViewAccessibility")          // TalkBack goes through Spoken
    override fun onTouchEvent(e: MotionEvent): Boolean {
        fun at(i: Int) = Pt(e.getX(i) / density.toDouble(), e.getY(i) / density.toDouble())
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> down(e.getPointerId(e.actionIndex), at(e.actionIndex))
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) moved(e.getPointerId(i), at(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex), at(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> forget()
        }
        invalidate()
        return true
    }

    private fun down(finger: Int, p: Pt) {
        val cell = layout.cell(p)
        val goal = look.target?.let { layout.cell(Key.Char(it)) }
        if (goal != null) {
            val d = layout.distance(p, goal)
            if (abs(d.x) < 1.2 && abs(d.y) < 0.9) onKey(goal.key, d) else onKey(cell.key, null)
            return
        }
        settle()                                         // the next finger is down: earlier letters are final
        val press = Press(finger, cell.key, p, p.x)
        presses += press
        when (cell.key) {
            is Key.Delete -> {
                onKey(cell.key, null)
                // 지우기 반복은 이 손가락의 예약으로 돈다: 다른 손가락이 스페이스·한영 예약을 지우지 않게.
                val again = object : Runnable {
                    override fun run() { if (press in presses) { onKey(Key.Delete, null); postDelayed(this, 60) } }
                }
                press.hold = again
                postDelayed(again, 400)
            }
            is Key.Space -> {
                val cursor = Runnable { if (press in presses) { cursorX = press.x; invalidate() } }
                press.hold = cursor
                postDelayed(cursor, 350)
            }
            is Key.Hangul -> {
                if (tenKeys) {
                    // 천지인: 손을 뗄 때 언어를 바꾼다. 꾹 누르면 언어는 그대로 두고 키보드 선택기만 연다 (switched = false).
                    val hold = Runnable {
                        if (presses.remove(press)) { press.fired = true; onHangulHeld(false); invalidate() }
                    }
                    press.hold = hold
                    postDelayed(hold, 500)
                } else {
                    onKey(cell.key, null)
                    val hold = Runnable { if (presses.remove(press)) { onHangulHeld(true); invalidate() } }
                    press.hold = hold
                    postDelayed(hold, 500)
                }
            }
            is Key.Shift -> onKey(cell.key, null)
            // 천지인은 스치기만 해도 숫자판으로 튕기지 않게 손을 뗄 때(up) 바꾼다.
            is Key.Page -> if (!tenKeys) onKey(cell.key, null)
            is Key.Char, is Key.Consonant, is Key.Vowel, is Key.Enter, is Key.Punct, is Key.Hanja -> {      // when the finger lifts
                // 천지인 키를 길게 누르면 오른쪽 위에 적힌 숫자가 들어간다.
                val digit = if (tenKeys) cell.key.cjDigit else null
                if (digit != null) {
                    val hold = Runnable {
                        if (press in presses && !press.slid) {
                            press.fired = true
                            onKey(Key.Char(digit), null)
                            invalidate()
                        }
                    }
                    press.hold = hold
                    postDelayed(hold, 500)
                }
            }
        }
    }

    private fun moved(finger: Int, p: Pt) {
        val press = presses.firstOrNull { it.finger == finger } ?: return
        press.x = p.x
        val x = cursorX
        if (x != null && press.key == Key.Space) {
            val steps = ((p.x - x) / 9).toInt()
            if (steps != 0) { cursorX = x + steps * 9; onCursor(steps) }
        } else if (tenKeys) {
            // 천지인 4×4 칸은 한 칸이 약 87×63dp로 넓다. 엄지가 칸 안에서 조금 움직여도 처음 누른 키를 그대로 유지한다
            // (키 간 슬라이드 전환 없음). 숫자 길게 누르기만 칸 크기의 0.6배 넘게 벗어나면 취소한다.
            // 예전에는 unitWidth(≈39dp)의 45%(≈17dp)만 움직여도 옆 키로 튀어 오타와 롱프레스 취소가 났다.
            if (!press.slid && press.hold != null && press.key.cjDigit != null) {
                val cell = layout.cell(press.key) ?: return
                if (layout.wandered(press.start, p, cell)) {
                    press.slid = true
                    press.hold?.let(::removeCallbacks); press.hold = null
                }
            }
        } else if (press.key.isLetter && hypot(p.x - press.start.x, p.y - press.start.y) > layout.unitWidth * 0.45) {
            val key = layout.cell(p).key
            if (key.isLetter && key != press.key) {
                press.key = key; press.slid = true
                press.hold?.let(::removeCallbacks); press.hold = null
            }
        }
    }

    private fun up(finger: Int, p: Pt) {
        val press = presses.firstOrNull { it.finger == finger } ?: return
        presses -= press
        press.hold?.let(::removeCallbacks); press.hold = null
        val onSame = layout.cell(p).key == press.key
        when (press.key) {
            is Key.Char, is Key.Consonant, is Key.Vowel -> if (!press.fired) send(press)
            is Key.Punct, is Key.Hanja -> if (!tenKeys || onSame) onKey(press.key, null)
            is Key.Space -> { if (cursorX == null) onKey(Key.Space, null); cursorX = null }
            is Key.Delete -> {}                      // 누를 때 이미 동작했고, 반복은 예약을 취소해 멈춘다
            is Key.Hangul -> if (tenKeys && !press.fired && onSame) onKey(press.key, null)
            is Key.Page -> if (tenKeys && onSame) onKey(press.key, null)
            is Key.Enter -> if (onSame) onKey(press.key, null)
            else -> {}
        }
    }

    private fun settle() {
        val letters = presses.filter { it.key.isLetter }
        presses -= letters.toSet()
        letters.forEach {
            it.hold?.let(::removeCallbacks); it.hold = null
            if (!it.fired) send(it)                  // 길게 눌러 숫자가 이미 들어간 키는 다시 보내지 않는다
        }
    }

    private fun send(press: Press) {
        val cell = layout.cell(press.key) ?: return
        onKey(press.key, if (press.slid || plain) null else layout.distance(press.start, cell))
    }

    private fun forget() {
        presses.forEach { it.hold?.let(::removeCallbacks); it.hold = null }
        presses.clear()
        cursorX = null
    }

    // drawing

    private fun title(key: Key): String? = when (key) {
        is Key.Char -> when {
            look.page != KeyLayout.Page.LETTERS -> key.c.toString()
            look.hangul -> Hangul.jamo(key.c, look.shift != Typer.Shift.OFF).toString()
            else -> if (look.shift == Typer.Shift.OFF) key.c.toString() else key.c.uppercase()
        }
        is Key.Consonant -> key.key.label
        is Key.Vowel -> key.stroke.c.toString()
        is Key.Page -> when (key.page) {
            KeyLayout.Page.LETTERS -> if (look.hangul) "가나다" else "ABC"
            KeyLayout.Page.NUMBERS -> if (tenKeys) "!#1" else "123"
            KeyLayout.Page.SYMBOLS -> "#+="
        }
        is Key.Hangul -> "한/영"
        is Key.Space -> if (look.hangul) "스페이스" else "space"
        is Key.Enter -> look.returnLabel
        is Key.Punct -> ".,?!"
        is Key.Hanja -> "한자"
        else -> null
    }

    private fun icon(key: Key) = when (key) {
        is Key.Shift -> when (look.shift) {
            Typer.Shift.OFF -> R.drawable.ic_shift
            Typer.Shift.ON -> R.drawable.ic_shift_on
            Typer.Shift.LOCK -> R.drawable.ic_shift_lock
        }
        is Key.Delete -> R.drawable.ic_backspace
        else -> R.drawable.ic_return
    }

    override fun onDraw(c: Canvas) {
        val palette = Palette.of(look.dark)
        val cj = tenKeys
        val s = (layout.unitHeight / 62.0).toFloat()      // 화면 너비 384dp에서 천지인 줄 높이 62dp가 1
        c.save()
        c.scale(density, density)
        for (cell in layout.rows.flatten()) {
            val key = cell.key
            val down = presses.any { it.key == key }
            var fill: Int
            var ink = palette.label
            if (cj) {
                // 삼성 천지인: 글자 키는 밝은 회색, 기능 키는 짙은 회색, 글자는 흰색. (낮 모드에서는 tinykey 색 그대로)
                fill = when {
                    key is Key.Consonant || key is Key.Vowel -> if (look.dark) (if (down) CJ_KEY_DOWN else CJ_KEY) else (if (down) palette.special else palette.key)
                    key is Key.Enter && look.returnLabel != null -> if (down) Theme.BLUE.alpha(0.7) else Theme.BLUE
                    else -> if (look.dark) (if (down) CJ_SPECIAL_DOWN else CJ_SPECIAL) else (if (down) palette.key else palette.special)
                }
                ink = if (look.dark) Color.WHITE else palette.label
            } else {
                fill = palette.special
                when {
                    key is Key.Char -> { fill = palette.key; if (key.c == look.target && look.target != null) { fill = Theme.MINT; ink = Theme.INK } }
                    key is Key.Consonant || key is Key.Vowel -> fill = palette.key
                    key is Key.Space -> fill = if (down) palette.special else palette.key
                    key is Key.Shift && look.shift != Typer.Shift.OFF -> { fill = if (look.dark) Color.WHITE else palette.key; ink = Color.BLACK }
                    key is Key.Enter && look.returnLabel != null -> { fill = if (down) Theme.BLUE.alpha(0.7) else Theme.BLUE; ink = Color.WHITE }
                    down -> fill = palette.key
                }
            }
            val face = faces[key] ?: continue
            if (!cj) {
                c.translate(0f, 1f)
                paint.color = palette.shadow
                c.drawPath(face, paint)
                c.translate(0f, -1f)
            }
            paint.color = fill
            c.drawPath(face, paint)
            if (cursorX != null) continue                // a blank board while it moves the cursor
            val x = (cell.corners.sumOf { it.x } / 4).toFloat()
            val y = (cell.corners.sumOf { it.y } / 4).toFloat()
            if (cj) { drawCheonjiin(c, cell, key, x, y, s, ink); continue }
            val s2 = title(key)
            if (key is Key.Hangul) icon(c, R.drawable.ic_globe, cell.right.toFloat() - 10.5f, cell.top.toFloat() + 12.5f, 4.5f, ink.alpha(0.55))      // hold for the keyboards
            if (s2 != null) {
                val size = when (key) {
                    is Key.Char -> 23f
                    is Key.Consonant -> 21f
                    is Key.Vowel -> 24f
                    else -> 15f
                }
                write(c, s2, x, y, size, ink, key is Key.Enter || key is Key.Consonant || key is Key.Vowel)
            } else {
                icon(c, icon(key), x, y, 11.5f, ink)
            }
        }
        presses.lastOrNull()?.key?.takeIf { it.isLetter }?.let { bubble(c, it) }
        c.restore()
    }

    /** 삼성 천지인 4×4 자판의 한 칸: 숫자 힌트, 큰 모음 획, 자음 두 글자, 기호 키들. */
    private fun drawCheonjiin(c: Canvas, cell: KeyLayout.Cell, key: Key, x: Float, y: Float, s: Float, ink: Int) {
        val digit = key.cjDigit
        if (digit != null) {
            val right = cell.corners.maxOf { it.x }.toFloat()
            val top = cell.corners.minOf { it.y }.toFloat()
            text.textAlign = Paint.Align.RIGHT
            text.textSize = 11.5f * s
            text.color = if (look.dark) CJ_DIGIT else ink.alpha(0.55)
            text.typeface = Typeface.DEFAULT
            c.drawText(digit.toString(), right - 8f * s, top + 10f * s - (text.ascent() + text.descent()) / 2, text)
            text.textAlign = Paint.Align.CENTER
        }
        when (key) {
            is Key.Consonant -> write(c, key.key.label, x, y, 20f * s, ink, strong = true)
            is Key.Vowel -> write(c, key.stroke.c.toString(), x, y, 28f * s, ink)
            is Key.Punct -> write(c, ".,?!", x, y, 23f * s, ink)
            is Key.Page -> write(c, "!#1", x, y, 22f * s, ink)
            is Key.Hanja -> write(c, "한자", x, y, 21f * s, ink)
            is Key.Space -> spaceGlyph(c, x, y + 1f * s, 30f * s, ink)
            is Key.Hangul -> {
                write(c, "한", x - 6f * s, y - 7f * s, 15f * s, ink)
                write(c, "영", x + 6f * s, y + 8f * s, 10.5f * s, ink)
                paint.color = ink
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1.3f * s
                paint.strokeCap = Paint.Cap.ROUND
                c.drawLine(x + 2f * s, y - 12f * s, x - 2.5f * s, y + 12f * s, paint)
                paint.style = Paint.Style.FILL
            }
            is Key.Delete -> icon(c, R.drawable.ic_backspace, x, y, 13f * s, ink)
            is Key.Enter -> {
                val label = look.returnLabel
                if (label != null) write(c, label, x, y, 15f * s, ink, strong = true)
                else icon(c, R.drawable.ic_return, x, y, 13.5f * s, ink)
            }
            else -> {}
        }
    }

    /** 띄어쓰기 키의 ␣ 모양. */
    private fun spaceGlyph(c: Canvas, x: Float, y: Float, w: Float, color: Int) {
        val hh = w * 0.13f
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.065f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        val path = Path().apply {
            moveTo(x - w / 2, y - hh)
            lineTo(x - w / 2, y + hh)
            lineTo(x + w / 2, y + hh)
            lineTo(x + w / 2, y - hh)
        }
        c.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    private fun icon(c: Canvas, id: Int, x: Float, y: Float, half: Float, color: Int) {
        val d = icons.getOrPut(id) { context.getDrawable(id)?.mutate() } ?: return
        d.setTint(color)
        d.setBounds(0, 0, d.intrinsicWidth, d.intrinsicHeight)
        c.save()
        c.translate(x - half, y - half)
        c.scale(2 * half / d.intrinsicWidth, 2 * half / d.intrinsicHeight)
        d.draw(c)
        c.restore()
    }

    private fun write(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, strong: Boolean = false) {
        text.textSize = size
        text.color = color
        text.typeface = if (strong) medium else Typeface.DEFAULT
        c.drawText(s, x, y - (text.ascent() + text.descent()) / 2, text)
    }

    /** The enlarged letter above the finger. It reaches over what is above the board. */
    private fun bubble(c: Canvas, key: Key) {
        if (look.secret) return
        val cell = layout.cell(key) ?: return
        val left = (cell.middle.x - 25).coerceIn(2.0, layout.width - 52).toFloat()
        val top = maxOf(-ABOVE, cell.corners[0].y.toFloat() - 56)
        paint.color = if (look.dark) 0xFF808080.toInt() else Color.WHITE
        paint.setShadowLayer(4f, 0f, 1f, 0x40000000)
        c.drawRoundRect(left, top, left + 50, top + 54, 12f, 12f, paint)
        paint.clearShadowLayer()
        val size = when (key) { is Key.Consonant -> 18f; is Key.Vowel -> 30f; else -> 32f }
        write(c, title(key) ?: "", left + 25, top + 27, size, if (look.dark) Color.WHITE else Color.BLACK)
    }

    private fun rounded(c: List<Pt>, radius: Double): Path {
        val path = Path()
        for (i in c.indices) {
            val a = c[(i + 3) % 4]
            val b = c[i]
            val d = c[(i + 1) % 4]
            fun toward(p: Pt): Pt {
                val far = hypot(p.x - b.x, p.y - b.y)
                val t = minOf(radius, far / 2) / maxOf(far, 1e-6)
                return Pt(b.x + (p.x - b.x) * t, b.y + (p.y - b.y) * t)
            }
            val p = toward(a)
            val q = toward(d)
            if (i == 0) path.moveTo(p.x.toFloat(), p.y.toFloat()) else path.lineTo(p.x.toFloat(), p.y.toFloat())
            path.quadTo(b.x.toFloat(), b.y.toFloat(), q.x.toFloat(), q.y.toFloat())
        }
        path.close()
        return path
    }

    // TalkBack

    override fun dispatchHoverEvent(e: MotionEvent) = spoken.dispatchHoverEvent(e) || super.dispatchHoverEvent(e)

    private inner class Spoken : ExploreByTouchHelper(this) {
        private val cells get() = layout.rows.flatten()

        override fun getVirtualViewAt(x: Float, y: Float) = cells.indexOfFirst { it.key == layout.cell(Pt(x / density.toDouble(), y / density.toDouble())).key }

        override fun getVisibleVirtualViews(ids: MutableList<Int>) { ids += cells.indices }

        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val cell = cells.getOrNull(id)
            val digit = cell?.key?.takeIf { tenKeys }?.cjDigit
            node.contentDescription = when (val key = cell?.key) {
                null -> ""
                is Key.Shift -> "시프트"
                is Key.Delete -> "지우기"
                is Key.Hangul -> "한영 전환"
                is Key.Enter -> look.returnLabel ?: "줄바꿈"
                else -> title(key) + (if (digit != null) " (길게 눌러 $digit)" else "")
            }
            node.isTextEntryKey = true
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            if (cell?.key == Key.Hangul) node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, "키보드 목록"))
            if (digit != null) node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, "숫자 $digit"))
            @Suppress("DEPRECATION")
            node.setBoundsInParent(if (cell == null) Rect(0, 0, 1, 1)
                else Rect(dp(cell.left).toInt(), dp(cell.top).toInt(), dp(cell.right).toInt(), dp(cell.bottom).toInt()))
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, arguments: Bundle?): Boolean {
            val key = cells.getOrNull(id)?.key
            if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) {
                if (key == Key.Hangul) { onHangulHeld(false); return true }
                val digit = key?.takeIf { tenKeys }?.cjDigit
                if (digit != null) { onKey(Key.Char(digit), null); return true }
            }
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            onKey(key ?: return false, null)
            return true
        }
    }

    companion object {
        /** How far above the board (dp) there is room for the enlarged letter of the top row. */
        const val ABOVE = 50f
    }
}
