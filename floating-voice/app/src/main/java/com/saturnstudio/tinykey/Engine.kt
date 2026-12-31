package com.saturnstudio.tinykey

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import org.json.JSONArray
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** tinyasr over the bundled Korean and English models. All on-device, all on one thread. */
@SuppressLint("StaticFieldLeak")
object Engine {
    private const val KOREAN = "models/ko.tzf"
    private const val ENGLISH = "models/en-es-it-pt.tzf"

    private lateinit var assets: AssetManager
    private val main = Handler(Looper.getMainLooper())
    private val queue = ScheduledThreadPoolExecutor(1) { Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY); it.run() }, "tinyasr") }
    private var idle: ScheduledFuture<*>? = null

    // Only the queue touches these. One recognizer at a time: a keyboard should stay small.
    private var recognizer = 0L
    private var recognizerFile = KOREAN
    private var languageId = 0L

    fun open(context: Context) {
        assets = context.assets
        runCatching { System.loadLibrary("tinykey") }.onFailure {
            loadError = it
            Store.log("engine library not loaded: $it")
        }
    }

    private var loadError: Throwable? = null

    /** Loads what the next recognition will most likely need, while the user is still talking. */
    fun prepare(lang: Lang) = run {
        if (lang == Lang.AUTO) languageId()
        recognizer(if (lang == Lang.AUTO) recognizerFile else file(lang.code))
    }

    class Result(val text: String?, val ms: Int, val error: Throwable?)

    /** 16 kHz mono PCM -> text. [done] runs on the main thread. */
    fun transcribe(pcm: FloatArray, lang: Lang, done: (Result) -> Unit) = run {
        val t = System.nanoTime()
        val text = runCatching { recognize(pcm, lang) }
        val ms = ((System.nanoTime() - t) / 1_000_000).toInt()
        main.post { done(Result(text.getOrNull(), ms, text.exceptionOrNull())) }
    }

    /** Gives the memory back, now or a little after the last use. */
    fun unload() = queue.execute { free() }

    private fun run(work: () -> Unit) {
        queue.execute {
            idle?.cancel(false)
            runCatching(work).onFailure { Store.log("engine: $it") }
            idle = queue.schedule(::free, 60, TimeUnit.SECONDS)
        }
    }

    private fun recognize(pcm: FloatArray, lang: Lang): String {
        loadError?.let { throw IllegalStateException("engine library not loaded", it) }
        // Korean when it hears no speech.
        val code = if (lang == Lang.AUTO) detect(languageId(), pcm, "ko,en") ?: "ko" else lang.code
        val json = String(recognize(recognizer(file(code)), code, pcm))
        val text = StringBuilder()
        for (line in json.lineSequence().filter { it.isNotBlank() }) {
            val words = JSONArray(line)
            for (i in 0 until words.length()) {
                val w = words.getJSONObject(i)
                if (text.isNotEmpty() && !w.optBoolean("join") && !text.endsWith("\n")) text.append(' ')
                text.append(w.optString("text"))
            }
        }
        return text.trim().toString()
    }

    private fun file(code: String) = if (code == "en") ENGLISH else KOREAN

    private fun recognizer(file: String): Long {
        val threads = pinToBigCores()
        if (recognizer != 0L && recognizerFile == file) return recognizer
        val t = System.nanoTime()
        if (recognizer != 0L) freeRecognizer(recognizer)
        recognizer = 0
        recognizer = loadRecognizer(assets, file, threads.coerceIn(1, 4))
        recognizerFile = file
        Store.log("loaded $file in ${(System.nanoTime() - t) / 1_000_000} ms, $threads big cores")
        return recognizer
    }

    private fun languageId(): Long {
        val threads = pinToBigCores()
        if (languageId == 0L) languageId = loadLanguageId(assets, threads.coerceIn(1, 4))
        return languageId
    }

    private fun free() {
        if (recognizer != 0L) freeRecognizer(recognizer)
        if (languageId != 0L) freeLanguageId(languageId)
        recognizer = 0
        languageId = 0
    }

    private external fun pinToBigCores(): Int
    private external fun loadRecognizer(assets: AssetManager, name: String, threads: Int): Long
    private external fun freeRecognizer(models: Long)
    private external fun loadLanguageId(assets: AssetManager, threads: Int): Long
    private external fun freeLanguageId(model: Long)
    private external fun detect(model: Long, pcm: FloatArray, candidates: String): String?
    private external fun recognize(models: Long, lang: String, pcm: FloatArray): ByteArray
}
