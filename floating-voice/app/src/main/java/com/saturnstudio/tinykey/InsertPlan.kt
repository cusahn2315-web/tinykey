package com.saturnstudio.tinykey

/**
 * The order in which [VoiceInserter] tries to put a sentence into the field. Pure Kotlin for unit tests.
 *
 * 0.1.1 tried clipboard + ACTION_PASTE first, so every dictation wrote to the clipboard and Samsung One UI
 * showed its system popup ("클립보드에 복사되었습니다" / "연결된 기기에 복사되었습니다") right over the field
 * text the user was checking. In 0.1.2 the clipboard-free route comes first:
 *
 *  1. [Step.SET_TEXT] — ACTION_SET_TEXT with the text rebuilt around the cursor/selection. No clipboard
 *     write, so no system clipboard popup. Only when the field's current text can be read in full
 *     ([textReadable]), because rebuilding a field whose text we cannot see would wipe what is in it.
 *  2. [Step.PASTE] — clipboard write + ACTION_PASTE, for fields where SET_TEXT is refused or unreadable.
 *     The system clipboard popup cannot be moved or suppressed by an app (Android 13+ shows it for any
 *     clipboard write), so this stays a fallback.
 *  3. [Step.COPY] — leave the sentence on the clipboard for a long-press paste when no field takes it.
 */
object InsertPlan {
    enum class Step { SET_TEXT, PASTE, COPY }

    fun steps(blank: Boolean, passwordField: Boolean, editable: Boolean, textReadable: Boolean): List<Step> {
        if (blank || passwordField) return emptyList()
        if (!editable) return listOf(Step.COPY)
        val attempts = ArrayList<Step>(3)
        if (textReadable) attempts += Step.SET_TEXT
        attempts += Step.PASTE
        attempts += Step.COPY
        return attempts
    }
}
