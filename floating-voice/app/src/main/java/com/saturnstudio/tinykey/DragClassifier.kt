package com.saturnstudio.tinykey

import kotlin.math.hypot

/**
 * Tells a hold-to-talk press apart from a drag on the floating button. Pure Kotlin (no Android classes)
 * so the decision is unit-tested. Coordinates are screen (raw) pixels.
 *
 *  - DOWN starts a press (recording begins).
 *  - Moving farther than [touchSlop] from the down point turns the gesture into a drag
 *    (the caller cancels the recording and moves the window).
 *  - UP without dragging is a release (recognize and insert); UP after dragging saves the position.
 */
class DragClassifier(private val touchSlop: Float) {
    enum class Mode { IDLE, PRESSING, DRAGGING }
    enum class Action { START_PRESS, DRAG_START, DRAG_MOVE, DRAG_END, RELEASE_PRESS, CANCEL_PRESS, NONE }

    var mode: Mode = Mode.IDLE
        private set

    var downX: Float = 0f
        private set
    var downY: Float = 0f
        private set

    fun down(x: Float, y: Float): Action {
        if (mode != Mode.IDLE) return Action.NONE
        downX = x
        downY = y
        mode = Mode.PRESSING
        return Action.START_PRESS
    }

    /** DRAG_START the first time the finger passes the slop, DRAG_MOVE afterwards, NONE otherwise. */
    fun move(x: Float, y: Float): Action = when (mode) {
        Mode.IDLE -> Action.NONE
        Mode.PRESSING -> {
            val distance = hypot((x - downX).toDouble(), (y - downY).toDouble())
            if (distance > touchSlop) {
                mode = Mode.DRAGGING
                Action.DRAG_START
            } else Action.NONE
        }
        Mode.DRAGGING -> Action.DRAG_MOVE
    }

    fun up(x: Float, y: Float): Action {
        val was = mode
        mode = Mode.IDLE
        return when (was) {
            Mode.PRESSING -> Action.RELEASE_PRESS
            Mode.DRAGGING -> Action.DRAG_END
            Mode.IDLE -> Action.NONE
        }
    }

    fun cancel(): Action {
        val was = mode
        mode = Mode.IDLE
        return when (was) {
            Mode.PRESSING -> Action.CANCEL_PRESS
            Mode.DRAGGING -> Action.DRAG_END
            Mode.IDLE -> Action.NONE
        }
    }
}
