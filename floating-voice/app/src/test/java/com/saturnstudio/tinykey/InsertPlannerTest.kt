package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Test

class InsertPlannerTest {
    @Test fun insertsAtCursorWithoutOverwritingTheRest() {
        val r = InsertPlanner.insert("안녕하세요 반갑습니다", start = 6, end = 6, insert = "정말 ")
        assertEquals("안녕하세요 정말 반갑습니다", r.text)
        assertEquals(9, r.cursor)
    }

    @Test fun replacesTheSelectedRange() {
        val r = InsertPlanner.insert("내일 몇 시에 만날까?", start = 3, end = 6, insert = "세 시")
        assertEquals("내일 세 시에 만날까?", r.text)
        assertEquals(6, r.cursor)
    }

    @Test fun unknownSelectionAppendsAtTheEnd() {
        val r = InsertPlanner.insert("메모: ", start = -1, end = -1, insert = "우유 사기")
        assertEquals("메모: 우유 사기", r.text)
        assertEquals(r.text.length, r.cursor)
    }

    @Test fun emptyFieldGetsJustTheSentence() {
        val r = InsertPlanner.insert("", start = 0, end = 0, insert = "테스트")
        assertEquals("테스트", r.text)
        assertEquals(3, r.cursor)
    }

    @Test fun endBeforeStartIsTreatedAsACursor() {
        val r = InsertPlanner.insert("가나다", start = 2, end = 0, insert = "X")
        assertEquals("가나X다", r.text)
    }

    @Test fun startPastTheEndAppends() {
        val r = InsertPlanner.insert("AB", start = 99, end = 99, insert = "C")
        assertEquals("ABC", r.text)
        assertEquals(3, r.cursor)
    }

    @Test fun selectionAtTheEndReplacesTail() {
        val r = InsertPlanner.insert("오늘 회의", start = 3, end = 5, insert = "저녁")
        assertEquals("오늘 저녁", r.text)
    }

    @Test fun insertingNothingKeepsTheText() {
        val r = InsertPlanner.insert("그대로", start = 2, end = 2, insert = "")
        assertEquals("그대로", r.text)
        assertEquals(2, r.cursor)
    }
}
