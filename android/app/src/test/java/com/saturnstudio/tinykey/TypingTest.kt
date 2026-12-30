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
        val layout = KeyLayout(KeyLayout.Page.LETTERS, 390.0, 248.0, emptyMap(), cheonjiin = true)
        assertEquals(5, layout.rows.size)
        for (cell in layout.rows.flatten()) assertEquals(cell.key, layout.cell(cell.middle).key)
        for (x in -5..395 step 5) for (y in -5..255 step 5) layout.cell(Pt(x.toDouble(), y.toDouble()))
        val keys = layout.rows.flatten().map { it.key }.toSet()
        assertEquals(15, layout.rows.sumOf { it.size })
        assertTrue(keys.containsAll(listOf(Key.Vowel(Cheonjiin.Stroke.I), Key.Vowel(Cheonjiin.Stroke.DOT), Key.Vowel(Cheonjiin.Stroke.EU))))
        for (c in Cheonjiin.Consonant.entries) assertTrue(keys.contains(Key.Consonant(c)))
        assertTrue(keys.containsAll(listOf(Key.Hangul, Key.Delete, Key.Space, Key.Enter, Key.Page(KeyLayout.Page.NUMBERS))))
    }

    @Test fun cheonjiinBoardIsOnlyForKoreanLetters() {
        // 숫자·기호 쪽은 네 줄 쿼티 모양을 그대로 쓴다.
        val numbers = KeyLayout(KeyLayout.Page.NUMBERS, 390.0, 248.0, emptyMap(), cheonjiin = true)
        assertEquals(4, numbers.rows.size)
        // 천지인이 꺼져 있으면 글자 자판도 쿼티다.
        val qwerty = KeyLayout(KeyLayout.Page.LETTERS, 390.0, 248.0)
        assertEquals(4, qwerty.rows.size)
        assertEquals(Key.Char('q'), qwerty.rows[0][0].key)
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
