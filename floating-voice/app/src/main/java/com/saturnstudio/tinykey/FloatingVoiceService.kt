package com.saturnstudio.tinykey

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import kotlin.math.roundToInt

/**
 * Watches for the soft keyboard window (Samsung keyboard is an AccessibilityWindowInfo.TYPE_INPUT_METHOD).
 * While it is up — and the focused field is not a password — it shows ONE small mint capsule
 * (TYPE_ACCESSIBILITY_OVERLAY, so no "display over other apps" permission is needed) and removes it as
 * soon as the keyboard goes away.
 *
 * Hold the capsule to talk (recording starts on ACTION_DOWN, recognition and insertion on ACTION_UP);
 * drag farther than the touch slop to move it instead. 0.1.2: the recording is not cut off the moment the
 * drag starts — it stays on while the finger moves the button and is cancelled when the finger lifts
 * (FloatingGesture). The drop point is saved in absolute screen pixels and reused exactly next time,
 * anywhere on screen including on the keyboard or its enter key.
 */
class FloatingVoiceService : AccessibilityService() {
    private lateinit var wm: WindowManager
    private lateinit var button: FloatingTalkButton
    private lateinit var talk: Talk
    private lateinit var inserter: VoiceInserter
    private lateinit var gesture: FloatingGesture
    private val main = Handler(Looper.getMainLooper())

    private var params: WindowManager.LayoutParams? = null
    private var shown = false
    private var screenW = 0
    private var screenH = 0
    private var minTop = 0
    private var buttonW = 0
    private var buttonH = 0
    private var dragBaseX = 0
    private var dragBaseY = 0
    private var anchorX = 0f
    private var anchorY = 0f
    private var lastMessage = ""

    private val refreshRunnable = Runnable { refresh() }
    private var lastErrorToast = ""

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) hideOverlay()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Store.open(applicationContext)
        wm = getSystemService(WindowManager::class.java)
        inserter = VoiceInserter(this)
        // Twice the system slop: a thumb rolling slightly while holding to talk must stay a press, not a drag.
        gesture = FloatingGesture(ViewConfiguration.get(this).scaledTouchSlop.toFloat() * 2f)
        button = FloatingTalkButton(this).apply { onGesture = ::onTouch }
        talk = Talk(this).also { t ->
            t.onChange = { state ->
                button.state = state
                if (state.message.isNotEmpty() && state.message != lastMessage) toast(state.message)
                lastMessage = state.message
            }
            t.onText = { d -> onDictation(d.text) }
            t.onFeel = ::haptic
            t.onNoPermission = ::onNoMicPermission
        }
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        connected = true
        keyboardSeen = false
        overlayState = "숨김"
        lastErrorToast = ""
        // The keyboard may already be open (or opening this moment): check now and again after its animation.
        refresh()
        refreshSoon()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> refreshSoon()
        }
    }

    /**
     * Samsung's keyboard appears over an animation: at 60 ms the IME window can still be missing or zero-high.
     * Check a few times after each event (each call cancels the earlier pending checks first).
     */
    private fun refreshSoon() {
        main.removeCallbacks(refreshRunnable)
        for (delay in RETRY_MS) main.postDelayed(refreshRunnable, delay)
    }

    override fun onInterrupt() = hideOverlay()

    override fun onUnbind(intent: Intent?): Boolean {
        hideOverlay()
        connected = false
        keyboardSeen = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        main.removeCallbacks(refreshRunnable)
        runCatching { unregisterReceiver(screenOff) }
        hideOverlay()
        connected = false
        keyboardSeen = false
        super.onDestroy()
    }

    // keyboard detection & placement

    private fun refresh() {
        if (!::talk.isInitialized) return
        val imeTop = keyboardTop()
        keyboardSeen = imeTop != null
        if (imeTop == null) { hideOverlay(); return }
        // A password field must not even show the button.
        val focus = if (::inserter.isInitialized) runCatching { inserter.focusedEditor() }.getOrNull()
                    else runCatching { rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
        if (focus?.isPassword == true) { hideOverlay(); return }
        showOverlay(imeTop)
    }

    /** Top edge of the input method window (toolbar included), or null when no keyboard window is up. */
    private fun keyboardTop(): Int? {
        val windows = runCatching { windows }.getOrNull() ?: return null
        var top: Int? = null
        var bestArea = 0L
        for (w in windows) {
            try {
                if (w.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                val r = Rect()
                w.getBoundsInScreen(r)
                val area = r.width().toLong() * r.height()
                if (r.width() > 0 && r.height() > 0 && area >= bestArea) {
                    bestArea = area
                    top = r.top
                }
            } catch (_: Throwable) {
            } finally {
                if (Build.VERSION.SDK_INT < 33) runCatching { w.recycle() }
            }
        }
        return top
    }

    private fun readScreen() {
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = wm.currentWindowMetrics
            screenW = metrics.bounds.width()
            screenH = metrics.bounds.height()
            minTop = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        } else {
            val dm = resources.displayMetrics
            screenW = dm.widthPixels
            screenH = dm.heightPixels
            minTop = statusBarHeight()
        }
    }

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun showOverlay(keyboardTop: Int) {
        readScreen()
        val density = resources.displayMetrics.density
        val (w, h) = OverlayPlacement.size(screenW, density)
        buttonW = w
        buttonH = h
        val gap = (OverlayPlacement.GAP_DP * density).roundToInt()
        val marginEnd = (OverlayPlacement.MARGIN_DP * density).roundToInt()

        if (!shown) {
            val saved = Store.position()
            val (x, y) = OverlayPlacement.restore(saved, screenW, screenH, w, h, keyboardTop, gap, marginEnd, minTop)
            val p = WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            )
            p.gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 30) {
                p.fitInsetsTypes = 0
                p.fitInsetsSides = 0
                p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            p.x = x
            p.y = y
            val failure = runCatching { wm.addView(button, p) }.exceptionOrNull()
            if (failure != null) {
                val name = failure.javaClass.simpleName.ifEmpty { failure.javaClass.name }
                Store.log("overlay could not be added: $name $failure")
                overlayState = "오류($name)"
                val message = "버튼을 띄우지 못했어요: $name"
                if (message != lastErrorToast) { lastErrorToast = message; toast(message) }
                return
            }
            params = p
            shown = true
            overlayState = "표시"
            lastErrorToast = ""
            return
        }

        if (gesture.dragging) return
        val p = params ?: return
        val saved = Store.position()
        val (x, y) = if (saved == null) {
            // Not moved by hand yet: follow the keyboard's top edge (toolbar included) 10dp above it.
            OverlayPlacement.defaultPosition(screenW, screenH, w, h, keyboardTop, gap, marginEnd, minTop)
        } else {
            // Dropped somewhere by hand: stay exactly there (only kept on screen after rotation).
            OverlayPlacement.clamp(saved.first, saved.second, screenW, screenH, w, h, minTop)
        }
        val resized = p.width != w || p.height != h
        if (resized) { p.width = w; p.height = h }
        if (resized || p.x != x || p.y != y) {
            p.x = x
            p.y = y
            runCatching { wm.updateViewLayout(button, p) }
        }
        overlayState = "표시"
    }

    private fun hideOverlay() {
        if (!shown) { if (!overlayState.startsWith("오류")) overlayState = "숨김"; return }
        if (::talk.isInitialized) talk.leave()
        // A drag cut short by the keyboard going away still keeps the spot it reached.
        if (::gesture.isInitialized && gesture.cancel() == FloatingGesture.Step.DRAG_END) savePosition()
        runCatching { wm.removeView(button) }
        shown = false
        params = null
    }

    // touch: hold to talk, drag to move

    private fun onTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!hasMicPermission()) { onNoMicPermission(); return true }
                when (gesture.down(e.rawX, e.rawY)) {
                    FloatingGesture.Step.START_PRESS -> {
                        if (!ensureForeground()) return true
                        talk.press()
                    }
                    else -> {}
                }
            }

            MotionEvent.ACTION_MOVE -> when (gesture.move(e.rawX, e.rawY)) {
                FloatingGesture.Step.DRAG_START -> {
                    // Crossed the slop: the button follows the finger from here. The press is NOT cut off
                    // here (0.1.1 cancelled the recording at this point) — it stays on, lit and listening,
                    // until the finger lifts (Step.DRAG_END).
                    val p = params ?: return true
                    dragBaseX = p.x
                    dragBaseY = p.y
                    anchorX = e.rawX
                    anchorY = e.rawY
                }
                FloatingGesture.Step.DRAG_MOVE -> {
                    val x = dragBaseX + (e.rawX - anchorX).roundToInt()
                    val y = dragBaseY + (e.rawY - anchorY).roundToInt()
                    moveTo(x, y)
                }
                else -> {}
            }

            MotionEvent.ACTION_UP -> when (gesture.up(e.rawX, e.rawY)) {
                FloatingGesture.Step.RELEASE_PRESS -> talk.release(cancelled = false)
                FloatingGesture.Step.DRAG_END -> {
                    // The finger is off: save the drop point, then switch the recording off.
                    savePosition()
                    talk.release(cancelled = true)
                }
                else -> {}
            }

            MotionEvent.ACTION_CANCEL -> when (gesture.cancel()) {
                FloatingGesture.Step.CANCEL_PRESS -> talk.release(cancelled = true)
                FloatingGesture.Step.DRAG_END -> {
                    savePosition()
                    talk.release(cancelled = true)
                }
                else -> {}
            }
        }
        return true
    }

    private fun moveTo(x: Int, y: Int) {
        val p = params ?: return
        val (cx, cy) = OverlayPlacement.clamp(x, y, screenW, screenH, buttonW, buttonH, minTop)
        if (p.x == cx && p.y == cy) return
        p.x = cx
        p.y = cy
        runCatching { wm.updateViewLayout(button, p) }
    }

    private fun savePosition() {
        val p = params ?: return
        Store.savePosition(p.x, p.y)
        Store.log("position saved ${p.x},${p.y}")
    }

    /**
     * Recording needs a microphone foreground service that is already running (Android 11+ background
     * microphone rule). It is normally kept alive from MainActivity; when it is gone, the transparent
     * proxy page brings the app to the foreground for a moment to start it (Android 14/15 refuse a
     * background start), and the user presses again once ready.
     */
    private fun ensureForeground(): Boolean {
        if (VoiceForegroundService.running) return true
        runCatching {
            startActivity(
                Intent(this, MicProxyActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            )
        }
        toast("마이크를 준비하고 있어요. 잠시 후 다시 눌러 주세요")
        return false
    }

    private fun onDictation(text: String) {
        // Focus may have moved while speaking; VoiceInserter looks at the focused field again right now.
        val route = inserter.insert(text)
        Store.log("insert route=$route chars=${text.length}")
    }

    private fun haptic(feel: Talk.Feel) {
        val constant = if (Build.VERSION.SDK_INT >= 30) when (feel) {
            Talk.Feel.TICK -> HapticFeedbackConstants.CLOCK_TICK
            Talk.Feel.START -> HapticFeedbackConstants.CONFIRM
            Talk.Feel.FAIL -> HapticFeedbackConstants.REJECT
        } else HapticFeedbackConstants.VIRTUAL_KEY
        button.performHapticFeedback(constant)
    }

    private fun hasMicPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun onNoMicPermission() {
        toast("누르고 말하기 앱에서 마이크를 허용해 주세요")
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        /** Read by MainActivity's one-line diagnostic. Same process, main thread writes. */
        @Volatile var connected = false
            private set
        @Volatile var keyboardSeen = false
            private set
        @Volatile var overlayState = "숨김"
            private set

        private val RETRY_MS = longArrayOf(60, 200, 500)
    }
}
