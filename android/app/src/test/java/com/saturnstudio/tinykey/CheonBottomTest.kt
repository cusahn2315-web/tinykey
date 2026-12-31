package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 천지인 자판 아래 여백 계산.
 * 기준: 삼성 One UI 천지인 스크린샷(1043×2048) — 키판 4줄 바닥 y=2012, 화면 맨 아래까지 36px(화면 너비의 0.0345).
 */
class CheonBottomTest {
    @Test fun minimumGapFollowsSamsungScreenshotRatio() {
        assertEquals(36, cheonBottomMin(1043))     // 36px / 1043px
        assertEquals(38, cheonBottomMin(1080))     // 37.26 → 38
        assertEquals(37, cheonBottomMin(1056))     // 384dp 폭 × 2.75 = 1056px → 36.43 → 37
        assertEquals(0, cheonBottomMin(0))
    }

    @Test fun zeroInsetPutsTheFourthRowAt2012() {
        // 제스처 바가 숨겨져 inset이 0으로 잡히는 삼성 폰: 아래 2dp 패딩(이 폭의 화면에서 5px)을 빼고 31px을 더 비운다.
        val distanceFromBottom = 1043.let { w ->
            val lettersPadPx = 5
            cheonBottomPadding(w, bottomInset = 0, lettersPad = lettersPadPx) + lettersPadPx
        }
        assertEquals(36, distanceFromBottom)
        assertEquals(2012, 2048 - distanceFromBottom)
    }

    @Test fun zeroLettersPadStillLeavesTheFullMinimum() {
        assertEquals(36, cheonBottomPadding(1043, bottomInset = 0, lettersPad = 0))
        assertEquals(38, cheonBottomPadding(1080, bottomInset = 0, lettersPad = 0))
    }

    @Test fun threeButtonNavBarIsNotDoubled() {
        val bar = 132                                  // 3버튼 내비게이션 바 48dp × 2.75
        val pad = cheonBottomPadding(1043, bottomInset = bar, lettersPad = 5)
        assertEquals(bar, pad)                         // maxOf(132, 36-5) = 132, 36을 더 얹지 않는다
        assertTrue(pad + 5 >= cheonBottomMin(1043))
    }

    @Test fun smallInsetIsRaisedToTheCheonGap() {
        val pad = cheonBottomPadding(1043, bottomInset = 12, lettersPad = 5)
        assertEquals(31, pad)                          // maxOf(12, 31)
        assertEquals(36, pad + 5)
    }

    @Test fun cheonBodyKeepsBoardHeightAndToolbar() {
        // 키판 높이 = 화면 너비 × 0.714, 그 위 도구 줄 52dp. 아래 여백은 본체 높이 바깥에 더해진다.
        for ((widthPx, density) in listOf(1043 to 2.75f, 1080 to 2.8125f, 1056 to 2.75f)) {
            val bodyDp = keyboardBodyDp(widthPx, density, cheon = true, sideways = false, big = false)
            assertEquals(widthPx / density * 0.714 + 52, bodyDp, 1e-6)
            assertEquals(widthPx / density * 0.714, bodyDp - 52, 1e-6)
        }
        assertEquals(240.0, keyboardBodyDp(2048, 2.75f, cheon = true, sideways = true, big = false), 0.0)
        assertEquals(264.0, keyboardBodyDp(1043, 2.75f, cheon = false, sideways = false, big = false), 0.0)
        assertEquals(208.0, keyboardBodyDp(2048, 2.75f, cheon = false, sideways = true, big = false), 0.0)
        assertEquals(226.0, keyboardBodyDp(1043, 2.75f, cheon = false, sideways = false, big = true), 0.0)
        assertEquals(190.0, keyboardBodyDp(2048, 2.75f, cheon = false, sideways = true, big = true), 0.0)
    }
}
