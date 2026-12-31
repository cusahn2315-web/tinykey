package com.saturnstudio.tinykey

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Hold: record. Release: recognize. For the keyboard and the app's own "try it here" button. Main thread only. */
class Talk(private val context: Context) {
    enum class Phase { IDLE, STARTING, LISTENING, PROCESSING, DONE }     // STARTING: pressed, the microphone is opening
    enum class Feel { TICK, START, FAIL }

    /** What the button shows. */
    data class State(val phase: Phase = Phase.IDLE, val cancelArmed: Boolean = false, val level: Double = 0.0,
                     val elapsed: Double = 0.0, val message: String = "")

    var state = State()
        private set(v) { if (field != v) { field = v; onChange(v) } }
    var onChange: (State) -> Unit = {}
    var onText: (Dictation) -> Unit = {}
    var onFeel: (Feel) -> Unit = {}
    var onNoPermission: () -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private val mic = Mic(context).also { it.onAudio = ::heard; it.onEnded = ::micEnded }
    private var pressing = false
    private var take = 0                      // one per press; a result of an earlier take is dropped
    private var samples = FloatArray(0)
    private var count = 0
    private var loudness = Loudness()
    private var pressedAt = 0L
    private var heardAt = 0L                  // first audio of this take

    val granted get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** False if no new recording begins: still busy with the last one, or no microphone. */
    fun press(): Boolean {
        if (state.phase != Phase.IDLE && state.phase != Phase.DONE) return false
        if (!granted) { flash("마이크를 허용하면 받아쓸 수 있어요"); onNoPermission(); return false }
        val current = ++take
        pressing = true
        samples = FloatArray(Mic.RATE * 10)
        count = 0
        loudness = Loudness()
        heardAt = 0
        pressedAt = SystemClock.uptimeMillis()
        state = State(Phase.STARTING)
        mic.start()
        Engine.prepare(Store.lang)
        main.postDelayed({
            if (take != current || !pressing || heardAt != 0L) return@postDelayed
            abandon("마이크가 켜지지 않았어요. 다시 눌러 주세요")
            mic.renew()
        }, 3000)
        return true
    }

    fun arm(cancel: Boolean) {
        if (!pressing) return
        state = state.copy(cancelArmed = cancel)
        onFeel(Feel.TICK)
    }

    fun release(cancelled: Boolean) {
        if (!pressing) return
        if (cancelled) { onFeel(Feel.TICK); abandon(null); return }
        if (heardAt == 0L || SystemClock.uptimeMillis() - heardAt < 300) {
            abandon("버튼을 누른 채로 말하고, 다 말하면 떼세요")
            return
        }
        letGo()
        // People let go on their last syllable, and the last buffers are still on their way.
        val current = take
        main.postDelayed({ if (take == current && state.phase == Phase.PROCESSING) recognize() }, 250)
    }

    /** The microphone stays open from now on, also between two presses. */
    fun hold(on: Boolean) = mic.hold(on && granted)

    /** The keyboard or the app went away while the button was down. What is already being recognized goes on. */
    fun leave() { if (pressing) release(cancelled = true) }

    private fun heard(pcm: FloatArray) {
        if (heardAt == 0L) {
            if (pcm.all { it == 0f }) return      // some devices begin with silence before the microphone is really open
            heardAt = SystemClock.uptimeMillis()
            Store.log("listening after ${heardAt - pressedAt} ms")
            onFeel(Feel.START)
        }
        if (count + pcm.size > samples.size) samples = samples.copyOf(samples.size * 2)
        pcm.copyInto(samples, count)
        count += pcm.size
        loudness.hear(pcm)
        if (!pressing) return                     // the short tail after the release
        state = state.copy(phase = Phase.LISTENING, level = loudness.level, elapsed = (SystemClock.uptimeMillis() - heardAt) / 1000.0)
        if (count >= Mic.RATE * MAX_SECONDS) release(cancelled = false)
    }

    /** The button is up (or as good as): show "processing". */
    private fun letGo() {
        pressing = false
        state = State(Phase.PROCESSING)
        onFeel(Feel.TICK)
    }

    private fun abandon(why: String?) {
        take++
        mic.stop()
        pressing = false
        samples = FloatArray(0)
        count = 0
        state = State()
        if (why != null) { onFeel(Feel.FAIL); flash(why) }
    }

    /** The microphone closed by itself (a call, another app ...). Keep what was said, if anything. */
    private fun micEnded(reason: String) {
        Store.log("mic ended: $reason")
        if (!pressing) return                     // in the tail: recognition starts anyway
        if (count > Mic.RATE / 2) { letGo(); recognize() } else abandon("마이크를 켜지 못했어요. 다시 눌러 주세요")
    }

    private fun recognize() {
        mic.stop()
        val pcm = samples.copyOf(count)
        samples = FloatArray(0)
        count = 0
        val current = take
        Engine.transcribe(pcm, Store.lang) { r -> if (take == current) finish(r, pcm.size.toDouble() / Mic.RATE) }
    }

    private fun finish(r: Engine.Result, seconds: Double) {
        state = State()
        if (r.text == null) {
            Store.log("recognition failed: ${r.error}")
            onFeel(Feel.FAIL)
            flash("받아쓰지 못했어요. 다시 말해 주세요")
            return
        }
        Store.log("%.1f s in %d ms, %d chars".format(seconds, r.ms, r.text.length))
        if (r.text.isEmpty()) { onFeel(Feel.FAIL); flash("아무 말도 들리지 않았어요"); return }
        state = State(Phase.DONE)
        onText(Dictation(r.text, seconds, r.ms))
        val current = take
        main.postDelayed({ if (take == current && state.phase == Phase.DONE) state = State() }, 1100)
    }

    private fun flash(text: String) {
        state = state.copy(message = text)
        main.postDelayed({ if (state.message == text) state = state.copy(message = "") }, 3000)
    }

    private companion object { const val MAX_SECONDS = 180 }
}
