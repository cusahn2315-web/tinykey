package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPlacementTest {
    private val sw = 1080
    private val sh = 2400
    private val bw = 242      // 88dp at density 2.75
    private val bh = 209      // 76dp at density 2.75
    private val minTop = 80   // status bar

    @Test fun defaultSitsTenDpAboveKeyboardOnTheRight() {
        val (x, y) = OverlayPlacement.defaultPosition(sw, sh, bw, bh, keyboardTop = 1500, gapPx = 28, marginEndPx = 33, minTop = minTop)
        assertEquals(sw - bw - 33, x)
        assertEquals(1500 - bh - 28, y)
    }

    @Test fun defaultIsClampedBelowStatusBarWhenKeyboardIsNearTheTop() {
        val (_, y) = OverlayPlacement.defaultPosition(sw, sh, bw, bh, keyboardTop = 150, gapPx = 28, marginEndPx = 33, minTop = minTop)
        assertEquals(minTop, y)
    }

    @Test fun savedPositionOnTopOfTheKeyboardIsUsedAsIs() {
        // The user dragged the button over the keyboard rows / enter key: keep that exact spot.
        val saved = 700 to 2100
        val pos = OverlayPlacement.restore(saved, sw, sh, bw, bh, keyboardTop = 1500, gapPx = 28, marginEndPx = 33, minTop = minTop)
        assertEquals(saved, pos)
    }

    @Test fun savedPositionAboveKeyboardIsUsedAsIs() {
        val saved = 120 to 900
        val pos = OverlayPlacement.restore(saved, sw, sh, bw, bh, keyboardTop = 1500, gapPx = 28, marginEndPx = 33, minTop = minTop)
        assertEquals(saved, pos)
    }

    @Test fun noSavedPositionFallsBackToDefaultAboveKeyboard() {
        val pos = OverlayPlacement.restore(null, sw, sh, bw, bh, keyboardTop = 1500, gapPx = 28, marginEndPx = 33, minTop = minTop)
        assertEquals((sw - bw - 33) to (1500 - bh - 28), pos)
    }

    @Test fun savedPositionIsClampedBackOnScreenAfterRotation() {
        // Saved on a tall portrait screen, reopened on a wide landscape one.
        val pos = OverlayPlacement.restore(2300 to 2200, screenWidth = 2400, screenHeight = 1080, buttonWidth = bw, buttonHeight = bh,
            keyboardTop = 700, gapPx = 28, marginEndPx = 33, minTop = minTop)
        assertEquals(2400 - bw, pos.first)
        assertEquals(1080 - bh, pos.second)
    }

    @Test fun negativeCoordinatesClampToTheScreenTopAndLeft() {
        val (x, y) = OverlayPlacement.clamp(-50, -200, sw, sh, bw, bh, minTop)
        assertEquals(0, x)
        assertEquals(minTop, y)
    }

    @Test fun anywhereBetweenStatusBarAndBottomIsAllowed() {
        for (y in listOf(minTop, 1000, 1500, sh - bh)) {
            val (_, cy) = OverlayPlacement.clamp(300, y, sw, sh, bw, bh, minTop)
            assertEquals(y, cy)
        }
    }

    @Test fun buttonWidthIsAboutThirtyPercentOfTinykeysCapsule() {
        // tinykey's capsule on a 1043 px screenshot was ~736 px wide (70.6 % of the screen).
        // 88 dp at density 2.75 = 242 px; on a 360 dp wide phone that is 24.4 % of width, ~30 % of the old 736.
        val (w, h) = OverlayPlacement.size(1080, 2.75f)
        assertEquals(242, w)
        assertEquals(209, h)
        assertTrue(w in 216..248)   // 78~90dp
        assertTrue(h in 195..220)   // 72~80dp (tall like an enter key)
    }

    @Test fun veryNarrowScreenKeepsAMargin() {
        val (w, _) = OverlayPlacement.size(200, 2.75f)
        assertTrue(w <= 200 - 44)
    }
}
