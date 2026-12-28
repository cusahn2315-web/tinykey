package com.saturnstudio.tinykey

import android.app.Activity
import android.os.Bundle
import android.os.Debug
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Debug builds only, for tests over adb:
 *   am start -n com.saturnstudio.tinykey/.BenchActivity                 text fields of several kinds to type into
 *   ... --es selftest a.wav,b.wav                                       recognizes 16 kHz mono files in the app's files folder
 * The texts of the self-test go to the log: they are test recordings.
 */
class BenchActivity : Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 140, 40, 0) }
        val text = InputType.TYPE_CLASS_TEXT
        fun field(name: String, type: Int, action: Int) = EditText(this).apply {
            hint = name
            contentDescription = name
            inputType = type
            imeOptions = action
            setOnEditorActionListener { v, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { v.text = ""; Store.log("sent"); true } else false }
            column.addView(this)
        }
        field("memo", text or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0).requestFocus()
        field("send", text or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, EditorInfo.IME_ACTION_SEND)
        field("search", text, EditorInfo.IME_ACTION_SEARCH)
        field("password", text or InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_DONE)
        field("phone", InputType.TYPE_CLASS_PHONE, EditorInfo.IME_ACTION_NEXT)
        setContentView(column)
        intent.getStringExtra("selftest")?.split(",")?.forEach(::selfTest)
    }

    private fun selfTest(name: String) {
        val bytes = File(filesDir, name).readBytes()
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var at = 12                                      // to the "data" chunk
        while (String(bytes, at, 4) != "data") at += 8 + data.getInt(at + 4)
        val pcm = FloatArray(data.getInt(at + 4) / 2) { data.getShort(at + 8 + 2 * it) / 32768f }
        Engine.transcribe(pcm, Lang.AUTO) { r ->
            val memory = Debug.MemoryInfo().also(Debug::getMemoryInfo).totalPss / 1024
            Store.log("selftest $name %.1f s in %d ms, %d MB: %s %s".format(pcm.size / 16000.0, r.ms, memory, r.text, r.error ?: ""))
        }
    }
}
