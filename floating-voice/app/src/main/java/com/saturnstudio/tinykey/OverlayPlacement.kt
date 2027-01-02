package com.saturnstudio.tinykey

import kotlin.math.roundToInt

/** Where the small floating capsule sits, in screen pixels. Pure Kotlin for unit tests. */
object OverlayPlacement {
    /**
     * v3: the 0.1.1 capsule (88×76dp) × 1.3 so the icon and the hit area are easier for a thumb
     * (114×99dp, same aspect ratio). Kept as constants so the drawing in FloatingTalkButton scales from them.
     */
    const val WIDTH_DP = 114
    const val HEIGHT_DP = 99
    /** How much bigger v3 is than the 0.1.1 capsule; the glyph sizes inside the button follow this. */
    const val SCALE = 1.3
    /** Default gap above the keyboard window and inset from the right edge (before the user drags it). */
    const val GAP_DP = 10
    const val MARGIN_DP = 12

    fun size(screenWidth: Int, density: Float): Pair<Int, Int> {
        val edge = (16 * density).roundToInt()
        val width = minOf((WIDTH_DP * density).roundToInt(), maxOf(screenWidth - edge, 1))
        val height = maxOf((HEIGHT_DP * density).roundToInt(), 1)
        return maxOf(width, 1) to height
    }

    /**
     * Default spot before the user ever drags: right above the keyboard window's top edge (the Samsung
     * keyboard toolbar is part of that window, so this sits [gapPx] above the toolbar), on the right side
     * [marginEndPx] in from the screen edge.
     */
    fun defaultPosition(screenWidth: Int, screenHeight: Int, buttonWidth: Int, buttonHeight: Int,
                        keyboardTop: Int?, gapPx: Int, marginEndPx: Int, minTop: Int): Pair<Int, Int> {
        val x = screenWidth - buttonWidth - marginEndPx
        val y = if (keyboardTop != null) keyboardTop - buttonHeight - gapPx
                else screenHeight - buttonHeight - marginEndPx
        return clamp(x, y, screenWidth, screenHeight, buttonWidth, buttonHeight, minTop)
    }

    /**
     * Keeps the button on screen only: between the bottom of the status bar ([minTop]) and the bottom of
     * the display. Anywhere in between is fine — including on top of the keyboard, its enter key, or above it.
     */
    fun clamp(x: Int, y: Int, screenWidth: Int, screenHeight: Int,
              buttonWidth: Int, buttonHeight: Int, minTop: Int): Pair<Int, Int> {
        val maxX = maxOf(0, screenWidth - buttonWidth)
        val top = maxOf(0, minTop)
        val maxY = maxOf(top, screenHeight - buttonHeight)
        return x.coerceIn(0, maxX) to y.coerceIn(top, maxY)
    }

    /**
     * The last saved absolute position is used exactly (clamped only if it fell off the screen, e.g. after
     * rotation); without a saved position the default above-the-keyboard spot is used.
     */
    fun restore(saved: Pair<Int, Int>?, screenWidth: Int, screenHeight: Int, buttonWidth: Int, buttonHeight: Int,
                keyboardTop: Int?, gapPx: Int, marginEndPx: Int, minTop: Int): Pair<Int, Int> {
        if (saved == null) {
            return defaultPosition(screenWidth, screenHeight, buttonWidth, buttonHeight, keyboardTop, gapPx, marginEndPx, minTop)
        }
        return clamp(saved.first, saved.second, screenWidth, screenHeight, buttonWidth, buttonHeight, minTop)
    }
}
