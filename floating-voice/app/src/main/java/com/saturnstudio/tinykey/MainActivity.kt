package com.saturnstudio.tinykey

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * One page, three steps: microphone permission, the accessibility service (which shows and removes the
 * floating capsule), and an optional test field to try it right here.
 */
class MainActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var content: LinearLayout
    private lateinit var micChip: TextView
    private lateinit var micButton: Button
    private lateinit var accessChip: TextView
    private lateinit var accessButton: Button
    private lateinit var testField: EditText
    private lateinit var diagView: TextView

    private var micOk = false
    private var accessOk = false

    private val tick = object : Runnable {
        override fun run() {
            refreshState()
            main.postDelayed(this, 700)
        }
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        Store.open(applicationContext)
        buildUi()
        refreshState()
    }

    override fun onResume() {
        super.onResume()
        refreshState()
        main.removeCallbacks(tick)
        main.postDelayed(tick, 700)
    }

    override fun onPause() {
        main.removeCallbacks(tick)
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refreshState()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val micIndex = permissions.indexOf(Manifest.permission.RECORD_AUDIO)
        val granted = micIndex >= 0 && grantResults.getOrNull(micIndex) == PackageManager.PERMISSION_GRANTED
        if (!granted && micIndex >= 0 && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            openAppSettings()
        }
        refreshState()
    }

    // state

    private fun refreshState() {
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val access = isAccessibilityEnabled()
        if (mic != micOk) { micOk = mic; paintMic() }
        if (access != accessOk) { accessOk = access; paintAccess() }
        paintDiag()
        // Start the microphone foreground service while this screen is in front (Android 14/15 rule).
        if (micOk) VoiceForegroundService.start(this)
    }

    /** One grey line at the bottom: what the accessibility service sees right now (for when the button does not show). */
    private fun paintDiag() {
        if (!::diagView.isInitialized) return
        diagView.text = "서비스 연결: ${if (FloatingVoiceService.connected) "ON" else "OFF"} · " +
            "키보드 창: ${if (FloatingVoiceService.keyboardSeen) "감지" else "없음"} · " +
            "오버레이: ${FloatingVoiceService.overlayState}"
    }

    private fun paintMic() {
        setChip(micChip, micOk)
        micButton.visibility = if (micOk) View.GONE else View.VISIBLE
    }

    private fun paintAccess() {
        setChip(accessChip, accessOk)
        accessButton.visibility = if (accessOk) View.GONE else View.VISIBLE
    }

    private fun setChip(chip: TextView, done: Boolean) {
        if (done) {
            chip.text = "완료"
            chip.setTextColor(COLOR_MINT)
            chip.background = rounded(999f, 0x223DDB9E, 0)
        } else {
            chip.text = "필요"
            chip.setTextColor(COLOR_WARN)
            chip.background = rounded(999f, 0x22FF9F0A, 0)
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val am = getSystemService(AccessibilityManager::class.java)
        val mine = ComponentName(this, FloatingVoiceService::class.java)
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        return enabled.any { info ->
            val si = info.resolveInfo?.serviceInfo
            si != null && si.packageName == packageName && si.name == mine.className
        }
    }

    // actions

    private fun askMic() {
        val wanted = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        } else arrayOf(Manifest.permission.RECORD_AUDIO)
        requestPermissions(wanted, 100)
    }

    private fun openAccessibilitySettings() {
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { toast("접근성 설정을 열지 못했어요") }
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun resetPosition() {
        Store.clearPosition()
        toast("버튼이 다음에 키보드 바로 위 오른쪽에 떠요")
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    // screen

    private fun buildUi() {
        val root = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(COLOR_INK) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_INK)
        }
        root.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            val padH = px(20)
            root.setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                content.setPadding(padH, bars.top + px(14), padH, maxOf(bars.bottom, ime.bottom) + px(26))
                insets
            }
        } else {
            content.setPadding(px(20), px(14), px(20), px(26))
        }

        // header
        content.addView(text("누르고 말하기", 28f, COLOR_WHITE, bold = true))
        content.addView(text("삼성 키보드가 올라오면 작은 🎙 버튼이 화면에 떠요. 누르고 말하면 지금 입력칸에 바로 들어가요.", 14f, COLOR_DIM)
            .apply { setLineSpacing(0f, 1.25f); setPadding(0, px(8), 0, px(18)) })

        // 1. microphone
        card("1", "마이크 권한", "말한 내용을 휴대폰 안에서 바로 받아쓰려면 필요해요.") { (c, chip, action) ->
            micChip = chip
            micButton = action("마이크 허용") { askMic() }
            content.addView(c)
        }
        paintMic()

        // 2. accessibility service
        card("2", "접근성 서비스", "키보드가 뜰 때 버튼을 띄우고, 말한 글을 입력칸에 넣어요.\n설정 → 접근성 → 설치된 앱 → 누르고 말하기 → 켜기.\nOne UI에서 '제한된 설정 허용'이 나오면 앱 정보 → 오른쪽 위 ⋮ → 제한된 설정 허용을 먼저 눌러 주세요.") { (c, chip, action) ->
            accessChip = chip
            accessButton = action("접근성 설정 열기") { openAccessibilitySettings() }
            content.addView(c)
        }
        paintAccess()

        // 3. try it
        card("3", "테스트 입력칸 (선택)", "여기를 눌러 삼성 키보드를 띄운 뒤 🎙 버튼을 눌러 말해 보세요.") { (c, _, _) ->
            testField = EditText(this).apply {
                hint = "여기에 받아쓴 글이 들어와요"
                setHintTextColor(0x66FFFFFF)
                setTextColor(COLOR_WHITE)
                textSize = 16f
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                gravity = Gravity.TOP or Gravity.START
                minLines = 3
                setPadding(px(14), px(12), px(14), px(12))
                background = rounded(16f, COLOR_CARD2, 0x33FFFFFF, px(1).toFloat())
                setSingleLine(false)
                setLineSpacing(0f, 1.25f)
            }
            c.addView(testField, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = px(12)
            })
            content.addView(c)
        }

        // footer
        content.addView(text("모든 처리는 이 휴대폰 안에서 이뤄져요 · 인터넷 권한 없음", 12f, 0x66FFFFFF).apply {
            setPadding(0, px(8), 0, px(4))
            gravity = Gravity.CENTER_HORIZONTAL
        })
        diagView = text("", 11.5f, 0x88FFFFFF.toInt()).apply {
            setPadding(0, px(2), 0, px(4))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        content.addView(diagView)
        content.addView(linkButton("버튼 위치 처음 자리로").apply {
            setOnClickListener { resetPosition() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = px(8)
            }
        })

        // Without this the window showed only Theme.Tinykey's ink background (the black screen in 0.1.0).
        setContentView(root)
        root.requestApplyInsets()
    }

    /** One rounded card. Returns the card, its status chip and a factory for its action button. */
    private fun card(number: String, title: String, description: String,
                     onCreate: (Triple<LinearLayout, TextView, (String, () -> Unit) -> Button>) -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(18), px(16), px(18), px(16))
            background = rounded(20f, COLOR_CARD, 0x14FFFFFF, px(1).toFloat())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = px(12)
            }
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val badge = TextView(this).apply {
            text = number
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(COLOR_INK)
            gravity = Gravity.CENTER
            background = rounded(999f, COLOR_MINT, 0)
            layoutParams = LinearLayout.LayoutParams(px(26), px(26)).apply { rightMargin = px(10) }
        }
        val heading = text(title, 18f, COLOR_WHITE, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val chip = TextView(this).apply {
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setPadding(px(10), px(4), px(10), px(4))
            background = rounded(999f, 0x22FF9F0A, 0)
            setTextColor(COLOR_WARN)
        }
        head.addView(badge)
        head.addView(heading)
        head.addView(chip)
        card.addView(head)
        card.addView(text(description, 13.5f, COLOR_DIM).apply {
            setLineSpacing(0f, 1.3f)
            setPadding(0, px(10), 0, 0)
        })
        val actionFactory: (String, () -> Unit) -> Button = { label, onClick ->
            pillButton(label).apply {
                setOnClickListener { onClick() }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48))
                lp.topMargin = px(14)
                layoutParams = lp
                card.addView(this)          // the card is built here, so the action button is added here too
            }
        }
        onCreate(Triple(card, chip, actionFactory))
    }

    private fun pillButton(label: String): Button = Button(this).apply {
        text = label
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(COLOR_INK)
        isAllCaps = false
        stateListAnimator = null
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(COLOR_MINT, COLOR_CYAN)).apply {
            cornerRadius = px(14).toFloat()
        }
        minHeight = 0
        minimumHeight = 0
        setPadding(px(14), 0, px(14), 0)
    }

    private fun linkButton(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 13f
        setTextColor(COLOR_MINT)
        setPadding(px(10), px(8), px(10), px(8))
        isClickable = true
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun rounded(radiusDp: Float, fill: Int, stroke: Int, strokePx: Float = 0f) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = px(radiusDp).toFloat()
            setColor(fill)
            if (strokePx > 0f) setStroke(strokePx.toInt().coerceAtLeast(1), stroke)
        }

    private fun px(v: Number) = (v.toFloat() * resources.displayMetrics.density).toInt()

    private companion object {
        const val COLOR_INK = 0xFF090A0E.toInt()
        const val COLOR_CARD = 0xFF13161C.toInt()
        const val COLOR_CARD2 = 0xFF1C2028.toInt()
        const val COLOR_MINT = 0xFF3DDB9E.toInt()
        const val COLOR_CYAN = 0xFF33C7F2.toInt()
        const val COLOR_WARN = 0xFFFF9F0A.toInt()
        const val COLOR_WHITE = 0xFFFFFFFF.toInt()
        const val COLOR_DIM = 0x99FFFFFF.toInt()
    }
}
