package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPlacementTest {
    private val sw = 1080
    private val sh = 2400
    private val bw = 314      // 114dp at density 2.75 (0.1.2: 1.3 × the old 88dp)
    private val bh = 272      // 99dp at density 2.75 (0.1.2: 1.3 × the old 76dp)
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

    @Test fun version3ButtonIsThirteenTenthsOfVersion2() {
        // 0.1.1 was 88×76dp; 0.1.2 grows it 1.3× to 114×99dp, keeping the proportions.
        assertEquals(114.0, OverlayPlacement.WIDTH_DP.toDouble(), 0.0)
        assertEquals(99.0, OverlayPlacement.HEIGHT_DP.toDouble(), 0.0)
        assertTrue(OverlayPlacement.WIDTH_DP / 88.0 in 1.25..1.35)
        assertTrue(OverlayPlacement.HEIGHT_DP / 76.0 in 1.25..1.35)
        // Same shape: width/height of the old and new capsule agree within 1 %.
        val oldAspect = 88.0 / 76.0
        val newAspect = OverlayPlacement.WIDTH_DP.toDouble() / OverlayPlacement.HEIGHT_DP
        assertTrue(kotlin.math.abs(newAspect - oldAspect) / oldAspect < 0.01)
    }

    @Test fun buttonSizeInPixelsAtDensity275() {
        val (w, h) = OverlayPlacement.size(1080, 2.75f)
        assertEquals(314, w)   // 114 dp × 2.75 = 313.5 px
        assertEquals(272, h)   // 99 dp × 2.75 = 272.25 px
        assertTrue(w in 300..330)
        assertTrue(h in 260..285)
    }

    @Test fun savedSpotFromTheSmallerVersion2ButtonIsPulledBackOnScreen() {
        // 0.1.1 button (242×209 px) dropped hard against the right edge and the bottom of the screen.
        val oldSaved = (sw - 242) to (sh - 209)
        val pos = OverlayPlacement.restore(oldSaved, sw, sh, bw, bh, keyboardTop = 1500, gapPx = 28, marginEndPx = 33, minTop = minTop)
        assertEquals(sw - bw, pos.first)   // 314 px wide now, so its right edge still ends on screen
        assertEquals(sh - bh, pos.second)
    }

    @Test fun defaultSpotWithTheLargerButtonStillFitsAboveTheKeyboard() {
        val (x, y) = OverlayPlacement.defaultPosition(sw, sh, bw, bh, keyboardTop = 1500, gapPx = 28, marginEndPx = 33, minTop = minTop)
        assertEquals(sw - bw - 33, x)
        assertEquals(1500 - bh - 28, y)
        assertTrue(x >= 0 && y >= minTop)
    }

    @Test fun veryNarrowScreenKeepsAMargin() {
        val (w, _) = OverlayPlacement.size(200, 2.75f)
        assertTrue(w <= 200 - 44)
    }
}
