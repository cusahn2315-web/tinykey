package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A text field that behaves like an InputConnection: composing text is replaced whole. */
private class TenKeyField : TypingTarget {
    var text = StringBuilder()
    var open = ""
    override val before get() = text.toString() + open
    override fun insert(text: String) { check(open.isEmpty()) { "insert would replace '$open'" }; this.text.append(text) }
    override fun compose(done: String, open: String) { text.append(done); this.open = open }
    override fun finishComposing() { text.append(open); open = "" }
    override fun deleteBackward() { finishComposing(); if (text.isNotEmpty()) text.deleteAt(text.length - 1) }
    override fun replaceLast(text: String) { deleteBackward(); insert(text) }
}

/**
 * 천지인 조합 엔진과 타이퍼 통합 테스트.
 * 표기: 모음 획은 ㅣ ㆍ ㅡ, 자음 키는 ㄱ ㄴ ㄷ ㅂ ㅅ ㅈ ㅇ, '/' = 잠깐 쉼(순환 끊김), ' ' = 띄어쓰기(조합 끝), '<' = 지우기, '|' = 조합 끝.
 */
class CheonjiinTest {
    private var time = 0L
    private val field = TenKeyField()
    private val typer = Typer(field) { time }.apply { cheonjiin = true }

    private fun press(keys: String, typer: Typer = this.typer) = keys.forEach { c ->
        time += 100
        when (c) {
            'ㄱ' -> typer.consonant(Cheonjiin.Consonant.G)
            'ㄴ' -> typer.consonant(Cheonjiin.Consonant.N)
            'ㄷ' -> typer.consonant(Cheonjiin.Consonant.D)
            'ㅂ' -> typer.consonant(Cheonjiin.Consonant.B)
            'ㅅ' -> typer.consonant(Cheonjiin.Consonant.S)
            'ㅈ' -> typer.consonant(Cheonjiin.Consonant.J)
            'ㅇ' -> typer.consonant(Cheonjiin.Consonant.O)
            'ㅣ' -> typer.stroke(Cheonjiin.Stroke.I)
            'ㆍ' -> typer.stroke(Cheonjiin.Stroke.DOT)
            'ㅡ' -> typer.stroke(Cheonjiin.Stroke.EU)
            '/' -> time += 1000
            ' ' -> { time += 500; typer.space() }
            '<' -> typer.backspace()
            '|' -> typer.finish()
            else -> error("모르는 키 $c")
        }
    }

    private fun typed(keys: String): String { press(keys); return field.before }

    /** 빈 입력칸에 [keys]만 치고 그 결과. */
    private fun one(keys: String): String {
        val f = TenKeyField()
        press(keys, Typer(f) { time }.apply { cheonjiin = true })
        return f.before
    }

    // 모음 21자

    @Test fun everyVowel() {
        val cases = listOf(
            "ㄱㅣㆍ" to "가", "ㄱㅣㆍㆍ" to "갸", "ㄱㆍㅣ" to "거", "ㄱㆍㆍㅣ" to "겨",
            "ㄱㆍㅡ" to "고", "ㄱㆍㆍㅡ" to "교", "ㄱㅡㆍ" to "구", "ㄱㅡㆍㆍ" to "규",
            "ㄱㅡ" to "그", "ㄱㅣ" to "기", "ㄱㅣㆍㅣ" to "개", "ㅇㅣㆍㆍㅣ" to "얘",
            "ㄱㆍㅣㅣ" to "게", "ㅇㆍㆍㅣㅣ" to "예", "ㄱㆍㅡㅣ" to "괴", "ㄱㆍㅡㅣㆍ" to "과",
            "ㅇㆍㅡㅣㆍㅣ" to "왜", "ㅇㅡㆍㅣ" to "위", "ㅇㅡㆍㆍㅣ" to "워", "ㅇㅡㆍㆍㅣㅣ" to "웨",
            "ㅇㅡㅣ" to "의",
        )
        for ((keys, expected) in cases) assertEquals("$keys", expected, one(keys))
    }

    // 낱말

    @Test fun words() {
        val cases = listOf(
            "ㅅㅅㅣㆍㄴㄱㅡㆍㄱ" to "한국",
            "ㅅㅅㅣㆍㄱ/ㄱㆍㆍㅡ" to "학교",
            "ㅅㅅㅣㆍㄱㄱㆍㆍㅡ" to "하쿄",
            "ㄱㅣㆍㄱㅣ" to "가기",
            "ㄷㅣㆍㄴㄴㄱ" to "닭",
            "ㄷㅣㆍㄴㄴㄱㅣ" to "달기",
            "ㅇㆍㅣㅂㅅㄷㅣㆍ" to "없다",
            "ㅇㅡㅣㅅㅣㆍ" to "의사",
            "ㄱㅣㆍㄷㄷ" to "같",
            "ㄱㅣㆍㄷㄷㄷ" to "가ㄸ",
            "ㄱㅣㆍㄷㄷㄷㅣㆍ" to "가따",
            "ㄱㅣㆍㄷㄷㄷㄷ" to "갇",
            "ㅇㅣㅅㅅㅅ/ㄷㅣㆍ" to "있다",
            "ㅈㆍㅡㅅㅅㅇㅣㆍ" to "좋아",
            "ㄱㆍㅡㅣㆍㅣㄴㅈㅈㅣㆍㄴㅅㅅㅇㅣㆍ" to "괜찮아",
            "ㅇㅇㅡㆍㆍㅣ" to "뭐",
            "ㄱㄱㄱ" to "ㄲ",
            "ㄱㄱㄱㄱ" to "ㄱ",
            "ㄱ/ㄱ" to "ㄱㄱ",
            "ㄱㅣㆍㄱㆍ" to "가ㄱㆍ",
            "ㄱㅣㆍㄱㆍㅣ" to "가거",
            "ㄱㅣㆍㄱㆍㆍㅡ" to "가교",
            "ㆍ" to "ㆍ",
            "ㆍㆍ" to "‥",
            "ㆍㆍㆍ" to "ㆍ",
            "ㄱㅣㆍㅡ" to "가ㅡ",
            "ㄴㄴㅣㆍㅇㅇ" to "람",
            "ㅂㅂㅣ" to "피",
            "ㅂㅂㅂㅣ" to "삐",
        )
        for ((keys, expected) in cases) assertEquals("$keys", expected, one(keys))
    }

    // 지우기

    @Test fun backspaceRewindsKeystrokes() {
        assertEquals("가기", typed("ㄱㅣㆍㄱㅣ"))
        assertEquals("각", typed("<"))
        assertEquals("가", typed("<"))
        assertEquals("기", typed("<"))
        assertEquals("ㄱ", typed("<"))
        assertEquals("", typed("<"))
    }

    @Test fun backspaceRemovesWholeCycledConsonant() {
        assertEquals("갘", typed("ㄱㅣㆍㄱㄱ"))
        assertEquals("가", typed("<"))
    }

    @Test fun backspaceRewindsVowelStrokeByStroke() {
        assertEquals("워", typed("ㅇㅡㆍㆍㅣ"))
        assertEquals("유", typed("<"))
        assertEquals("우", typed("<"))
    }

    @Test fun backspaceAfterSpaceDeletesText() {
        press("ㄱㅣㆍ ")
        assertEquals("가 ", field.before)
        press("<")
        assertEquals("가", field.before)
        press("<")
        assertEquals("", field.before)
    }

    @Test fun spaceCommitsTheWord() {
        assertEquals("가 나", typed("ㄱㅣㆍ ㄴㅣㆍ"))
    }

    @Test fun finishKeepsTextAndStartsFresh() {
        assertEquals("가기", typed("ㄱㅣㆍ|ㄱㅣ"))
        assertEquals("가", typed("<<"))
    }

    @Test fun cycleRestartsAfterOtherKey() {
        assertEquals("각", typed("ㄱㅣㆍㄱ"))
        assertEquals("가긱", typed("ㅣㄱ"))
    }

    // 다른 자판과의 경계

    @Test fun englishStaysQwerty() {
        press("ㄱㅣㆍ")
        typer.switchLanguage()
        assertFalse(typer.hangul)
        assertEquals("가", field.before)
        typer.letter('a', Pt())
        assertEquals("가a", field.before)
        typer.switchLanguage()
        assertTrue(typer.hangul)
        assertEquals("가a나", typed("ㄴㅣㆍ"))
    }

    @Test fun twoSetIsUntouchedWhenCheonjiinIsOff() {
        val target = TenKeyField()
        val plain = Typer(target) { time }
        plain.letter('d', Pt())
        plain.letter('k', Pt())
        plain.letter('s', Pt())
        assertEquals("안", target.before)
        assertTrue(plain.composing)              // 두벌식은 마지막 음절이 조합 중이다
        plain.finish()
        assertFalse(plain.composing)
    }

    @Test fun symbolsAndSpacesCommitCheonjiin() {
        press("ㄱㅣㆍ")
        typer.symbol(",")
        assertEquals("가,", field.before)
        assertFalse(typer.composing)
    }

    // `.,?!` 키

    @Test fun punctuationCyclesAndCommitsTheOpenSyllable() {
        val f = TenKeyField()
        val t = Typer(f) { time }.apply { cheonjiin = true }
        press("ㄱㅣㆍ", t)                 // 가 (아직 조합 중)
        time += 100
        t.punctuation()
        assertEquals("가.", f.before)
        assertFalse(t.composing)
        time += 100
        t.punctuation()
        assertEquals("가,", f.before)
        time += 100
        t.punctuation()
        assertEquals("가?", f.before)
        time += 100
        t.punctuation()
        assertEquals("가!", f.before)
        time += 100
        t.punctuation()
        assertEquals("가.", f.before)     // 다시 처음으로 돈다
    }

    @Test fun punctuationStartsOverAfterAPauseOrAnotherKey() {
        val f = TenKeyField()
        val t = Typer(f) { time }.apply { cheonjiin = true }
        time += 100; t.punctuation()
        time += 100; t.punctuation()
        assertEquals(",", f.before)       // 두 번째 누름은 앞의 . 을 바꾼다
        time += 1000                      // 쉼이 지나면 다시 . 부터
        t.punctuation()
        assertEquals(",.", f.before)
        time += 100
        t.consonant(Cheonjiin.Consonant.N)
        t.stroke(Cheonjiin.Stroke.I)
        t.stroke(Cheonjiin.Stroke.DOT)
        t.punctuation()                   // 다른 키 다음에는 음절을 확정하고 새 .
        assertEquals(",.나.", f.before)
    }

    @Test fun punctuationBackspaceRemovesIt() {
        val f = TenKeyField()
        val t = Typer(f) { time }.apply { cheonjiin = true }
        time += 100
        t.punctuation()
        assertEquals(".", f.before)
        t.backspace()
        assertEquals("", f.before)
    }

    @Test fun doesNotReactToCheonjiinKeysOutsideKorean() {
        typer.switchLanguage()
        typer.consonant(Cheonjiin.Consonant.G)
        typer.stroke(Cheonjiin.Stroke.I)
        assertEquals("", field.before)
        assertFalse(typer.composing)
    }

    // 긴 조합·쉼

    @Test fun longCheonjiinRunSurvivesAPauseAndKeepsRewinding() {
        val f = TenKeyField()
        val t = Typer(f) { time }.apply { cheonjiin = true }
        repeat(21) { press("ㄱㅣㆍ", t) }
        assertEquals("가".repeat(21), f.before)
        time += 1000                              // 600ms 넘는 쉼
        press("ㅣ", t)                             // 앱이 조합을 그대로 뒀으니 앞 음절에 이어 획을 더한다: 가 → 개
        assertEquals("가".repeat(20) + "개", f.before)
        t.backspace()
        assertEquals("가".repeat(21), f.before)       // 한 획만 되감긴다
    }

    @Test fun runLongerThanTheLookBackWindowSurvivesAPause() {
        // 실제 Field.before는 getTextBeforeCursor(64)라 64자까지만 본다: 64자보다 긴 한 조합도 쉼 뒤에 이어진다.
        val f = TenKeyField()
        val windowed = object : TypingTarget by f { override val before: String? get() = f.before?.takeLast(64) }
        val t = Typer(windowed) { time }.apply { cheonjiin = true }
        repeat(30) { press("ㄱㅣㆍ", t) }          // 30자: 64자 창보다 긴 한 조합
        assertEquals("가".repeat(30), f.before)
        time += 1000
        press("ㅣ", t)                             // 쉼 뒤에도 앞 음절의 획이 이어진다: 가 → 개
        assertEquals("가".repeat(29) + "개", f.before)
        t.backspace()
        assertEquals("가".repeat(30), f.before)
    }

    @Test fun aSentCheonjiinWordDoesNotComeBack() {
        press("ㄱㅣㆍ")
        field.open = ""; field.text.clear()        // 앱이 보내고 입력칸을 비웠다
        time += 1000
        press("ㄴㅣㆍ")
        assertEquals("나", field.before)
        assertTrue(typer.composing)
    }
}
