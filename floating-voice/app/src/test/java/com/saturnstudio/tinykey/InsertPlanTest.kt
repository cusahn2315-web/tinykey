package com.saturnstudio.tinykey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InsertPlanTest {
    @Test fun editableReadableFieldGoesDirectFirstSoTheClipboardIsUntouched() {
        val steps = InsertPlan.steps(blank = false, passwordField = false, editable = true, textReadable = true)
        assertEquals(listOf(InsertPlan.Step.SET_TEXT, InsertPlan.Step.PASTE, InsertPlan.Step.COPY), steps)
        assertEquals("v3: the clipboard-free route must be first", InsertPlan.Step.SET_TEXT, steps.first())
    }

    @Test fun unreadableFieldNeverUsesSetTextBecauseItWouldWipeHiddenText() {
        val steps = InsertPlan.steps(blank = false, passwordField = false, editable = true, textReadable = false)
        assertEquals(listOf(InsertPlan.Step.PASTE, InsertPlan.Step.COPY), steps)
        assertFalse(steps.contains(InsertPlan.Step.SET_TEXT))
    }

    @Test fun noEditableFieldOnlyLeavesTheSentenceOnTheClipboard() {
        assertEquals(listOf(InsertPlan.Step.COPY),
            InsertPlan.steps(blank = false, passwordField = false, editable = false, textReadable = false))
    }

    @Test fun passwordFieldIsNeverTouched() {
        assertTrue(InsertPlan.steps(blank = false, passwordField = true, editable = true, textReadable = true).isEmpty())
        assertTrue(InsertPlan.steps(blank = false, passwordField = true, editable = false, textReadable = false).isEmpty())
    }

    @Test fun blankTextIsNotInserted() {
        assertTrue(InsertPlan.steps(blank = true, passwordField = false, editable = true, textReadable = true).isEmpty())
    }

    @Test fun whenDirectWriteIsPossibleItAlwaysComesBeforeAnyClipboardStep() {
        val steps = InsertPlan.steps(blank = false, passwordField = false, editable = true, textReadable = true)
        assertTrue(steps.indexOf(InsertPlan.Step.SET_TEXT) < steps.indexOf(InsertPlan.Step.PASTE))
        assertTrue(steps.indexOf(InsertPlan.Step.PASTE) < steps.indexOf(InsertPlan.Step.COPY))
    }
}
