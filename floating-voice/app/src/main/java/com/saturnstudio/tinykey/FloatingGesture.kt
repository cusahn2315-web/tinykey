package com.saturnstudio.tinykey

/**
 * What a touch on the floating capsule means for the service, on top of [DragClassifier]. Pure Kotlin for
 * unit tests. Coordinates are screen (raw) pixels.
 *
 *  - DOWN: [Step.START_PRESS] — recording begins.
 *  - Moving farther than the slop turns the gesture into a move: [Step.DRAG_START], then [Step.DRAG_MOVE].
 *    The press is NOT cut off here (0.1.1 cancelled the recording the moment the finger crossed the slop,
 *    so the button went dark while the thumb was still on it). The capsule stays lit and the microphone
 *    stays open for as long as the finger is down; [dragging] tells the service to follow the finger.
 *  - UP: without a drag it is [Step.RELEASE_PRESS] (recognize and insert); after a drag it is
 *    [Step.DRAG_END] — the service saves the drop point and only now cancels the recording, so the button
 *    turns off when the finger lifts.
 *  - CANCEL: [Step.CANCEL_PRESS] while pressing, [Step.DRAG_END] while dragging (same clean-up as UP).
 */
class FloatingGesture(touchSlop: Float) {
    enum class Step { START_PRESS, DRAG_START, DRAG_MOVE, RELEASE_PRESS, DRAG_END, CANCEL_PRESS, NONE }

    private val classifier = DragClassifier(touchSlop)

    /** True between [Step.DRAG_START] and the finger lifting (or the gesture being cancelled). */
    var dragging = false
        private set

    fun down(x: Float, y: Float): Step {
        dragging = false
        return when (classifier.down(x, y)) {
            DragClassifier.Action.START_PRESS -> Step.START_PRESS
            else -> Step.NONE
        }
    }

    fun move(x: Float, y: Float): Step = when (classifier.move(x, y)) {
        DragClassifier.Action.DRAG_START -> { dragging = true; Step.DRAG_START }
        DragClassifier.Action.DRAG_MOVE -> Step.DRAG_MOVE
        else -> Step.NONE
    }

    fun up(x: Float, y: Float): Step {
        dragging = false
        return when (classifier.up(x, y)) {
            DragClassifier.Action.RELEASE_PRESS -> Step.RELEASE_PRESS
            DragClassifier.Action.DRAG_END -> Step.DRAG_END
            else -> Step.NONE
        }
    }

    fun cancel(): Step {
        dragging = false
        return when (classifier.cancel()) {
            DragClassifier.Action.CANCEL_PRESS -> Step.CANCEL_PRESS
            DragClassifier.Action.DRAG_END -> Step.DRAG_END
            else -> Step.NONE
        }
    }

    /** Forgets a gesture in progress without producing a step (the overlay is being taken down). */
    fun reset() {
        classifier.cancel()
        dragging = false
    }
}
