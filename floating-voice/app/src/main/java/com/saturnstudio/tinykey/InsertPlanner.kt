package com.saturnstudio.tinykey

/**
 * Works out the new field text for the ACTION_SET_TEXT fallback: inserts at the cursor or replaces the
 * selected range, instead of overwriting the whole field. Pure Kotlin for unit tests.
 */
object InsertPlanner {
    data class Result(val text: String, val cursor: Int)

    /**
     * @param start selection start (character index), or -1 when unknown
     * @param end selection end; ignored when [start] is negative
     * @param insert the recognized sentence
     */
    fun insert(existing: String, start: Int, end: Int, insert: String): Result {
        val length = existing.length
        if (start < 0) {
            val text = existing + insert
            return Result(text, text.length)
        }
        val s = start.coerceIn(0, length)
        val e = (if (end < 0) s else end).coerceIn(s, length)
        val text = existing.substring(0, s) + insert + existing.substring(e)
        return Result(text, s + insert.length)
    }
}
