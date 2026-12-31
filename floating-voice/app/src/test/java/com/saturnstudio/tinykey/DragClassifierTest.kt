package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Test

class DragClassifierTest {
    private val slop = 24f

    @Test fun pressAndReleaseWithinSlopIsAReleaseNotADrag() {
        val g = DragClassifier(slop)
        assertEquals(DragClassifier.Action.START_PRESS, g.down(500f, 1000f))
        assertEquals(DragClassifier.Action.NONE, g.move(510f, 1008f))   // 12.8 px < 24
        assertEquals(DragClassifier.Action.RELEASE_PRESS, g.up(510f, 1008f))
        assertEquals(DragClassifier.Mode.IDLE, g.mode)
    }

    @Test fun movingPastSlopStartsDragAndUpEndsIt() {
        val g = DragClassifier(slop)
        assertEquals(DragClassifier.Action.START_PRESS, g.down(500f, 1000f))
        assertEquals(DragClassifier.Action.DRAG_START, g.move(500f, 1030f))
        assertEquals(DragClassifier.Mode.DRAGGING, g.mode)
        assertEquals(DragClassifier.Action.DRAG_MOVE, g.move(470f, 1060f))
        assertEquals(DragClassifier.Action.DRAG_END, g.up(470f, 1060f))
        assertEquals(DragClassifier.Mode.IDLE, g.mode)
    }

    @Test fun diagonalDistanceCountsForSlop() {
        val g = DragClassifier(slop)
        g.down(0f, 0f)
        // 20 px right, 20 px down: straight distance 28.3 > 24 although each axis is inside the slop.
        assertEquals(DragClassifier.Action.DRAG_START, g.move(20f, 20f))
    }

    @Test fun exactlySlopIsStillAPress() {
        val g = DragClassifier(slop)
        g.down(0f, 0f)
        assertEquals(DragClassifier.Action.NONE, g.move(0f, 24f))
        assertEquals(DragClassifier.Action.RELEASE_PRESS, g.up(0f, 24f))
    }

    @Test fun cancelWhilePressingCancelsTheRecording() {
        val g = DragClassifier(slop)
        g.down(10f, 10f)
        g.move(12f, 12f)
        assertEquals(DragClassifier.Action.CANCEL_PRESS, g.cancel())
        assertEquals(DragClassifier.Mode.IDLE, g.mode)
    }

    @Test fun cancelWhileDraggingEndsDrag() {
        val g = DragClassifier(slop)
        g.down(10f, 10f)
        g.move(100f, 100f)
        assertEquals(DragClassifier.Action.DRAG_END, g.cancel())
        assertEquals(DragClassifier.Mode.IDLE, g.mode)
    }

    @Test fun secondDownWithoutUpIsIgnored() {
        val g = DragClassifier(slop)
        assertEquals(DragClassifier.Action.START_PRESS, g.down(0f, 0f))
        assertEquals(DragClassifier.Action.NONE, g.down(100f, 100f))
        assertEquals(0f, g.downX)
        assertEquals(0f, g.downY)
    }

    @Test fun idleUpAndMoveDoNothing() {
        val g = DragClassifier(slop)
        assertEquals(DragClassifier.Action.NONE, g.move(5f, 5f))
        assertEquals(DragClassifier.Action.NONE, g.up(5f, 5f))
        assertEquals(DragClassifier.Action.NONE, g.cancel())
    }
}
