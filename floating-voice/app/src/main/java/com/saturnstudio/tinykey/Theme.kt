package com.saturnstudio.tinykey

import android.content.res.Configuration
import android.graphics.Color
import android.view.View

/** tinykey's look: near-black ink, a mint-to-cyan "signal" gradient, and a warm red while listening. */
object Theme {
    const val MINT = 0xFF3DDB9E.toInt()
    const val CYAN = 0xFF33C7F2.toInt()
    const val LISTEN = 0xFFFF5461.toInt()
    const val LISTEN_END = 0xFFFF855C.toInt()
    const val INK = 0xFF090A0E.toInt()
    const val INK2 = 0xFF13161C.toInt()
    const val BLUE = 0xFF0A84FF.toInt()
}

class Palette private constructor(val board: Int, val key: Int, val special: Int, val label: Int, val shadow: Int, val dark: Boolean) {
    companion object {
        private val DARK = Palette(0xFF2B2B2B.toInt(), 0xFF6B6B6B.toInt(), 0xFF454545.toInt(), Color.WHITE, 0x66000000, true)
        private val LIGHT = Palette(0xFFD1D6DE.toInt(), Color.WHITE, 0xFFB0B5BF.toInt(), Color.BLACK, 0x4D000000, false)
        fun of(dark: Boolean) = if (dark) DARK else LIGHT
    }
}

fun Int.alpha(a: Double) = Color.argb((255 * a).toInt(), Color.red(this), Color.green(this), Color.blue(this))

/** An unfolded phone or a tablet. The thumbs reach differently there: these keys have a fit of their own. */
val Configuration.wide get() = screenWidthDp >= 500

/** A phone on its side, held differently again: plain keys, nothing to learn, and less height. */
val Configuration.phoneSideways get() = wide && orientation == Configuration.ORIENTATION_LANDSCAPE && smallestScreenWidthDp < 600

val View.density get() = resources.displayMetrics.density
fun View.dp(v: Number) = (v.toFloat() * density)
