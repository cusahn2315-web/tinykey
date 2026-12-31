package com.saturnstudio.tinykey

import kotlin.math.abs

/** The text field, as far as typing is concerned (an InputConnection; a string in tests). */
interface TypingTarget {
    /** Text before the cursor, the open syllable included, if the app tells. */
    val before: String?

    fun insert(text: String)

    /** Replaces the open syllable: [done] is final, [open] can still change. */
    fun compose(done: String, open: String)

    /** The open syllable stays as it is. */
    fun finishComposing()

    fun deleteBackward()

    /** Puts [text] in the place of the last character. */
    fun replaceLast(text: String)
}

/** Turns key taps into text (Hangul composition, shift, sentence capitals) and learns from corrections. */
class Typer(private val target: TypingTarget, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    enum class Shift { OFF, ON, LOCK }

    var hangul = true
    var cheonjiin = false                // 한글을 천지인 10키로 친다 (English는 그대로 쿼티)
    var capitals = true                  // the field wants sentences to start with a capital
    var learning = true
    var shift = Shift.OFF
        private set
    var fit = TouchFit()
    private var fitChanged = false

    private var jamo = listOf<Char>()    // the syllable being composed
    private val cheon = Cheonjiin.Engine()  // 천지인으로 치는 동안의 조합
    private var composed = ""            // ... as it stands in the text
    private var editedAt = LONG_AGO
    private var spaceAt = LONG_AGO
    private var shiftAt = LONG_AGO
    private var punctAt = LONG_AGO
    private var punctIndex = -1
    private var autoShift = false

    private class Tap(val key: Char, val at: Pt)

    /** The last letter tap, kept until the next key shows whether it was meant. */
    private var lastTap: Tap? = null
    private var regretted: Tap? = null

    val composing get() = cheon.composing || jamo.isNotEmpty()

    // keys

    /** [at]: where in the key the thumb landed; null when it slid there from another key. */
    fun letter(key: Char, at: Pt?) {
        learn(key, at)
        dropStaleComposition()
        if (hangul) {
            write(jamo + Hangul.jamo(key, shift != Shift.OFF))
        } else {
            finish()
            insert(if (shift == Shift.OFF) key.toString() else key.uppercase())
        }
        if (shift == Shift.ON) { shift = Shift.OFF; autoShift = false }
    }

    /** 천지인 자음 키. 짧은 사이에 이어 누르면 그 키의 다음 자음으로 바뀐다. */
    fun consonant(key: Cheonjiin.Consonant) {
        if (!cheonjiin || !hangul) return
        dropStaleComposition()
        cheon.consonant(key, now())
        writeCheonjiin()
    }

    /** 천지인 모음 획 (ㅣ ㆍ ㅡ). */
    fun stroke(stroke: Cheonjiin.Stroke) {
        if (!cheonjiin || !hangul) return
        dropStaleComposition()
        cheon.stroke(stroke, now())
        writeCheonjiin()
    }

    fun symbol(s: String) {
        settleTap()
        finish()
        insert(s)
        updateCapitals()
    }

    /**
     * 천지인 `.,?!` 키. 조합 중인 음절을 먼저 확정하고 `.`를 넣는다. 짧은 사이에 다시 누르면
     * `.` → `,` → `?` → `!` → `.` 로 바뀌고, 사이가 지나거나 다른 글자가 들어오면 다시 `.`부터.
     */
    fun punctuation() {
        settleTap()
        finish()
        val t = now()
        val last = target.before?.lastOrNull()
        if (t - punctAt in 0..PUNCT_PAUSE && punctIndex >= 0 && last == PUNCT[punctIndex]) {
            punctIndex = (punctIndex + 1) % PUNCT.size
            target.replaceLast(PUNCT[punctIndex].toString())
        } else {
            punctIndex = 0
            insert(".")
        }
        punctAt = t
        editedAt = t
        updateCapitals()
    }

    fun space() {
        settleTap()
        finish()
        // Two quick spaces after a word end the sentence.
        val t = if (now() - spaceAt < 350) target.before else null
        if (t != null && t.endsWith(" ") && t.dropLast(1).lastOrNull()?.isLetterOrDigit() == true) {
            target.replaceLast(". ")
            editedAt = now()
            spaceAt = LONG_AGO
        } else {
            insert(" ")
            spaceAt = now()
        }
        updateCapitals()
    }

    /** Enter in a field with an action (send, search ...), or anything else that ends the typing. */
    fun done() {
        settleTap()
        finish()
    }

    fun backspace() {
        regretted = lastTap
        lastTap = null
        dropStaleComposition()
        if (cheon.composing) {
            if (cheon.backspace()) writeCheonjiin()
            else { cheon.clear(); target.deleteBackward(); editedAt = now() }
        } else if (jamo.isNotEmpty()) {
            write(jamo.dropLast(1))
        } else {
            target.deleteBackward()
            editedAt = now()
        }
        updateCapitals()
    }

    fun tapShift() {
        val t = now()
        shift = when {
            shift == Shift.ON && t - shiftAt < 350 && !autoShift -> Shift.LOCK
            shift == Shift.OFF -> Shift.ON
            else -> Shift.OFF
        }
        autoShift = false
        shiftAt = t
    }

    fun switchLanguage() {
        settleTap()
        finish()
        hangul = !hangul
        shift = Shift.OFF
        updateCapitals()
    }

    /** The syllable is done: something else is typed, or the cursor went elsewhere. */
    fun finish() {
        if (cheon.composing || jamo.isNotEmpty()) target.finishComposing()
        forgetSyllable()
    }

    /** The field changed, or the keyboard went away. */
    fun reset() {
        forgetSyllable()
        lastTap = null
        regretted = null
        punctIndex = -1
        punctAt = LONG_AGO
        shift = Shift.OFF
        autoShift = false
        updateCapitals()
    }

    fun updateCapitals() {
        if (hangul || !capitals || shift == Shift.LOCK) return
        val t = target.before ?: ""
        val start = t.isEmpty() || t.endsWith("\n") || listOf(". ", "? ", "! ").any(t::endsWith)
        if (start) {
            if (shift == Shift.OFF) { shift = Shift.ON; autoShift = true }
        } else if (autoShift) {
            shift = Shift.OFF
            autoShift = false
        }
    }

    /** What was learned since the last call, if anything. */
    fun takeFit(): TouchFit? = if (fitChanged) fit.also { fitChanged = false } else null

    // composition

    private fun write(next: List<Char>) {
        val parts = Hangul.syllables(next)
        val open = parts.lastOrNull()?.text?.toString() ?: ""
        target.compose(parts.dropLast(1).joinToString("") { it.text.toString() }, open)
        jamo = next.takeLast(parts.lastOrNull()?.count ?: 0)
        composed = open
        editedAt = now()
    }

    private fun insert(s: String) {
        target.insert(s)
        editedAt = now()
    }

    private fun forgetSyllable() {
        jamo = emptyList()
        composed = ""
        cheon.clear()
    }

    /**
     * 천지인 조합은 통째로 조합 중인 글로 올린다: 지우기가 앞 음절까지 되감기고, 뒤에 오는 획이 앞 음절을 이어 바꾸려면
     * (가 + ㅣ = 개) 그것들이 아직 조합 안에 있어야 한다. 조합은 낱말 하나(공백·문장부호·줄바꿈·언어 전환에서 끝)로 묶인다.
     */
    private fun writeCheonjiin() {
        val open = cheon.text
        target.compose("", open)
        composed = open
        editedAt = now()
    }

    /**
     * The app may have emptied the field since (a message was sent). While typing fast its reports lag, so they only
     * count after a pause; apps that never report anything are taken at our word.
     */
    private fun dropStaleComposition() {
        if (!composing || now() - editedAt <= 600) return
        val t = target.before ?: return
        // [before]는 64자까지만 보므로 긴 조합은 끝부분만 맞춰 본다.
        if (t.isEmpty() || !t.endsWith(composed.takeLast(t.length))) finish()
    }

    // learning

    /**
     * A tap that was not deleted was meant. One that was deleted and replaced by a neighboring key was meant for that
     * neighbor: the keyboard was wrong, not the thumb.
     */
    private fun learn(key: Char, at: Pt?) {
        settleTap()
        val r = regretted
        val d = if (r != null && r.key != key) step(key, r.key) else null
        if (r != null && d != null && abs(d.x) <= 1.1 && abs(d.y) <= 1) add(key, Pt(r.at.x + d.x, r.at.y + d.y))
        regretted = null
        lastTap = at?.let { Tap(key, it) }
    }

    private fun settleTap() {
        lastTap?.let { add(it.key, it.at) }
        lastTap = null
    }

    private fun add(key: Char, at: Pt) {
        if (!learning) return
        fit = fit.with(key, at)
        fitChanged = true
    }

    private companion object {
        const val LONG_AGO = Long.MIN_VALUE / 2
        const val PUNCT_PAUSE = 800L
        val PUNCT = charArrayOf('.', ',', '?', '!')

        /** From one letter key to another, in key sizes. */
        fun step(a: Char, b: Char): Pt? {
            fun place(c: Char): Pt? {
                listOf("qwertyuiop" to 0.0, "asdfghjkl" to 0.5, "zxcvbnm" to 1.5).forEachIndexed { y, (row, x0) ->
                    val i = row.indexOf(c)
                    if (i >= 0) return Pt(x0 + i, y.toDouble())
                }
                return null
            }
            val p = place(a) ?: return null
            val q = place(b) ?: return null
            return Pt(q.x - p.x, q.y - p.y)
        }
    }
}
