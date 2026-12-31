package com.saturnstudio.tinykey

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.util.Log

class VoiceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.open(this)
        Engine.open(this)
    }
}

enum class Lang(val code: String) {
    AUTO("auto"), KO("ko"), EN("en")
}

/** One recognized utterance. Stays on this device. */
data class Dictation(val text: String, val seconds: Double, val ms: Int)

/**
 * What this small app keeps: the language choice for the reused Engine, and the last place the floating
 * button was dropped. Main thread only. Nothing here touches the network (no INTERNET permission).
 */
@SuppressLint("StaticFieldLeak")
object Store {
    private const val TAG = "tinykey.voice"
    private const val NO_POS = Int.MIN_VALUE
    private lateinit var prefs: SharedPreferences

    var lang: Lang = Lang.AUTO

    fun open(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("floating_voice", Context.MODE_PRIVATE)
    }

    /** Times and errors for debugging; never what was said. */
    fun log(message: String) { Log.i(TAG, message) }

    /** Last drop point in screen pixels (absolute), or null when the user has never moved the button. */
    fun position(): Pair<Int, Int>? {
        if (!::prefs.isInitialized) return null
        val x = prefs.getInt("posX", NO_POS)
        val y = prefs.getInt("posY", NO_POS)
        return if (x == NO_POS || y == NO_POS) null else x to y
    }

    fun savePosition(x: Int, y: Int) {
        if (!::prefs.isInitialized) return
        prefs.edit().putInt("posX", x).putInt("posY", y).apply()
    }

    /** Forget the saved spot: the next keyboard shows the button at the default place above it. */
    fun clearPosition() {
        if (!::prefs.isInitialized) return
        prefs.edit().remove("posX").remove("posY").apply()
    }
}
