package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A text field that behaves like an InputConnection: a commit replaces the composing text. */
private class Field : TypingTarget {
    var text = StringBuilder()
    var open = ""
    override val before get() = text.toString() + open
    override fun insert(text: String) { check(open.isEmpty()) { "insert would replace '$open'" }; this.text.append(text) }
    override fun compose(done: String, open: String) { text.append(done); this.open = open }
    override fun finishComposing() { text.append(open); open = "" }
    override fun deleteBackward() { finishComposing(); if (text.isNotEmpty()) text.deleteAt(text.length - 1) }
    override fun replaceLast(text: String) { deleteBackward(); insert(text) }
}

class TypingTest {
    private var time = 0L
    private val field = Field()
    private val typer = Typer(field) { time }

    private fun type(keys: String) = keys.forEach { c ->
        time += 100
        when {
            c == ' ' -> { time += 500; typer.space() }
            c == '<' -> typer.backspace()
            c == '^' -> typer.tapShift()
            else -> typer.letter(c, Pt())
        }
    }

    private fun typed(keys: String): String { type(keys); return field.before }

    @Test fun composes() = assertEquals("안녕하세요", typed("dkssudgktpdy"))
    @Test fun finalMovesToTheNextSyllable() = assertEquals("가나", typed("rksk"))
    @Test fun pairOfFinalsSplits() = assertEquals("갑시", typed("rkqtl"))
    @Test fun pairOfFinals() = assertEquals("값 닭", typed("rkqt ekfr"))
    @Test fun doubledVowels() = assertEquals("원의 왜", typed("dnjsdml dho"))
    @Test fun shiftedConsonants() = assertEquals("쓰까", typed("^tm^rk"))
    @Test fun looseJamo() = assertEquals("ㅋㅋ큐ㅠ ㅋㅋㅋ", typed("zzzbb zzz"))
    @Test fun backspaceTakesOneJamo() = assertEquals("가", typed("rksk<<"))
    @Test fun backspaceTakesApartTheOpenSyllable() = assertEquals("", typed("rkq<<<"))
    @Test fun backspaceTakesWholeFinishedSyllables() = assertEquals("한", typed("gksrmf <<"))
    @Test fun typesOnAfterEmptying() = assertEquals("나", typed("rk<<sk"))

    @Test fun everySyllableRoundTrips() {
        for (c in '가'..'힣' step 7) {
            val jamo = Hangul.keys(c)
            if (Hangul.syllables(jamo.map { Hangul.jamo(it, false) }).size == 1 && c !in "까빠") {
                val spelled = Hangul.syllables(jamo.map { Hangul.jamo(it, false) }).single()
                assertEquals(jamo.size, spelled.count)
            }
        }
        assertEquals("ekfr".toList(), Hangul.keys('닭'))
        assertEquals("dho".toList(), Hangul.keys('왜'))
    }

    @Test fun aSentMessageDoesNotComeBack() {
        type("gk")
        field.open = ""; field.text.clear()             // the app sent it and emptied the field
        time += 1000
        type("s")
        assertEquals("ㄴ", field.before)
    }

    @Test fun lateReportsDoNotBreakFastTyping() {
        type("gk")
        val shown = field.open
        field.open = ""                                  // the app has not caught up yet
        time -= 50
        field.open = shown
        type("s")
        assertEquals("한", field.before)
    }

    @Test fun movingTheCursorEndsTheSyllable() {
        type("gk")
        typer.finish()
        type("s")
        assertEquals("하ㄴ", field.before)
        assertEquals("ㄴ", field.open)
    }

    @Test fun twoSpacesEndTheSentence() {
        typer.switchLanguage()
        type("^hi")
        time += 1000; typer.space(); time += 100; typer.space()
        assertEquals("hi. ", field.before.lowercase())
        assertEquals(Typer.Shift.ON, typer.shift)       // a new sentence
    }

    @Test fun capitals() {
        typer.switchLanguage()
        assertEquals(Typer.Shift.ON, typer.shift)
        assertEquals("Hello you", typed("hello you"))
    }

    @Test fun capsLock() {
        typer.capitals = false
        typer.switchLanguage()
        time += 1000; typer.tapShift(); time += 100; typer.tapShift()
        assertEquals("OK", typed("ok"))
        typer.tapShift()
        assertEquals("OKa", typed("a"))
    }

    @Test fun learnsFromCorrections() {
        typer.letter('w', Pt(-0.4, 0.1))
        typer.backspace()
        typer.letter('q', Pt(0.0, 0.0))                 // it was meant for q: 0.6 to the right of its middle
        val fit = typer.takeFit()!!
        assertEquals(0.6, fit.spots.getValue('q').x, 1e-9)
        assertNull(fit.spots['w'])
        assertNull(typer.takeFit())
    }

    @Test fun learnsNothingInPasswords() {
        typer.learning = false
        type("rkskek")
        assertNull(typer.takeFit())
    }
}

class KeyLayoutTest {
    private val thumb = "qwertyuiopasdfghjklzxcvbnm".foldIndexed(TouchFit()) { i, fit, key ->
        (0 until 40).fold(fit) { f, _ -> f.with(key, Pt(0.3 - 0.02 * i, 0.3 * kotlin.math.sin(i * 0.9))) }
    }

    @Test fun everyPointBelongsToAKeyAndEveryMiddleToItsOwn() {
        for (page in KeyLayout.Page.entries) for (offsets in listOf(emptyMap(), thumb.offsets())) {
            val layout = KeyLayout(page, 390.0, 208.0, offsets)
            for (cell in layout.rows.flatten()) assertEquals(cell.key, layout.cell(cell.middle).key)
            for (x in -5..395 step 5) for (y in -5..215 step 5) layout.cell(Pt(x.toDouble(), y.toDouble()))
        }
    }

    @Test fun keysFollowTheHandButNotFar() {
        val offsets = thumb.offsets()
        assertTrue(offsets.values.all { it.x in -0.3..0.3 && it.y in -0.24..0.24 })
        assertTrue(offsets.getValue('q').x > 0.2)
        assertTrue(TouchFit().offsets().values.all { it == Pt(0.0, 0.0) })
    }

    @Test fun wildTapsAreIgnored() = assertEquals(0, TouchFit().with('a', Pt(1.5, 0.0)).taps)

    @Test fun cheonjiinBoardCoversEveryPoint() {
        val layout = KeyLayout(KeyLayout.Page.LETTERS, 390.0, 278.0, emptyMap(), cheonjiin = true)
        assertEquals(4, layout.rows.size)
        assertEquals(listOf(4, 4, 4, 5), layout.rows.map { it.size })
        assertEquals(17, layout.rows.sumOf { it.size })
        for (cell in layout.rows.flatten()) assertEquals(cell.key, layout.cell(cell.middle).key)
        for (x in -5..395 step 5) for (y in -5..285 step 5) layout.cell(Pt(x.toDouble(), y.toDouble()))
        assertEquals(listOf(Key.Vowel(Cheonjiin.Stroke.I), Key.Vowel(Cheonjiin.Stroke.DOT), Key.Vowel(Cheonjiin.Stroke.EU), Key.Delete), layout.rows[0].map { it.key })
        assertEquals(listOf(Key.Consonant(Cheonjiin.Consonant.G), Key.Consonant(Cheonjiin.Consonant.N), Key.Consonant(Cheonjiin.Consonant.D), Key.Enter), layout.rows[1].map { it.key })
        assertEquals(listOf(Key.Consonant(Cheonjiin.Consonant.B), Key.Consonant(Cheonjiin.Consonant.S), Key.Consonant(Cheonjiin.Consonant.J), Key.Punct), layout.rows[2].map { it.key })
        assertEquals(listOf(Key.Page(KeyLayout.Page.NUMBERS), Key.Hangul, Key.Consonant(Cheonjiin.Consonant.O), Key.Space, Key.Hanja), layout.rows[3].map { it.key })
    }

    @Test fun cheonjiinBoardHasSamsungProportions() {
        // Galaxy 천지인 스크린샷에서 잰 비율: 네 칸·네 줄이 같고, 여백과 틈이 고르며, 넷째 줄 첫 칸은 반반이다.
        val w = 390.0
        val h = 278.0
        val layout = KeyLayout(KeyLayout.Page.LETTERS, w, h, emptyMap(), cheonjiin = true)
        val top = layout.rows[0]
        val widths = top.map { it.corners[1].x - it.corners[0].x }
        assertEquals(4, widths.size)
        assertTrue(widths.all { kotlin.math.abs(it - widths[0]) < 1e-6 })
        val margin = top[0].corners[0].x
        val gap = top[1].corners[0].x - top[0].corners[1].x
        assertTrue(margin in 8.0..11.0)
        assertTrue(gap in 6.0..10.0)
        assertEquals(w - margin, top[3].corners[1].x, 1e-6)
        val heights = layout.rows.map { it[0].corners[3].y - it[0].corners[0].y }
        assertTrue(heights.all { kotlin.math.abs(it - heights[0]) < 1e-6 })
        assertEquals((h - 3 * (layout.rows[1][0].corners[0].y - layout.rows[0][0].corners[3].y)) / 4, heights[0], 1e-6)
        // 넷째 줄: !#1 과 한/영 이 첫 칸을 반씩 나누고 그 사이에 틈이 있다.
        val bottom = layout.rows[3]
        val left = bottom[0].corners[1].x - bottom[0].corners[0].x
        val right = bottom[1].corners[1].x - bottom[1].corners[0].x
        assertEquals(left, right, 1e-6)
        assertEquals(gap, bottom[1].corners[0].x - bottom[0].corners[1].x, 1e-6)
        assertEquals(widths[0], left + gap + right, 1e-6)
    }

    @Test fun cheonjiinBoardIsOnlyForKoreanLetters() {
        // 숫자·기호 쪽은 네 줄 쿼티 모양을 그대로 쓴다.
        val numbers = KeyLayout(KeyLayout.Page.NUMBERS, 390.0, 278.0, emptyMap(), cheonjiin = true)
        assertEquals(4, numbers.rows.size)
        // 천지인이 꺼져 있으면 글자 자판도 쿼티다.
        val qwerty = KeyLayout(KeyLayout.Page.LETTERS, 390.0, 278.0)
        assertEquals(4, qwerty.rows.size)
        assertEquals(Key.Char('q'), qwerty.rows[0][0].key)
    }

    private fun cheonjiin(w: Double = 390.0): KeyLayout = KeyLayout(KeyLayout.Page.LETTERS, w, w * 0.714, emptyMap(), cheonjiin = true)

    @Test fun cheonjiinEveryKeyCentreCornersAndEdgesHitThatKey() {
        // 보이는 17개 키 각각의 중심·네 모서리·네 가장자리 한가운데가 모두 그 키로 잡혀야 한다.
        val layout = cheonjiin()
        val cells = layout.rows.flatten()
        assertEquals(17, cells.size)
        for (cell in cells) {
            val x0 = cell.corners.minOf { it.x }; val x1 = cell.corners.maxOf { it.x }
            val y0 = cell.corners.minOf { it.y }; val y1 = cell.corners.maxOf { it.y }
            val cx = (x0 + x1) / 2; val cy = (y0 + y1) / 2
            val name = "${cell.key}"
            // 그려지는 중심과 손가락 기준 중심
            assertEquals("$name centre", cell.key, layout.cell(Pt(cx, cy)).key)
            assertEquals("$name middle", cell.key, layout.cell(cell.middle).key)
            assertEquals(cx, cell.middle.x, 1e-6)
            assertEquals(cy, cell.middle.y, 1e-6)
            // 네 모서리 (그려지는 모서리 그 자리, 안쪽 0.5dp 두 곳)
            for (c in cell.corners) {
                assertEquals("$name corner $c", cell.key, layout.cell(c).key)
                assertEquals("$name corner-in $c", cell.key, layout.cell(Pt(cx + (c.x - cx) * 0.99, cy + (c.y - cy) * 0.99)).key)
            }
            // 네 가장자리 한가운데 (1dp 안쪽)
            for (p in listOf(Pt(cx, y0 + 1.0), Pt(cx, y1 - 1.0), Pt(x0 + 1.0, cy), Pt(x1 - 1.0, cy))) {
                assertEquals("$name edge $p", cell.key, layout.cell(p).key)
            }
            // 그려지는 키는 그 키의 터치 영역 안에 들어간다 (그림이 터치보다 크면 안 된다).
            assertTrue("$name drawn inside touch", x0 >= cell.left - 1e-9 && x1 <= cell.right + 1e-9 && y0 >= cell.top - 1e-9 && y1 <= cell.bottom + 1e-9)
            // 17개 키 모두 lookup된다.
            assertTrue(layout.cell(cell.key) === cell)
        }
    }

    @Test fun cheonjiinTouchCellsTileTheBoardWithoutOverlap() {
        val layout = cheonjiin()
        val cells = layout.rows.flatten()
        for (i in cells.indices) for (j in i + 1 until cells.size) {
            val a = cells[i]; val b = cells[j]
            val ox = minOf(a.right, b.right) - maxOf(a.left, b.left)
            val oy = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
            assertFalse("${a.key} overlaps ${b.key}", ox > 1e-9 && oy > 1e-9)
        }
        // 빈틈·겹침 없이 키판 전체를 덮는다.
        assertEquals(390.0 * layout.height, cells.sumOf { (it.right - it.left) * (it.bottom - it.top) }, 1e-6)
        assertEquals(0.0, cells.minOf { it.left }, 1e-12)
        assertEquals(390.0, cells.maxOf { it.right }, 1e-12)
        assertEquals(0.0, cells.minOf { it.top }, 1e-12)
        assertEquals(layout.height, cells.maxOf { it.bottom }, 1e-12)
        // 그려지는 키끼리도 겹치지 않는다 (진짜 틈이 있다).
        for (i in cells.indices) for (j in i + 1 until cells.size) {
            val a = cells[i].corners; val b = cells[j].corners
            val ox = minOf(a.maxOf { it.x }, b.maxOf { it.x }) - maxOf(a.minOf { it.x }, b.minOf { it.x })
            val oy = minOf(a.maxOf { it.y }, b.maxOf { it.y }) - maxOf(a.minOf { it.y }, b.minOf { it.y })
            assertFalse("drawn ${cells[i].key} overlaps ${cells[j].key}", ox > 1e-9 && oy > 1e-9)
        }
    }

    @Test fun cheonjiinBoundariesSitInTheMiddleOfTheDrawnGaps() {
        val layout = cheonjiin()
        val eps = 0.05
        // 좌우 경계: 그려지는 틈의 한가운데이고, 경계 왼쪽은 왼 키·오른쪽은 오른 키다.
        for (row in layout.rows) for (c in 0 until row.size - 1) {
            val a = row[c]; val b = row[c + 1]
            val gapMid = (a.corners[1].x + b.corners[0].x) / 2
            assertEquals("gap centre ${a.key}|${b.key}", gapMid, a.right, 1e-9)
            assertEquals(b.left, a.right, 1e-9)
            val y = a.midY
            assertEquals(a.key, layout.cell(Pt(a.right - eps, y)).key)
            assertEquals(b.key, layout.cell(Pt(a.right + eps, y)).key)
            assertEquals(b.key, layout.cell(Pt(a.right, y)).key)          // 경계 위 점은 오른쪽 키 (반열린 구간)
        }
        // 위아래 경계: 줄 사이 틈의 한가운데.
        for (r in 0 until 3) for (cell in layout.rows[r]) {
            val x = cell.middle.x
            val below = layout.cell(Pt(x, cell.bottom + eps))
            val belowTop = below.corners.minOf { it.y }
            val bottom = cell.corners.maxOf { it.y }
            assertEquals("row gap centre $r", (bottom + belowTop) / 2, cell.bottom, 1e-9)
            assertEquals(cell.key, layout.cell(Pt(x, cell.bottom - eps)).key)
            assertTrue(below !== cell)
            assertEquals(cell.bottom, below.top, 1e-9)
            assertEquals(below.key, layout.cell(Pt(x, cell.bottom + eps)).key)
        }
        // 맨 아래·양 끝 바깥으로 살짝 벗어나도 그 가장자리 키로 잡힌다.
        val space = layout.cell(Key.Space)!!
        assertEquals(Key.Space, layout.cell(Pt(space.midX, layout.height - 0.01)).key)
        assertEquals(Key.Space, layout.cell(Pt(space.midX, layout.height + 5)).key)
        assertEquals(Key.Vowel(Cheonjiin.Stroke.I), layout.cell(Pt(-2.0, -2.0)).key)
        assertEquals(Key.Delete, layout.cell(Pt(395.0, 5.0)).key)          // 첫째 줄 오른 끝은 지우기
        assertEquals(Key.Hanja, layout.cell(Pt(395.0, layout.height - 5.0)).key)
        assertEquals(Key.Hanja, layout.cell(Pt(395.0, 390.0)).key)
    }

    @Test fun cheonjiinEveryPointFallsInTheCellItReports() {
        val layout = cheonjiin()
        var y = 0.0
        while (y < layout.height) {
            var x = 0.0
            while (x < 390.0) {
                val c = layout.cell(Pt(x, y))
                assertTrue("($x,$y) reports ${c.key} outside its box",
                    x >= c.left - 1e-9 && x < c.right + 1e-9 && y >= c.top - 1e-9 && y < c.bottom + 1e-9)
                x += 0.75
            }
            y += 0.75
        }
    }

    @Test fun cheonjiinHalfKeysSplitRowFourInTheMiddle() {
        val layout = cheonjiin()
        val page = layout.cell(Key.Page(KeyLayout.Page.NUMBERS))!!
        val hangul = layout.cell(Key.Hangul)!!
        assertEquals(Key.Page(KeyLayout.Page.NUMBERS), layout.cell(Pt(page.midX, page.midY)).key)
        assertEquals(Key.Hangul, layout.cell(Pt(hangul.midX, hangul.midY)).key)
        // 두 반칸은 줄 4의 첫 칸을 정확히 반씩 나누고, 터치 경계는 그려지는 틈 한가운데다.
        assertEquals(page.right, hangul.left, 1e-9)
        assertEquals((page.corners[1].x + hangul.corners[0].x) / 2, layout.cell(Key.Hangul)!!.left, 1e-9)
        assertEquals(Key.Page(KeyLayout.Page.NUMBERS), layout.cell(Pt(hangul.left - 0.05, hangul.midY)).key)
        assertEquals(Key.Hangul, layout.cell(Pt(hangul.left + 0.05, hangul.midY)).key)
        assertEquals(Key.Consonant(Cheonjiin.Consonant.O), layout.cell(Pt(hangul.right + 0.05, hangul.midY)).key)
        // 반칸은 온칸보다 좁다.
        val full = layout.cell(Key.Space)!!
        assertTrue(full.right - full.left > 1.7 * (page.right - page.left))
    }

    @Test fun cheonjiinHoldCancelsByKeySizeNotUnitWidth() {
        val layout = cheonjiin()
        val cell = layout.cell(Key.Consonant(Cheonjiin.Consonant.G))!!
        val w = cell.corners.maxOf { it.x } - cell.corners.minOf { it.x }
        val h = cell.corners.maxOf { it.y } - cell.corners.minOf { it.y }
        assertTrue(w > 80.0 && h > 60.0)                       // 한 칸이 넓다 (unitWidth는 39dp)
        // 예전 임계값(unitWidth×0.45 ≈ 17.5dp)을 넘는 20dp 움직임도 같은 키, 롱프레스 유지.
        assertFalse(layout.wandered(cell.middle, Pt(cell.middle.x + 20.0, cell.middle.y), cell))
        assertFalse(layout.wandered(cell.middle, Pt(cell.middle.x, cell.middle.y + 20.0), cell))
        assertFalse(layout.wandered(cell.middle, Pt(cell.middle.x + 30.0, cell.middle.y - 20.0), cell))
        // 칸 크기의 0.6배를 넘으면 길게 누르기를 취소한다.
        assertTrue(layout.wandered(cell.middle, Pt(cell.middle.x + 0.6 * w + 0.5, cell.middle.y), cell))
        assertTrue(layout.wandered(cell.middle, Pt(cell.middle.x, cell.middle.y + 0.6 * h + 0.5), cell))
    }

    @Test fun cheonjiinProportionsHoldForOtherWidths() {
        for (w in listOf(360.0, 384.0, 412.0)) {
            val layout = cheonjiin(w)
            val cells = layout.rows.flatten()
            assertEquals(17, cells.size)
            for (cell in cells) assertEquals(cell.key, layout.cell(cell.middle).key)
            assertEquals(w * 0.714, layout.height, 1e-9)
            val rowH = layout.rows[0][0].corners[3].y - layout.rows[0][0].corners[0].y
            assertTrue("row height at $w: $rowH", kotlin.math.abs(rowH / w - 0.162) < 0.002)
        }
    }
}

class LoudnessTest {
    private fun tone(db: Double) = FloatArray(320) { (Math.pow(10.0, db / 20) * if (it % 2 == 0) 1 else -1).toFloat() }

    @Test fun ordinarySpeechFillsTheWaveform() {
        val quiet = Loudness().apply { repeat(5) { hear(tone(-38.0)) } }
        val loud = Loudness().apply { repeat(5) { hear(tone(-15.0)) } }
        assertTrue("${quiet.level}", quiet.level > 0.8)
        assertTrue("${loud.level}", loud.level > 0.95)
    }

    @Test fun aPauseFallsFlat() {
        val l = Loudness().apply { repeat(5) { hear(tone(-25.0)) }; repeat(15) { hear(tone(-65.0)) } }
        assertTrue("${l.level}", l.level < 0.05)
        assertFalse(l.level < 0)
    }
}
