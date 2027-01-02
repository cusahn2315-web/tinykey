package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingGestureTest {
    private val slop = 24f

    /** A tiny model of what the service does with the press: recording is on from START_PRESS until a step ends it. */
    private class PressModel {
        var recording = false
        var endedCount = 0

        fun apply(step: FloatingGesture.Step) {
            when (step) {
                FloatingGesture.Step.START_PRESS -> recording = true
                FloatingGesture.Step.RELEASE_PRESS,
                FloatingGesture.Step.CANCEL_PRESS,
                FloatingGesture.Step.DRAG_END -> { recording = false; endedCount++ }
                else -> {}
            }
        }
    }

    @Test fun dragStartsTheMoveButKeepsThePressAliveUntilTheFingerLifts() {
        val g = FloatingGesture(slop)
        val press = PressModel()

        press.apply(g.down(500f, 1000f))
        assertTrue(press.recording)

        // Finger rolls past the slop: now a drag, but nothing is cancelled yet.
        val start = g.move(500f, 1040f)
        assertEquals(FloatingGesture.Step.DRAG_START, start)
        press.apply(start)
        assertTrue(g.dragging)
        assertTrue("v3: drag start must not cut the recording off", press.recording)
        assertEquals(0, press.endedCount)

        // More moving: the window follows the finger, the press is still on.
        val m1 = g.move(460f, 1080f)
        val m2 = g.move(420f, 1120f)
        assertEquals(FloatingGesture.Step.DRAG_MOVE, m1)
        assertEquals(FloatingGesture.Step.DRAG_MOVE, m2)
        press.apply(m1)
        press.apply(m2)
        assertTrue(press.recording)
        assertEquals(0, press.endedCount)

        // Finger lifts: the drag ends (the service saves the spot and cancels the recording here).
        val end = g.up(420f, 1120f)
        assertEquals(FloatingGesture.Step.DRAG_END, end)
        assertFalse(g.dragging)
        press.apply(end)
        assertFalse("v3: the press turns off on ACTION_UP", press.recording)
        assertEquals(1, press.endedCount)
    }

    @Test fun pressAndReleaseWithinSlopStillInserts() {
        val g = FloatingGesture(slop)
        assertEquals(FloatingGesture.Step.START_PRESS, g.down(500f, 1000f))
        assertEquals(FloatingGesture.Step.NONE, g.move(510f, 1008f))
        assertFalse(g.dragging)
        assertEquals(FloatingGesture.Step.RELEASE_PRESS, g.up(510f, 1008f))
        assertFalse(g.dragging)
    }

    @Test fun exactSlopIsStillAPress() {
        val g = FloatingGesture(slop)
        g.down(0f, 0f)
        assertEquals(FloatingGesture.Step.NONE, g.move(0f, 24f))
        assertEquals(FloatingGesture.Step.RELEASE_PRESS, g.up(0f, 24f))
    }

    @Test fun diagonalDistanceCountsForDragStart() {
        val g = FloatingGesture(slop)
        g.down(0f, 0f)
        assertEquals(FloatingGesture.Step.DRAG_START, g.move(20f, 20f))
        assertTrue(g.dragging)
    }

    @Test fun cancelWhilePressingCancelsTheRecording() {
        val g = FloatingGesture(slop)
        g.down(10f, 10f)
        assertEquals(FloatingGesture.Step.NONE, g.move(12f, 12f))
        assertEquals(FloatingGesture.Step.CANCEL_PRESS, g.cancel())
        assertFalse(g.dragging)
    }

    @Test fun cancelWhileDraggingStillEndsTheDragAndStopsThePress() {
        val g = FloatingGesture(slop)
        val press = PressModel()
        press.apply(g.down(10f, 10f))
        press.apply(g.move(100f, 100f))
        assertTrue(g.dragging)
        val step = g.cancel()
        assertEquals(FloatingGesture.Step.DRAG_END, step)
        press.apply(step)
        assertFalse(g.dragging)
        assertFalse(press.recording)
    }

    @Test fun idleAndSecondDownDoNothing() {
        val g = FloatingGesture(slop)
        assertEquals(FloatingGesture.Step.NONE, g.move(5f, 5f))
        assertEquals(FloatingGesture.Step.NONE, g.up(5f, 5f))
        assertEquals(FloatingGesture.Step.NONE, g.cancel())
        assertEquals(FloatingGesture.Step.START_PRESS, g.down(0f, 0f))
        assertEquals(FloatingGesture.Step.NONE, g.down(200f, 200f))
    }

    @Test fun resetForgetsAGestureInProgress() {
        val g = FloatingGesture(slop)
        g.down(0f, 0f)
        g.move(0f, 100f)
        assertTrue(g.dragging)
        g.reset()
        assertFalse(g.dragging)
        assertEquals(FloatingGesture.Step.NONE, g.up(0f, 100f))
    }
}
