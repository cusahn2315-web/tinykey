package com.saturnstudio.tinykey

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.saturnstudio.tinykey.KeyboardFace.Companion.isNight
import java.text.BreakIterator

/**
 * The keyboard. Records, recognizes and types. The microphone is on only while the button is held, unless the user wants it
 * kept open for as long as the keyboard is there.
 */
class KeyboardService : InputMethodService(), KeyboardActions {
    private var face: KeyboardFace? = null
    private lateinit var talk: Talk
    private val field = Field()
    private val typer = Typer(field)
    private var info = EditorInfo()
    private var editor = 0                    // one per field: what was said into one never lands in another
    private var talkedInto = 0
    private var talkedSecret = false          // that field was a secret one
    private var cursor = -1                   // as the app last reported it ...
    private var anchor = -1                   // ... and the other end of the selection
    private var letters = false
    private var bubble: Tip? = null
    private var bubbleFor: Boolean? = null    // the face that had its turn, letters or big button; null while there is no keyboard
    private var bubbleSince = 0L
    private var copies = false                // the list of copied texts is there instead of the keys
    private var locked = false                // whoever holds the phone now must not see that list
    private var hangulBefore = true           // the stored language, before 한/영 was last touched
    private var secret = false                // a password, or a field that asks not to be remembered
    private var wide = false                  // which of the two fits is in use
    private var offsets = emptyMap<Char, Pt>()
    private var hanjaAt = 0L                   // `한자` 키 안내를 마지막으로 띄운 때
    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private val onCopy = ClipboardManager.OnPrimaryClipChangedListener { takeCopy(); if (copies) refresh() }

    override fun onCreate() {
        super.onCreate()
        talk = Talk(this)
        talk.onChange = { refresh() }
        talk.onText = ::said
        talk.onFeel = { feel(it) }
        clipboard.addPrimaryClipChangedListener(onCopy)
        talk.onNoPermission = {
            startActivity(Intent(this, PermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
    }

    override fun onDestroy() {
        clipboard.removePrimaryClipChangedListener(onCopy)
        talk.leave()
        talk.hold(false)
        super.onDestroy()
    }

    // lifecycle

    override fun onCreateInputView(): View {
        val f = KeyboardFace(this, this)
        face = f
        // The keyboard stays where it is when the screen goes off; the microphone must not.
        f.onScreenOff = { talk.leave(); talk.hold(false); copies = false; refresh() }
        window.window?.let { w ->
            val palette = Palette.of(resources.configuration.isNight)
            @Suppress("DEPRECATION")
            w.navigationBarColor = palette.board
            if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
            val light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            if (Build.VERSION.SDK_INT >= 30) w.insetsController?.setSystemBarsAppearance(if (palette.dark) 0 else light, light)
            else @Suppress("DEPRECATION") f.setSystemUiVisibility(if (palette.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        }
        refresh()
        return f
    }

    override fun onComputeInsets(out: Insets) {
        super.onComputeInsets(out)
        if (!isInputViewShown) return
        out.contentTopInsets += face?.headroom ?: 0
        out.visibleTopInsets = out.contentTopInsets
        out.touchableInsets = Insets.TOUCHABLE_INSETS_CONTENT
        // The bubble reaches above the keys, and can be tapped there.
        val over = face?.bubbleInWindow() ?: return
        val whole = window.window?.decorView ?: return
        out.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        out.touchableRegion.set(0, out.contentTopInsets, whole.width, whole.height)
        out.touchableRegion.union(over)
    }

    /** Never the full-screen editor that hides the app when the phone lies sideways. */
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        info = attribute
        if (!restarting) { editor++; copies = false }
        anchor = attribute.initialSelStart
        cursor = attribute.initialSelEnd
        val kind = attribute.inputType and InputType.TYPE_MASK_CLASS
        val variation = attribute.inputType and InputType.TYPE_MASK_VARIATION
        val password = if (kind == InputType.TYPE_CLASS_NUMBER) variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else kind == InputType.TYPE_CLASS_TEXT && variation in PASSWORDS
        secret = password || attribute.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        // Addresses, passwords, and fields that only take key presses (terminals) begin with the English letters.
        val latin = password || kind == InputType.TYPE_NULL || kind == InputType.TYPE_CLASS_TEXT && variation in ADDRESSES
        typer.hangul = Store.hangul && !latin
        typer.learning = Store.fitKeys && !secret
        typer.capitals = attribute.inputType and (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT) != 0
            && kind == InputType.TYPE_CLASS_TEXT && !latin
        saveFit()                                // folded or unfolded in the middle of a field
        wide = resources.configuration.wide
        typer.fit = Store.touchFit(wide)
        typer.reset()
        letters = Store.letters || password || kind in DIGITS
    }

    override fun onStartInputView(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInputView(attribute, restarting)
        talk.hold(Store.keepMic)
        locked = getSystemService(KeyguardManager::class.java).isDeviceLocked
        if (!restarting) {
            offsets = if (Store.fitKeys) Store.touchFit(wide).offsets() else emptyMap()    // the keys only move between two appearances
            face?.open(if (attribute.inputType and InputType.TYPE_MASK_CLASS in DIGITS) KeyLayout.Page.NUMBERS else KeyLayout.Page.LETTERS)
        }
        refresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        talk.leave()
        typer.finish()
        saveFit()
    }

    private fun saveFit() { typer.takeFit()?.let { Store.setTouchFit(wide, it) } }

    override fun onWindowShown() {
        super.onWindowShown()
        takeCopy()                               // made while this service was not running
        face?.shown()
        bringBubble()
        refresh()
    }

    /** Not when the input view finishes: that one comes and goes with every field. */
    override fun onWindowHidden() {
        super.onWindowHidden()
        talk.hold(false)
        // While the screen turns or unfolds the keyboard comes and goes a few times: nobody has read it then.
        putBubbleAway()
        bubble = null
        bubbleFor = null
        copies = false
        refresh()
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int, composeStart: Int, composeEnd: Int) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, composeStart, composeEnd)
        anchor = newStart
        cursor = newEnd
        // The user put the cursor somewhere else: the open syllable stays behind as it is.
        if (typer.composing && composeEnd >= 0 && (newStart != composeEnd || newEnd != composeEnd)) typer.finish()
        if (!typer.composing) { typer.updateCapitals(); refresh() }
    }

    private fun refresh() {
        if (typer.cheonjiin != Store.cheonjiin) { typer.finish(); typer.cheonjiin = Store.cheonjiin }
        if (bubbleFor != null && bubbleFor != letters) { putBubbleAway(); bringBubble() }       // the other face has its own
        face?.show(KeyboardFace.Look(talk.state, Store.lang, letters, typer.hangul, typer.shift, returnLabel(), secret, offsets, bubble,
                                     paste = !locked, copies = if (copies) Store.copies else null, cheonjiin = Store.cheonjiin))
    }

    // talking

    override fun press() {
        putBubbleAway()
        typer.finish()
        // While the last recording is still being recognized, it keeps the field it was spoken into.
        if (!talk.press()) return
        talkedInto = editor
        talkedSecret = secret
        if (talk.state.phase == Talk.Phase.STARTING) feel(Talk.Feel.TICK)
    }

    override fun arm(cancel: Boolean) = talk.arm(cancel)

    override fun release(cancelled: Boolean) = talk.release(cancelled)

    private fun said(item: Dictation) {
        // Another field, or none, by now: only the history gets it.
        val here = isInputViewShown && editor == talkedInto
        if (here) {
            typer.finish()
            val last = field.before?.lastOrNull()
            field.insert(if (last != null && !last.isWhitespace()) " " + item.text else item.text)
            typer.updateCapitals()
        }
        Store.add(item, byKeyboard = here, secret = talkedSecret || here && secret)
        refresh()
    }

    private fun feel(f: Talk.Feel) {
        face?.performHapticFeedback(when {
            f == Talk.Feel.TICK -> HapticFeedbackConstants.KEYBOARD_TAP
            Build.VERSION.SDK_INT < 30 -> HapticFeedbackConstants.VIRTUAL_KEY
            f == Talk.Feel.START -> HapticFeedbackConstants.CONFIRM
            else -> HapticFeedbackConstants.REJECT
        })
    }

    // typing

    override fun key(key: Key, at: Pt?) {
        putBubbleAway()
        feel(Talk.Feel.TICK)
        getSystemService(AudioManager::class.java).playSoundEffect(when (key) {      // if the user has touch sounds on
            is Key.Delete -> AudioManager.FX_KEYPRESS_DELETE
            is Key.Enter -> AudioManager.FX_KEYPRESS_RETURN
            is Key.Space -> AudioManager.FX_KEYPRESS_SPACEBAR
            else -> AudioManager.FX_KEYPRESS_STANDARD
        })
        when (key) {
            is Key.Char -> if (key.c in 'a'..'z') typer.letter(key.c, at) else typer.symbol(key.c.toString())
            is Key.Consonant -> typer.consonant(key.key)
            is Key.Vowel -> typer.stroke(key.stroke)
            is Key.Space -> typer.space()
            is Key.Enter -> enter()
            is Key.Delete -> typer.backspace()
            is Key.Shift -> typer.tapShift()
            is Key.Hangul -> { hangulBefore = Store.hangul; typer.switchLanguage(); Store.hangul = typer.hangul }
            is Key.Punct -> typer.punctuation()
            is Key.Hanja -> hanjaTold()
            is Key.Page -> {}
        }
        refresh()
    }

    /** 삼성 천지인의 `한자` 자리. 아직 한자 사전이 없어 짧게 알려만 준다. */
    private fun hanjaTold() {
        val t = SystemClock.uptimeMillis()
        if (t - hanjaAt < 2000) return
        hanjaAt = t
        Toast.makeText(this, "한자 변환은 아직 지원하지 않아요", Toast.LENGTH_SHORT).show()
    }

    private val action get() = if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EditorInfo.IME_ACTION_NONE
                               else info.imeOptions and EditorInfo.IME_MASK_ACTION

    private fun enter() {
        when {
            action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED -> {
                typer.done()
                currentInputConnection?.performEditorAction(action)
            }
            info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0 -> typer.symbol("\n")
            else -> { typer.done(); sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) }
        }
    }

    private fun returnLabel() = when (action) {
        EditorInfo.IME_ACTION_GO -> "이동"
        EditorInfo.IME_ACTION_SEARCH -> "검색"
        EditorInfo.IME_ACTION_SEND -> "보내기"
        EditorInfo.IME_ACTION_NEXT -> "다음"
        EditorInfo.IME_ACTION_DONE -> "완료"
        EditorInfo.IME_ACTION_PREVIOUS -> "이전"
        else -> null
    }

    override fun moveCursor(steps: Int) {
        typer.finish()
        val c = currentInputConnection ?: return
        // Not with arrow keys: at the end of the text those walk on into the next field.
        val text = (if (steps < 0) c.getTextBeforeCursor(-2 * steps, 0) else c.getTextAfterCursor(2 * steps, 0))?.toString().orEmpty()
        val points = text.codePointCount(0, text.length)
        val to = if (steps < 0) text.offsetByCodePoints(text.length, -minOf(-steps, points)) - text.length
                 else text.offsetByCodePoints(0, minOf(steps, points))
        if (to == 0 || cursor < 0) return
        cursor += to
        anchor = cursor
        c.setSelection(cursor, cursor)
        face?.performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
    }

    // what was copied

    private fun takeCopy() {
        val at = clipboard.primaryClipDescription?.timestamp ?: return
        if (at == Store.copySeen) return
        val clip = clipboard.primaryClip ?: return
        Store.copySeen = at
        val text = (0 until clip.itemCount).map { clip.getItemAt(it) }.mapNotNull { it.text ?: it.uri?.takeIf { u -> u.scheme != "content" } }.joinToString("\n")
        if (text.isNotBlank()) Store.addCopy(text)
    }

    override fun paste() {
        putBubbleAway()
        takeCopy()
        val last = Store.copies.firstOrNull()
        when {
            clipboard.primaryClipDescription?.hasMimeType("text/*") == false -> {      // a picture: only the app can take it
                feel(Talk.Feel.TICK)
                typer.finish()
                currentInputConnection?.performContextMenuAction(android.R.id.paste)
            }
            last != null -> { pasteCopy(last); tell(Tip.COPIES); refresh() }
            else -> showCopies(true)             // says that there is nothing yet
        }
    }

    override fun pasteCopy(text: String) {
        copies = false
        feel(Talk.Feel.TICK)
        typer.finish()
        field.insert(text)
        typer.updateCapitals()
        refresh()
    }

    override fun showCopies(on: Boolean) {
        putBubbleAway()
        bubble = null
        copies = on
        if (on && Store.copies.isNotEmpty()) Store.setHints(Tip.COPIES, 0)      // found it
        feel(Talk.Feel.TICK)
        refresh()
    }

    override fun deleteCopy(text: String?) {
        if (text == null) Store.clearCopies() else Store.deleteCopy(text)
        feel(Talk.Feel.TICK)
        refresh()
    }

    // the other keys

    override fun nextLanguage() {
        Store.lang = Store.lang.next
        feel(Talk.Feel.TICK)
        refresh()
    }

    override fun showLetters(on: Boolean) {
        letters = on
        Store.letters = on
        if (on) Store.setHints(Tip.LETTERS, 0)      // found them
        feel(Talk.Feel.TICK)
        refresh()
    }

    /** The finger stayed on 한/영: it was not about the language. An address starts in English whatever is stored, so both go back. */
    override fun takeLanguageBack() {
        typer.switchLanguage()
        Store.hangul = hangulBefore
        feel(Talk.Feel.TICK)
        refresh()
    }

    /** Out of the way until the keyboard comes up the next time, once there was time to read it. */
    private fun putBubbleAway() {
        val tip = bubble ?: return
        if (SystemClock.uptimeMillis() - bubbleSince < 1500) return
        Store.setHints(tip, maxOf(0, Store.hints(tip) - 1))
        bubble = null
    }

    private fun bringBubble() {
        bubbleFor = letters
        bubble = null
        tell(if (letters) Tip.KEYBOARDS else Tip.LETTERS)
    }

    private fun tell(tip: Tip) {
        if (Store.hints(tip) == 0) return
        bubble = tip
        bubbleSince = SystemClock.uptimeMillis()
    }

    /** Read, or no longer needed: it does not come back. */
    override fun closeBubble() {
        bubble?.let { Store.setHints(it, 0) }
        bubble = null
        refresh()
    }

    override fun chooseKeyboard() {
        Store.setHints(Tip.KEYBOARDS, 0)         // found it
        if (bubble == Tip.KEYBOARDS) { bubble = null; refresh() }
        getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }

    /** The text field in the app being typed into. */
    private inner class Field : TypingTarget {
        override val before get() = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString()
        /** In pieces: a very long text does not get through to the app in one. */
        override fun insert(text: String) { text.chunked(50_000).forEach { currentInputConnection?.commitText(it, 1) } }
        override fun compose(done: String, open: String) {
            val c = currentInputConnection ?: return
            c.beginBatchEdit()
            if (done.isNotEmpty()) c.commitText(done, 1)
            c.setComposingText(open, 1)
            if (open.isEmpty()) c.finishComposingText()
            c.endBatchEdit()
        }
        override fun finishComposing() { currentInputConnection?.finishComposingText() }
        /** Not with a key press where it can be helped: that takes another way to the app, and may arrive after the next letter. */
        override fun deleteBackward() {
            val text = if (info.inputType == InputType.TYPE_NULL || anchor != cursor) null else before
            if (text.isNullOrEmpty()) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); return }
            val whole = BreakIterator.getCharacterInstance().apply { setText(text); last() }     // an emoji can be many characters
            currentInputConnection?.deleteSurroundingText(text.length - whole.previous(), 0)
        }
        override fun replaceLast(text: String) {
            val c = currentInputConnection ?: return
            c.beginBatchEdit()
            c.deleteSurroundingText(1, 0)
            c.commitText(text, 1)
            c.endBatchEdit()
        }
    }

    private companion object {
        val PASSWORDS = setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
        val ADDRESSES = setOf(InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        val DIGITS = setOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME)
    }
}
