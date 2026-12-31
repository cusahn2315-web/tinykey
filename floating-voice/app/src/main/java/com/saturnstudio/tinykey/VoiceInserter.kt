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
 * Puts the recognized sentence into the focused field:
 *  1. Clipboard + ACTION_PASTE (inserts exactly at the cursor, never overwrites the field),
 *  2. ACTION_SET_TEXT with the text rebuilt around the cursor/selection,
 *  3. if both fail, leave the sentence on the clipboard and tell the user to paste it.
 * Password fields are never written to and never copied to the clipboard.
 */
class VoiceInserter(private val service: FloatingVoiceService) {
    private val main = Handler(Looper.getMainLooper())

    enum class Route { PASTED, SET_TEXT, COPIED, FAILED }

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
        val clipboard = service.getSystemService(ClipboardManager::class.java)
        val old = runCatching { clipboard.primaryClip }.getOrNull()

        if (node != null && isEditableField(node)) {
            val onClipboard = setClip(clipboard, text)
            if (onClipboard && safePaste(node)) {
                restoreLater(clipboard, old)
                return Route.PASTED
            }
            if (setText(node, text)) {
                if (onClipboard) restoreLater(clipboard, old)
                return Route.SET_TEXT
            }
        }
        // No field (or both routes refused): keep the sentence on the clipboard so it can be pasted by hand.
        setClip(clipboard, text)
        toast("클립보드에 복사했어요. 길게 눌러 붙여넣어 주세요")
        return Route.COPIED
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
        val existing = node.text?.toString() ?: ""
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

    /** Leaves whatever was on the clipboard before untouched; only restores when there was something. */
    private fun restoreLater(clipboard: ClipboardManager, old: ClipData?) {
        if (old == null) return
        main.postDelayed({
            runCatching { clipboard.setPrimaryClip(old) }
        }, 3000)
    }

    private fun toast(message: String) {
        Toast.makeText(service, message, Toast.LENGTH_SHORT).show()
    }
}
