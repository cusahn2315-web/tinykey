package com.saturnstudio.tinykey

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View

/**
 * A 1x1 transparent page that exists only for the time it takes to start the microphone foreground
 * service. An accessibility service is bound with BIND_ALLOW_BACKGROUND_ACTIVITY_STARTS, so it may open
 * this page; while it is resumed the app counts as being in the foreground and Android 14/15 accept
 * startForegroundService() with a microphone type. It closes itself as soon as the service is running.
 */
class MicProxyActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var started = false
    private var tries = 0

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val one = View(this).apply { setBackgroundColor(Color.TRANSPARENT) }
        val px = (1 * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        setContentView(one, android.view.ViewGroup.LayoutParams(px, px))
        window.setGravity(Gravity.BOTTOM or Gravity.END)
    }

    override fun onResume() {
        super.onResume()
        if (!started) {
            started = true
            VoiceForegroundService.tryStartFromBackground(this)
            main.postDelayed(::poll, 80)
        }
    }

    private fun poll() {
        if (VoiceForegroundService.running || tries++ > 40) {
            finish()
            return
        }
        main.postDelayed(::poll, 50)
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
