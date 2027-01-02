package com.saturnstudio.tinykey

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

/**
 * Puts the recognized sentence into the focused field, in the order [InsertPlan] gives:
 *  1. ACTION_SET_TEXT with the text rebuilt around the cursor/selection — the field is written directly and
 *     the clipboard is not touched, so Samsung's "클립보드에 복사되었습니다 / 연결된 기기에 복사되었습니다"
 *     system popup never appears (0.1.1 pasted first and showed it on every dictation),
 *  2. Clipboard + ACTION_PASTE for fields that refuse SET_TEXT or whose text cannot be read in full
 *     (inserts exactly at the cursor; the system clipboard popup is unavoidable on this route),
 *  3. if paste fails too, leave the sentence on the clipboard and tell the user to paste it.
 * Password fields are never written to and never copied to the clipboard.
 */
class VoiceInserter(private val service: FloatingVoiceService) {
    private val main = Handler(Looper.getMainLooper())

    enum class Route { SET_TEXT, PASTED, COPIED, FAILED }

    fun insert(text: String): Route {
        if (text.isBlank()) {
            toast("인식된 말이 없어요")
            return Route.FAILED
        }
        val node = focusedEditor()
        if (node != null && node.isPassword) {
            toast("비밀번호 칸에는 입력하지 않아요")
            return Route.FAILED
        }
        val editable = node != null && isEditableField(node)
        val readable = editable && runCatching { node?.text != null }.getOrDefault(false)

        var clipboard: ClipboardManager? = null
        var clipWritten = false
        for (step in InsertPlan.steps(blank = false, passwordField = false, editable = editable, textReadable = readable)) {
            when (step) {
                InsertPlan.Step.SET_TEXT -> if (node != null && setText(node, text)) {
                    Store.log("insert route=SET_TEXT chars=${text.length}")
                    return Route.SET_TEXT
                }

                InsertPlan.Step.PASTE -> {
                    val cm = clipboard ?: service.getSystemService(ClipboardManager::class.java).also { clipboard = it }
                    val old = runCatching { cm.primaryClip }.getOrNull()
                    clipWritten = setClip(cm, text)
                    if (clipWritten && node != null && safePaste(node)) {
                        restoreLater(cm, old)
                        Store.log("insert route=PASTED chars=${text.length}")
                        return Route.PASTED
                    }
                }

                InsertPlan.Step.COPY -> {
                    val cm = clipboard ?: service.getSystemService(ClipboardManager::class.java).also { clipboard = it }
                    if (!clipWritten) setClip(cm, text)
                    Store.log("insert route=COPIED chars=${text.length}")
                    toast("클립보드에 복사했어요. 길게 눌러 붙여넣어 주세요")
                    return Route.COPIED
                }
            }
        }
        return Route.FAILED
    }

    private fun isEditableField(node: AccessibilityNodeInfo): Boolean =
        node.isEditable || runCatching { node.className?.toString()?.contains("EditText") == true }.getOrDefault(false)

    /**
     * The editable node that has input focus right now, or null. rootInActiveWindow is tried first; when it is
     * null or has no focused input (split screen, popups, some apps), the application windows are searched
     * too, the active one first.
     */
    fun focusedEditor(): AccessibilityNodeInfo? {
        runCatching {
            service.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        }.getOrNull()?.let { return it }
        val windows = runCatching { service.windows }.getOrNull() ?: return null
        val ordered = runCatching {
            windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.isActive }
        }.getOrNull() ?: return null
        for (w in ordered) {
            val focus = runCatching { w.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            if (focus != null) return focus
        }
        return null
    }

    private fun setClip(clipboard: ClipboardManager, text: String): Boolean = runCatching {
        clipboard.setPrimaryClip(ClipData.newPlainText("누르고 말하기", text))
    }.isSuccess

    private fun safePaste(node: AccessibilityNodeInfo): Boolean = runCatching {
        node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }.getOrDefault(false)

    private fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        val existing = runCatching { node.text?.toString() }.getOrNull() ?: return false
        val start = node.textSelectionStart
        val end = node.textSelectionEnd
        val plan = InsertPlanner.insert(existing, start, end, text)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, plan.text)
        }
        val ok = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }.getOrDefault(false)
        if (ok) {
            // Put the caret after the inserted sentence (apps that do not support it simply ignore this).
            runCatching {
                node.refresh()
                val selection = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, plan.cursor)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, plan.cursor)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection)
            }
        }
        return ok
    }

    /**
     * Leaves whatever was on the clipboard before untouched; only restores when there was something.
     * 0.1.1 waited 3 s, so the restored copy showed the system clipboard popup again right while the
     * inserted sentence was being read. The paste is over when ACTION_PASTE returns, so the old clip goes
     * back 0.8 s later — inside the same moment as the first clipboard write.
     */
    private fun restoreLater(clipboard: ClipboardManager, old: ClipData?) {
        if (old == null) return
        main.postDelayed({
            runCatching { clipboard.setPrimaryClip(old) }
        }, RESTORE_DELAY_MS)
    }

    private fun toast(message: String) {
        Toast.makeText(service, message, Toast.LENGTH_SHORT).show()
    }

    private companion object { const val RESTORE_DELAY_MS = 800L }
}
