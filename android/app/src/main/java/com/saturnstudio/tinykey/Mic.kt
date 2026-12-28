package com.saturnstudio.tinykey

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * The microphone, on from start() to stop(). 16 kHz mono in pieces of 20 ms, on the main thread; nothing is stored.
 * While it is held it stays open in between as well, and what it hears then is thrown away at once.
 */
class Mic(context: Context) {
    var onAudio: (FloatArray) -> Unit = {}
    /** It ended by itself (another app took it, a failure): never after stop(). */
    var onEnded: (String) -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val others = Executors.newSingleThreadExecutor()
    private var source: Source? = null        // the open microphone
    private var held = false
    @Volatile private var take = 0            // which one, or 0 between stop() and start()
    private var takes = 0

    // Music pauses while you talk; otherwise the microphone would hear it.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .build()

    fun start() {
        if (source == null) open()
        take = ++takes
        others.execute { audio.requestAudioFocus(focus) }     // slow, and the microphone need not wait for it
    }

    fun stop() {
        if (take == 0) return
        take = 0
        others.execute { audio.abandonAudioFocusRequest(focus) }
        if (!held) close()
    }

    /** Keeps the microphone open between takes, so that the next one begins at once. If it ends, the next take opens it anew. */
    fun hold(on: Boolean) {
        held = on
        if (on && source == null) open()
        if (!on && take == 0) close()
    }

    /** Starts over with another one, after one that stayed silent. */
    fun renew() {
        close()
        if (held) open()
    }

    private fun open() { source = Source().also { it.begin() } }

    private fun close() {
        source?.on = false
        source = null
    }

    private inner class Source {
        @Volatile var on = true

        fun begin() = thread(name = "mic") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            var record: AudioRecord? = null
            var why: String? = null
            try {
                record = open()
                val raw = ShortArray(RATE / 50)
                while (on && why == null) {
                    val n = record.read(raw, 0, raw.size)
                    if (n < 0) why = "read $n"
                    val current = take
                    if (n <= 0 || current == 0) continue
                    val pcm = FloatArray(n) { raw[it] / 32768f }
                    main.post { if (take == current && source === this) onAudio(pcm) }
                }
            } catch (e: Exception) {
                why = e.toString()
            } finally {
                record?.release()                     // the system's microphone indicator goes off here
            }
            if (why != null) main.post { if (source === this) ended(why) }
        }

        @SuppressLint("MissingPermission")            // Talk asks before it starts
        private fun open(): AudioRecord {
            val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
            val least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val record = AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(format).setBufferSizeInBytes(maxOf(least, RATE)).build()
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "the microphone is in use" }
            return record
        }
    }

    private fun ended(why: String) {
        source = null
        if (take == 0) { Store.log("held mic ended: $why"); return }
        stop()
        onEnded(why)
    }

    companion object { const val RATE = 16_000 }
}
