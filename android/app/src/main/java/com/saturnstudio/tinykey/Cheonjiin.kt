package com.saturnstudio.tinykey

/**
 * 천지인(10키) 한글 조합.
 *
 * 모음은 ㅣ·ㆍ·ㅡ 세 획을 이어 눌러 만들고(ㅣㆍ=ㅏ, ㆍㅣ=ㅓ, ㆍㅡ=ㅗ, ㅡㆍ=ㅜ …), 자음은 일곱 키
 * (ㄱㅋㄲ, ㄴㄹ, ㄷㅌㄸ, ㅂㅍㅃ, ㅅㅎㅆ, ㅈㅊㅉ, ㅇㅁ)를 짧은 사이에 이어 누르면 다음 글자로 바뀐다.
 * 받침은 모음을 만든 뒤 자음 키로 붙이고, 받침 뒤에 모음이 오면 받침이 다음 음절의 첫 자음으로 넘어간다.
 */
object Cheonjiin {
    /** 모음 획. 키에 그려지는 글자 그대로다. */
    enum class Stroke(val c: Char) {
        I('ㅣ'), DOT('ㆍ'), EU('ㅡ')
    }

    /** 자음 키. [cycle]을 이어 누르면 한 글자씩 넘어가고 끝나면 처음으로 돌아온다. */
    enum class Consonant(val cycle: String, val label: String) {
        G("ㄱㅋㄲ", "ㄱㅋ"), N("ㄴㄹ", "ㄴㄹ"), D("ㄷㅌㄸ", "ㄷㅌ"), B("ㅂㅍㅃ", "ㅂㅍ"),
        S("ㅅㅎㅆ", "ㅅㅎ"), J("ㅈㅊㅉ", "ㅈㅊ"), O("ㅇㅁ", "ㅇㅁ");

        /** [taps]번째 누름(1부터)의 자음. */
        fun at(taps: Int): Char = cycle[(taps - 1) % cycle.length]
    }

    /** 획 순서 → 모음. 천지인 자판의 모든 현대 모음 21자. */
    private val VOWELS = mapOf(
        "ㅣ" to 'ㅣ', "ㅣㆍ" to 'ㅏ', "ㅣㆍㆍ" to 'ㅑ', "ㅣㆍㅣ" to 'ㅐ', "ㅣㆍㆍㅣ" to 'ㅒ',
        "ㆍㅣ" to 'ㅓ', "ㆍㆍㅣ" to 'ㅕ', "ㆍㅣㅣ" to 'ㅔ', "ㆍㆍㅣㅣ" to 'ㅖ',
        "ㆍㅡ" to 'ㅗ', "ㆍㆍㅡ" to 'ㅛ', "ㆍㅡㅣ" to 'ㅚ', "ㆍㅡㅣㆍ" to 'ㅘ', "ㆍㅡㅣㆍㅣ" to 'ㅙ',
        "ㅡㆍ" to 'ㅜ', "ㅡㆍㆍ" to 'ㅠ', "ㅡㆍㅣ" to 'ㅟ', "ㅡㆍㆍㅣ" to 'ㅝ', "ㅡㆍㆍㅣㅣ" to 'ㅞ',
        "ㅡ" to 'ㅡ', "ㅡㅣ" to 'ㅢ',
    )

    /** 아직 모음이 되지 않은 획 (ㆍ 하나, ㆍ 둘)의 표시. ㆍ 셋은 다시 ㆍ 하나로 돌아간다. */
    private val PENDING = mapOf("ㆍ" to "ㆍ", "ㆍㆍ" to "‥")

    private const val CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
    private const val JUNG = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
    private const val JONG = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"     // 첫 글자는 받침 없음
    private val COMPOUND_FINALS = mapOf(
        "ㄱㅅ" to 'ㄳ', "ㄴㅈ" to 'ㄵ', "ㄴㅎ" to 'ㄶ', "ㄹㄱ" to 'ㄺ', "ㄹㅁ" to 'ㄻ', "ㄹㅂ" to 'ㄼ',
        "ㄹㅅ" to 'ㄽ', "ㄹㅌ" to 'ㄾ', "ㄹㅍ" to 'ㄿ', "ㄹㅎ" to 'ㅀ', "ㅂㅅ" to 'ㅄ',
    )

    private fun finalsOf(finals: List<Char>): Char? = when (finals.size) {
        0 -> null
        1 -> finals[0].takeIf { JONG.indexOf(it) > 0 }
        2 -> COMPOUND_FINALS["${finals[0]}${finals[1]}"]
        else -> null
    }

    /** 한 음절을 만드는 중인 상태: 첫 자음, 모음 획, 받침 자음들. */
    private data class Syllable(val initial: Char? = null, val strokes: List<Char> = emptyList(), val finals: List<Char> = emptyList()) {
        val isEmpty get() = initial == null && strokes.isEmpty()
        val strokeKey get() = strokes.joinToString("")
        val vowel: Char? get() = VOWELS[strokeKey]

        /** 지금 모습. 모음이 아직 안 됐으면 획을 그대로 보여 준다. */
        val text: String
            get() {
                val v = vowel
                if (initial != null && v != null) {
                    val f = finalsOf(finals)
                    val t = if (f != null) JONG.indexOf(f) else 0
                    return (0xAC00 + (CHO.indexOf(initial) * 21 + JUNG.indexOf(v)) * 28 + t).toChar().toString()
                }
                return (initial?.toString() ?: "") + (v?.toString() ?: PENDING[strokeKey] ?: "")
            }
    }

    /**
     * 천지인 조합기. 누른 키를 순서대로 들고 있다가 모습을 다시 계산한다. 그래서 지우기가 누른 순서를
     * 거꾸로 되감는다: 모음은 한 획씩(ㅑ → ㅏ), 자음은 순환까지 한 번에(ㅋ → 없음).
     * [cycleWindow] 안에 같은 자음 키를 다시 누르면 다음 자음이 된다.
     */
    class Engine(private val cycleWindow: Long = 800) {
        private sealed interface Tap {
            val at: Long
            data class Stroke(val stroke: Char, override val at: Long) : Tap
            class Consonant(val key: Cheonjiin.Consonant, var taps: Int, override var at: Long) : Tap
        }

        private val taps = mutableListOf<Tap>()
        private var done = ""
        private var current = Syllable()

        /** 마지막으로 조합을 끝낸 뒤 지금까지 누른 키가 만든 글자. */
        val text: String get() = done + current.text
        val composing: Boolean get() = taps.isNotEmpty()

        fun consonant(key: Cheonjiin.Consonant, at: Long) {
            val last = taps.lastOrNull()
            if (last is Tap.Consonant && last.key == key && at - last.at in 0..cycleWindow) {
                last.taps++
                last.at = at
            } else {
                taps += Tap.Consonant(key, 1, at)
            }
            build()
        }

        fun stroke(stroke: Cheonjiin.Stroke, at: Long) {
            taps += Tap.Stroke(stroke.c, at)
            build()
        }

        /** 마지막 키 하나를 되돌린다. 되돌릴 키가 없으면 false. */
        fun backspace(): Boolean {
            if (taps.isEmpty()) return false
            taps.removeAt(taps.lastIndex)
            build()
            return true
        }

        /** 조합을 끝낸다. 글자는 그대로 두고 누른 키만 잊는다. */
        fun clear() {
            taps.clear()
            done = ""
            current = Syllable()
        }

        private fun build() {
            val out = StringBuilder()
            var s = Syllable()
            for (t in taps) when (t) {
                is Tap.Stroke -> s = addStroke(out, s, t.stroke)
                is Tap.Consonant -> s = addConsonant(out, s, t.key.at(t.taps))
            }
            done = out.toString()
            current = s
        }

        private fun addConsonant(out: StringBuilder, s: Syllable, c: Char): Syllable = when {
            s.isEmpty -> Syllable(initial = c)
            // 모음이 있고 받침으로 붙을 수 있으면 받침이 된다 (겹받침 포함).
            s.initial != null && s.vowel != null && finalsOf(s.finals + c) != null -> s.copy(finals = s.finals + c)
            else -> {
                out.append(s.text)
                Syllable(initial = c)
            }
        }

        private fun addStroke(out: StringBuilder, s: Syllable, stroke: Char): Syllable = when {
            // 받침 뒤에 모음이 오면 받침이 다음 음절의 첫 자음으로 넘어간다 (가기 → 각 + ㅣ = 가기).
            s.finals.isNotEmpty() -> {
                val moved = s.finals.last()
                out.append(s.copy(finals = s.finals.dropLast(1)).text)
                Syllable(initial = moved, strokes = listOf(stroke))
            }
            s.strokes.isEmpty() -> s.copy(strokes = listOf(stroke))
            (s.strokes + stroke).joinToString("").let { VOWELS[it] != null || PENDING[it] != null } -> s.copy(strokes = s.strokes + stroke)
            s.strokes == listOf('ㆍ', 'ㆍ') && stroke == 'ㆍ' -> s.copy(strokes = listOf('ㆍ'))
            else -> {
                out.append(s.text)
                Syllable(strokes = listOf(stroke))
            }
        }
    }
}
