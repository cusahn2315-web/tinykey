package com.saturnstudio.tinykey

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

class TinykeyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.open(this)
        Engine.open(this)
    }
}

enum class Lang(val code: String, val label: String, val short: String) {
    AUTO("auto", "자동", "자동"), KO("ko", "한국어", "한"), EN("en", "English", "EN");

    val next get() = entries[(ordinal + 1) % entries.size]
    val menu get() = if (this == AUTO) "자동 (한국어·English)" else label
}

/** One recognized utterance. Stays on this device. */
data class Dictation(val text: String, val seconds: Double, val ms: Int, val date: Long = System.currentTimeMillis(),
                     val id: String = UUID.randomUUID().toString())

/**
 * What tinykey keeps, for the app and the keyboard alike: they are one process. Main thread only. Nothing here touches
 * the network (the app has no permission for it): text and settings stay in the app's own storage.
 */
@SuppressLint("StaticFieldLeak")          // the application context
object Store {
    const val HISTORY_LIMIT = 200
    private const val TAG = "tinykey"
    private lateinit var prefs: SharedPreferences
    private lateinit var historyFile: AtomicFile
    private val writer = Executors.newSingleThreadExecutor()

    private var langState by mutableStateOf(Lang.AUTO)
    private var saveHistoryState by mutableStateOf(true)
    private var fitKeysState by mutableStateOf(true)
    private val fits = mutableStateMapOf<Boolean, TouchFit>()          // by the width of the keys: wide or not

    var history by mutableStateOf(listOf<Dictation>())
        private set
    var lastResult by mutableStateOf<Dictation?>(null)
        private set
    /** Typed by the keyboard since this process began. */
    var keyboardDictations by mutableIntStateOf(0)
        private set
    /** The app's own screen is in front. */
    var appVisible = false

    fun open(context: Context) {
        prefs = context.getSharedPreferences("tinykey", Context.MODE_PRIVATE)
        historyFile = AtomicFile(File(context.filesDir, "history.json"))
        langState = Lang.entries.firstOrNull { it.code == prefs.getString("lang", null) } ?: Lang.AUTO
        saveHistoryState = prefs.getBoolean("saveHistory", true)
        fitKeysState = prefs.getBoolean("fitKeys", true)
        for (wide in listOf(false, true)) fits[wide] = readFit(wide)
        history = readHistory()
    }

    // settings

    var lang: Lang
        get() = langState
        set(v) { langState = v; prefs.edit().putString("lang", v.code).apply() }

    var saveHistory: Boolean
        get() = saveHistoryState
        set(v) {
            if (saveHistoryState && !v) clearHistory()
            saveHistoryState = v
            prefs.edit().putBoolean("saveHistory", v).apply()
        }

    /** The letter keys follow the hand. */
    var fitKeys: Boolean
        get() = fitKeysState
        set(v) { fitKeysState = v; prefs.edit().putBoolean("fitKeys", v).apply() }

    /** The microphone stays open while the keyboard is there. */
    var keepMic by observedFlag("keepMic")

    /** The keyboard shows the letter keys instead of the big button ... */
    var letters by flag("letters", false)
    /** ... for Korean. */
    var hangul by flag("hangul", true)

    var onboarded by observedFlag("onboarded")
    var usedElsewhere by observedFlag("usedElsewhere")
    var fitOffered by observedFlag("fitOffered")

    private val stepState by lazy { mutableIntStateOf(prefs.getInt("onboardingStep", 0)) }
    var onboardingStep: Int
        get() = stepState.intValue
        set(v) { stepState.intValue = v; prefs.edit().putInt("onboardingStep", v).apply() }

    var practiced: Set<String>?
        get() = prefs.getStringSet("practiced", null)
        set(v) { prefs.edit().putStringSet("practiced", v).apply() }

    private class Flag(val name: String, val default: Boolean) {
        operator fun getValue(s: Store, p: Any?) = s.prefs.getBoolean(name, default)
        operator fun setValue(s: Store, p: Any?, v: Boolean) { s.prefs.edit().putBoolean(name, v).apply() }
    }

    private class ObservedFlag(val name: String) {
        private val state by lazy { mutableStateOf(prefs.getBoolean(name, false)) }
        operator fun getValue(s: Store, p: Any?) = state.value
        operator fun setValue(s: Store, p: Any?, v: Boolean) { state.value = v; prefs.edit().putBoolean(name, v).apply() }
    }

    private fun flag(name: String, default: Boolean) = Flag(name, default)
    private fun observedFlag(name: String) = ObservedFlag(name)

    // where the thumbs land

    fun touchFit(wide: Boolean) = fits[wide] ?: TouchFit()

    fun setTouchFit(wide: Boolean, fit: TouchFit) {
        fits[wide] = fit
        val json = JSONObject()
        fit.spots.forEach { (key, s) -> json.put(key.toString(), JSONArray(listOf(s.x, s.y, s.n))) }
        prefs.edit().putString(fitName(wide), json.toString()).apply()
    }

    private fun fitName(wide: Boolean) = if (wide) "touchFitWide" else "touchFit"

    private fun readFit(wide: Boolean): TouchFit = runCatching {
        val json = JSONObject(prefs.getString(fitName(wide), null) ?: return TouchFit())
        TouchFit(json.keys().asSequence().associate { key ->
            val a = json.getJSONArray(key)
            key[0] to TouchFit.Spot(a.getDouble(0), a.getDouble(1), a.getDouble(2))
        })
    }.getOrDefault(TouchFit())

    // history

    /** [byKeyboard]: typed into a field, of this app or another. [secret]: the field asked not to be remembered. */
    fun add(item: Dictation, byKeyboard: Boolean, secret: Boolean = false) {
        if (!secret) {
            lastResult = item
            if (saveHistory) { history = (listOf(item) + history).take(HISTORY_LIMIT); writeHistory() }
        }
        if (byKeyboard) {
            keyboardDictations += 1
            if (!appVisible && !usedElsewhere) usedElsewhere = true
        }
    }

    fun delete(item: Dictation) {
        history = history.filter { it.id != item.id }
        if (lastResult?.id == item.id) lastResult = null
        writeHistory()
    }

    fun clearHistory() {
        history = emptyList()
        lastResult = null
        writeHistory()
    }

    private fun writeHistory() {
        val items = history
        writer.execute {
            val json = JSONArray()
            items.forEach {
                json.put(JSONObject().put("id", it.id).put("text", it.text).put("date", it.date).put("seconds", it.seconds).put("ms", it.ms))
            }
            val out = historyFile.startWrite()
            try {
                out.write(json.toString().toByteArray())
                historyFile.finishWrite(out)
            } catch (e: Exception) {
                historyFile.failWrite(out)
                log("writing the history failed: $e")
            }
        }
    }

    private fun readHistory(): List<Dictation> = runCatching {
        val json = JSONArray(String(historyFile.readFully()))
        (0 until json.length()).map { json.getJSONObject(it) }.map {
            Dictation(it.getString("text"), it.getDouble("seconds"), it.getInt("ms"), it.getLong("date"), it.getString("id"))
        }
    }.getOrDefault(emptyList())

    /** Times and errors for debugging; never what was said or typed. */
    fun log(message: String) { Log.i(TAG, message) }
}
