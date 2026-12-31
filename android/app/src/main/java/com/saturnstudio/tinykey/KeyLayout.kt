package com.saturnstudio.tinykey

import kotlin.math.abs
import kotlin.math.hypot

data class Pt(val x: Double = 0.0, val y: Double = 0.0)

/**
 * Where the thumbs really land: for each letter key, the sum of the distances from its middle (in key sizes) and how
 * many taps. No text and no order of keys. Shared by Korean and English, whose letters sit on the same keys.
 */
data class TouchFit(val spots: Map<Char, Spot> = emptyMap()) {
    data class Spot(val x: Double = 0.0, val y: Double = 0.0, val n: Double = 0.0)

    val taps get() = spots.values.sumOf { it.n }.toInt()

    /** [weight]: practice taps, whose key is certain, count more than everyday ones. */
    fun with(key: Char, d: Pt, weight: Double = 1.0): TouchFit {
        if (abs(d.x) >= 1.2 || abs(d.y) >= 1) return this                       // meant for another key
        var s = spots[key] ?: Spot()
        if (s.n >= 120) s = Spot(s.x / 2, s.y / 2, s.n / 2)                     // hands change: old taps fade
        return TouchFit(spots + (key to Spot(s.x + d.x * weight, s.y + d.y * weight, s.n + weight)))
    }

    /** How far to move each key. With few taps a key follows the hand's overall drift, and no key moves far. */
    fun offsets(): Map<Char, Pt> {
        val n = spots.values.sumOf { it.n } + 20
        val hand = Pt(spots.values.sumOf { it.x } / n, spots.values.sumOf { it.y } / n)
        return "qwertyuiopasdfghjklzxcvbnm".associateWith { key ->
            val s = spots[key] ?: Spot()
            Pt(((s.x + 4 * hand.x) / (s.n + 4)).coerceIn(-0.3, 0.3), ((s.y + 4 * hand.y) / (s.n + 4)).coerceIn(-0.24, 0.24))
        }
    }
}

sealed interface Key {
    data class Char(val c: kotlin.Char) : Key
    data class Page(val page: KeyLayout.Page) : Key
    /** 천지인 자음 키 (ㄱㅋ, ㄴㄹ …). 이어 누르면 다음 자음으로 바뀐다. */
    data class Consonant(val key: Cheonjiin.Consonant) : Key
    /** 천지인 모음 획 (ㅣ ㆍ ㅡ). */
    data class Vowel(val stroke: Cheonjiin.Stroke) : Key
    data object Shift : Key
    data object Delete : Key
    data object Hangul : Key
    data object Space : Key
    data object Enter : Key
    /** `.,?!` 키: 누를 때마다 `.` → `,` → `?` → `!` 로 넘어간다. */
    data object Punct : Key
    /** `한자` 키: 삼성 천지인의 오른쪽 아래 칸. 아직 한자 변환은 없다. */
    data object Hanja : Key
}

/** The keys of one page for a given size, in dp. Every point belongs to a key: there are no dead gaps. */
class KeyLayout(page: Page, val width: Double, val height: Double, offsets: Map<Char, Pt> = emptyMap(), cheonjiin: Boolean = false) {
    enum class Page { LETTERS, NUMBERS, SYMBOLS }

    /** [base]: the plain, unfitted cell, gaps included; [middle]: where taps are expected. */
    class Cell(val key: Key, val left: Double, val top: Double, val right: Double, val bottom: Double, val middle: Pt) {
        /** The drawn key: top left, top right, bottom right, bottom left. */
        var corners: List<Pt> = emptyList()
            internal set
        val midX get() = (left + right) / 2
        val midY get() = (top + bottom) / 2
    }

    val unitWidth = width / 10                    // one letter cell
    val unitHeight: Double
    val rows: List<List<Cell>>
    private val grid: Boolean                     // 삼성 천지인 4×4: 칸이 사각형으로 떨어져 있어 경계가 곧다

    init {
        fun chars(s: String, w: Double = 1.0) = s.map { Key.Char(it) to w }
        val letters = page == Page.LETTERS
        if (letters && cheonjiin) {
            // 삼성 키보드 천지인(One UI) 4줄 × 4칸 자판. 비율은 Galaxy 스크린샷을 픽셀로 잰 값(화면 너비 = 1).
            // 칸 0.2224 · 사이 0.0211 · 좌우 여백 0.0239 · 줄 높이 0.1620 (화면 너비 384dp에서 줄 62dp)
            val m = width * 0.0239                    // 좌우 여백
            val gx = width * 0.0211                   // 칸 사이
            val gy = width * 0.0220                   // 줄 사이
            val col = (width - 2 * m - 3 * gx) / 4
            val rowH = (height - 3 * gy) / 4
            grid = true
            unitHeight = rowH
            fun colLeft(k: Int) = m + k * (col + gx)
            fun rowTop(r: Int) = r * (rowH + gy)
            // 손가락은 틈 한가운데에서 나뉜다: 틈과 여백까지 빈 곳 없이 덮는다.
            val xs = doubleArrayOf(0.0, m + col + gx / 2, m + 2 * col + 1.5 * gx, m + 3 * col + 2.5 * gx, width)
            val ys = doubleArrayOf(0.0, rowH + gy / 2, 2 * rowH + 1.5 * gy, 3 * rowH + 2.5 * gy, height)
            fun cell(key: Key, c: Int, r: Int): Cell {
                val l = colLeft(c)
                val t = rowTop(r)
                val cell = Cell(key, xs[c], ys[r], xs[c + 1], ys[r + 1], Pt(l + col / 2, t + rowH / 2))
                cell.corners = listOf(Pt(l, t), Pt(l + col, t), Pt(l + col, t + rowH), Pt(l, t + rowH))
                return cell
            }
            // 넷째 줄 첫 칸은 `!#1` · `한/영` 두 키로 반씩 갈린다.
            val half = (col - gx) / 2
            fun halfCell(key: Key, left: Boolean): Cell {
                val t = rowTop(3)
                val l = if (left) m else m + half + gx
                val touchLeft = if (left) xs[0] else m + col / 2
                val touchRight = if (left) m + col / 2 else xs[1]
                val cell = Cell(key, touchLeft, ys[3], touchRight, ys[4], Pt(l + half / 2, t + rowH / 2))
                cell.corners = listOf(Pt(l, t), Pt(l + half, t), Pt(l + half, t + rowH), Pt(l, t + rowH))
                return cell
            }
            rows = listOf(
                listOf(cell(Key.Vowel(Cheonjiin.Stroke.I), 0, 0), cell(Key.Vowel(Cheonjiin.Stroke.DOT), 1, 0),
                       cell(Key.Vowel(Cheonjiin.Stroke.EU), 2, 0), cell(Key.Delete, 3, 0)),
                listOf(cell(Key.Consonant(Cheonjiin.Consonant.G), 0, 1), cell(Key.Consonant(Cheonjiin.Consonant.N), 1, 1),
                       cell(Key.Consonant(Cheonjiin.Consonant.D), 2, 1), cell(Key.Enter, 3, 1)),
                listOf(cell(Key.Consonant(Cheonjiin.Consonant.B), 0, 2), cell(Key.Consonant(Cheonjiin.Consonant.S), 1, 2),
                       cell(Key.Consonant(Cheonjiin.Consonant.J), 2, 2), cell(Key.Punct, 3, 2)),
                listOf(halfCell(Key.Page(Page.NUMBERS), true), halfCell(Key.Hangul, false),
                       cell(Key.Consonant(Cheonjiin.Consonant.O), 1, 3), cell(Key.Space, 2, 3), cell(Key.Hanja, 3, 3)),
            )
        } else {
        grid = false
        val left = listOf(Key.Page(if (letters) Page.NUMBERS else Page.LETTERS) to 1.35, Key.Hangul to 1.25)
        val bottom = left + (Key.Space to 10 - 2.1 - left.sumOf { it.second }) + (Key.Enter to 2.1)
        val plan: List<List<Pair<Key, Double>>> = when {               // widths in letter cells
            letters -> listOf(chars("qwertyuiop"), chars("asdfghjkl"),
                                   listOf(Key.Shift to 1.5) + chars("zxcvbnm") + (Key.Delete to 1.5), bottom)
            page == Page.NUMBERS -> listOf(chars("1234567890"), chars("-/:;()₩&@\""),
                                   listOf(Key.Page(Page.SYMBOLS) to 1.5) + chars(".,?!'", 1.4) + (Key.Delete to 1.5), bottom)
            else -> listOf(chars("[]{}#%^*+="), chars("_\\|~<>€£¥•"),
                                   listOf(Key.Page(Page.NUMBERS) to 1.5) + chars(".,?!'", 1.4) + (Key.Delete to 1.5), bottom)
        }
        unitHeight = height / plan.size

        rows = plan.mapIndexed { r, row ->
            var x = (10 - row.sumOf { it.second }) / 2 * unitWidth
            row.map { (key, w) ->
                val from = x
                x += w * unitWidth
                val o = (key as? Key.Char)?.takeIf { letters }?.let { offsets[it.c] } ?: Pt()
                Cell(key, from, r * unitHeight, x, (r + 1) * unitHeight,
                     Pt((from + x) / 2 + o.x * unitWidth, (r + 0.5) * unitHeight + o.y * unitHeight))
            }
        }
        for (r in rows.indices) for (i in rows[r].indices) {
            rows[r][i].corners = listOf(corner(r, i, top = true, right = false, GAP_X, GAP_Y), corner(r, i, top = true, right = true, -GAP_X, GAP_Y),
                                        corner(r, i, top = false, right = true, -GAP_X, -GAP_Y), corner(r, i, top = false, right = false, GAP_X, -GAP_Y))
        }
        }
    }

    fun cell(at: Pt): Cell {
        if (grid) {
            val row = rows.firstOrNull { at.y < it[0].bottom } ?: rows.last()
            return row.firstOrNull { at.x < it.right } ?: row.last()
        }
        val r = (rows.size - 1 downTo 1).firstOrNull { at.y >= edge(it, at.x) } ?: 0
        return rows[r][(0 until rows[r].size - 1).count { at.x > side(r, it, at.y) }]
    }

    fun cell(key: Key): Cell? = rows.firstNotNullOfOrNull { row -> row.firstOrNull { it.key == key } }

    /** Distance of a tap from the plain middle of a key, in key sizes. */
    fun distance(p: Pt, from: Cell) = Pt((p.x - from.midX) / unitWidth, (p.y - from.midY) / unitHeight)

    /**
     * [from]에서 누른 [cell]을 [to]까지 움직였을 때 칸 너비·높이에 견준 거리가 [fraction]을 넘는지.
     * 천지인 4×4 칸(unitWidth와 다른 실제 칸 크기)에서 길게 누르기를 취소할 때 쓴다.
     */
    fun wandered(from: Pt, to: Pt, cell: Cell, fraction: Double = 0.6): Boolean {
        val w = cell.corners.maxOf { it.x } - cell.corners.minOf { it.x }
        val h = cell.corners.maxOf { it.y } - cell.corners.minOf { it.y }
        return hypot((to.x - from.x) / maxOf(w, 1e-6), (to.y - from.y) / maxOf(h, 1e-6)) > fraction
    }

    // borders

    /** The border above row r at x: halfway between the expected taps of the rows on both sides. */
    private fun edge(r: Int, x: Double): Double {
        val y = r * unitHeight
        if (r <= 0 || r >= rows.size - 1) return y            // the outer edge, and the bottom row, stay put
        return y + (shift(r - 1, x) + shift(r, x)) / 2
    }

    /** How far row r has moved up or down at x. */
    private fun shift(r: Int, x: Double): Double {
        val row = rows[r]
        fun d(c: Cell) = c.middle.y - c.midY
        val i = row.indexOfLast { it.midX <= x }
        if (i < 0) return d(row[0])
        if (i + 1 >= row.size) return d(row[i])
        val t = (x - row[i].midX) / (row[i + 1].midX - row[i].midX)
        return d(row[i]) * (1 - t) + d(row[i + 1]) * t
    }

    /** The border between keys i and i + 1 of row r at height y: halfway between, at a right angle to the line joining them. */
    private fun side(r: Int, i: Int, y: Double): Double {
        val a = rows[r][i]
        val b = rows[r][i + 1]
        val moved = (a.middle.x - a.midX + b.middle.x - b.midX) / 2
        val slope = ((b.middle.y - a.middle.y) / maxOf(1.0, b.middle.x - a.middle.x)).coerceIn(-0.18, 0.18)   // stay key-shaped
        return a.right + moved - (y - (a.middle.y + b.middle.y) / 2) * slope
    }

    private fun corner(r: Int, i: Int, top: Boolean, right: Boolean, dx: Double, dy: Double): Pt {
        val row = rows[r]
        val border = if (top) r else r + 1
        fun x(y: Double) = if (right) (if (i + 1 < row.size) side(r, i, y) else row[i].right)
                           else (if (i > 0) side(r, i - 1, y) else row[i].left)
        var y = edge(border, if (right) row[i].right else row[i].left)
        y = edge(border, x(y))
        return Pt(x(y) + dx, y + dy)
    }

    private companion object {
        const val GAP_X = 3.0
        const val GAP_Y = 5.0
    }
}
