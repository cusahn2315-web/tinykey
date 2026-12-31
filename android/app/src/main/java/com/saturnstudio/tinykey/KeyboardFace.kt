package com.saturnstudio.tinykey

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi
import kotlin.math.ceil

/** 삼성 One UI 천지인 자판이 화면 맨 아래에 비워 두는 여백 비율(화면 너비 대비). 1043px 스크린샷 실측 36px / 1043px = 0.0345. */
internal const val CHEON_BOTTOM_RATIO = 0.0345

/** 천지인 아래 여백의 최소값(px): ceil(화면 너비 × 0.0345) → 1043px이면 36px, 1080px이면 38px. */
internal fun cheonBottomMin(widthPx: Int): Int = ceil(widthPx * CHEON_BOTTOM_RATIO).toInt()

/**
 * 천지인 자판일 때 KeyboardFace가 아래에 줄 패딩(px). lettersFace가 이미 아래 [lettersPad] px를 비우므로 그만큼 빼고,
 * 3버튼 내비게이션 바처럼 bottomInset이 더 크면 그 값을 그대로 쓴다 (이중으로 띄우지 않는다).
 */
internal fun cheonBottomPadding(widthPx: Int, bottomInset: Int, lettersPad: Int): Int =
    maxOf(bottomInset, maxOf(0, cheonBottomMin(widthPx) - lettersPad))

/**
 * 아래 여백을 뺀 키보드 본체 높이(dp). 천지인은 키판 4줄(화면 너비 × 0.714) + 도구 줄 52dp,
 * 영문·숫자·기호 쪽은 원래 고정 높이 그대로다.
 */
internal fun keyboardBodyDp(widthPx: Int, density: Float, cheon: Boolean, sideways: Boolean, big: Boolean): Double = when {
    big -> if (sideways) 190.0 else 226.0
    cheon -> if (sideways) 240.0 else widthPx / density * 0.714 + 52
    else -> if (sideways) 208.0 else 264.0
}

/** What the keyboard asks for. */
interface KeyboardActions {
    fun press()
    fun arm(cancel: Boolean)
    fun release(cancelled: Boolean)
    fun nextLanguage()
    fun chooseKeyboard()
    fun takeLanguageBack()
    fun closeBubble()
    fun showLetters(on: Boolean)
    fun key(key: Key, at: Pt?)
    fun moveCursor(steps: Int)
    fun paste()
    fun showCopies(on: Boolean)
    fun pasteCopy(text: String)
    /** Null: all of them. */
    fun deleteCopy(text: String?)
}

/** The keyboard: the big hold-to-talk button, or the letter keys below a slim one, or what was copied to choose from. */
@SuppressLint("ViewConstructor")
class KeyboardFace(context: Context, private val actions: KeyboardActions) : FrameLayout(context) {
    var onScreenOff: () -> Unit = {}

    /** After a fold, a turn or a new theme the system makes a new face, but tells it about the navigation bar only when asked. */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(clearing)
        removeCallbacks(again)
    }

    /** From Android 15 on the keyboard reaches behind the navigation bar. */
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 35) {
            val told = bar(insets)
            if (told > 0) bottomInset = told else post(clearing)
        }
        return insets
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        placeBubble()
        if (changed) post(clearing)
    }

    /** The keyboard is on screen again. The bar may follow a moment later, and what the system said before may be old. */
    fun shown() {
        requestApplyInsets()
        post(clearing)
        removeCallbacks(again)
        postDelayed(again, 400)
    }

    private val clearing = Runnable { clearBar() }
    private val again = Runnable { requestApplyInsets(); clearBar() }

    /**
     * Looks for itself how far the navigation bar lies over the keys. What the system tells is not enough on Samsung
     * phones: there the bar still covered the bottom row in 0.1.2.
     */
    private fun clearBar() {
        if (Build.VERSION.SDK_INT < 35 || !isAttachedToWindow || height == 0) return
        val at = IntArray(2)
        var bar = rootWindowInsets?.let(::bar) ?: 0
        if (bar == 0) {                          // no bar below, or nobody said so: ask about the whole screen
            val screen = context.getSystemService(WindowManager::class.java).currentWindowMetrics
            rootView.getLocationOnScreen(at)
            if (at[1] + rootView.height >= screen.bounds.bottom) bar = screen.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        }
        getLocationInWindow(at)
        bottomInset = maxOf(0, bar - (rootView.height - at[1] - height))
    }

    @RequiresApi(30)
    private fun bar(insets: WindowInsets) = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).bottom

    override fun onScreenStateChanged(state: Int) {
        super.onScreenStateChanged(state)
        if (state == SCREEN_STATE_OFF) onScreenOff()
    }

    data class Look(
        val talk: Talk.State = Talk.State(),
        val lang: Lang = Lang.AUTO,
        val letters: Boolean = false,
        val hangul: Boolean = true,
        val shift: Typer.Shift = Typer.Shift.OFF,
        val returnLabel: String? = null,
        val secret: Boolean = false,
        val offsets: Map<Char, Pt> = emptyMap(),
        val bubble: Tip? = null,
        val paste: Boolean = true,
        val copies: List<String>? = null,        // shown instead of the keys
        val cheonjiin: Boolean = false,          // 한글을 천지인 10키로 친다
    )

    private val palette = Palette.of(context.resources.configuration.isNight)
    private var look: Look? = null
    private var page = KeyLayout.Page.LETTERS
    private var tint = palette.board

    /** What the navigation bar takes below the keys, on systems where the keyboard reaches behind it. */
    private var bottomInset = 0
        set(v) { if (field != v) { field = v; syncBottom() } }

    /**
     * The bottom padding the keys actually get: the bar inset, or at least the 천지인 gap (삼성 키보드 실측 비율).
     * The same value goes into onMeasure's total height, so the weighted board keeps its full height.
     */
    private var bottomSpace = 0
        set(v) {
            if (field != v) {
                field = v
                setPadding(0, headroom, 0, v)
                requestLayout()
            }
        }

    /** 한글·글자 자판·세로일 때만 삼성 천지인 여백을 보장한다 (영문·기호·가로는 원래 inset 그대로). */
    private fun isCheonPortrait() = look?.cheonjiin == true && look?.hangul == true &&
        page == KeyLayout.Page.LETTERS && !resources.configuration.phoneSideways

    /** 지금 너비 기준으로 아래 패딩을 다시 맞춘다. 천지인↔다른 자판 전환과 내비게이션 바 inset 변경 때 부른다. */
    private fun syncBottom(widthPx: Int = width) {
        val w = widthPx.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        bottomSpace = if (isCheonPortrait()) cheonBottomPadding(w, bottomInset, px(LETTERS_BOTTOM_DP)) else bottomInset
    }

    /**
     * Empty space above the keys, where touches still go to the app. A keyboard hears nothing of a finger beyond its own
     * window (the system holds it at the edge), and sliding up from the button to cancel needs room.
     */
    val headroom = dp(56).toInt()

    // the big button
    private val language = chip { actions.nextLanguage() }
    private val hint = TextView(context).apply {
        textSize = 13f
        gravity = Gravity.CENTER
        maxLines = 1
        setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val toLetters = chip { actions.showLetters(true) }.apply { title = "가A"; contentDescription = "글자 자판"; onHold = { actions.chooseKeyboard() }; heldSpoken = "키보드 목록" }
    private val bigPaste = chip { actions.paste() }.pasting().apply { insetDp = 4f; iconDp = 17f }
    private val bigButton = TalkButton(context).wired()
    private val enter = key(R.drawable.ic_return, "줄바꿈") { actions.key(Key.Enter, null) }
    private val talkFace = column(8) {
        setPadding(px(6), px(6), px(6), px(4))
        add(row(8) {
            add(language, 64, 28)
            add(hint, 0, MATCH, 1f)
            add(row(0) { add(bigPaste, 56); add(toLetters, 64) }, WRAP, 28)
        }, MATCH, 30)
        add(bigButton, MATCH, 0, 1f)
        add(row(6) {
            for (s in listOf(",", ".", "?")) add(key(0, s, letter = true) { actions.key(Key.Char(s[0]), null) }.apply { title = s; textDp = 20f }, 36)
            add(key(0, "스페이스", letter = true) { actions.key(Key.Space, null) }.apply { title = "스페이스" }, 0, MATCH, 1f)
            add(key(R.drawable.ic_backspace, "지우기") { actions.key(Key.Delete, null) }.apply { repeats = true }, 48)
            add(enter, 60)
        }, MATCH, 44)
    }

    // the letters
    private val slimButton = TalkButton(context, compact = true).wired()
    private val slimPaste = chip { actions.paste() }.pasting().apply { insetDp = 0f }
    private val board = LetterBoard(context).also { b ->
        b.onKey = { key, at ->
            if (key is Key.Page) { page = key.page; refreshBoard(); syncBottom(); requestLayout() } else {
                if ((key == Key.Space || key == Key.Hangul) && page != KeyLayout.Page.LETTERS) { page = KeyLayout.Page.LETTERS; refreshBoard(); syncBottom(); requestLayout() }
                actions.key(key, at)
            }
        }
        b.onCursor = { actions.moveCursor(it) }
        b.onHangulHeld = { switched -> if (switched) actions.takeLanguageBack(); actions.chooseKeyboard() }
        b.plain = context.resources.configuration.phoneSideways
    }
    private val lettersFace = column(4) {
        setPadding(0, px(6), 0, px(LETTERS_BOTTOM_DP))
        add(row(8) {
            setPadding(px(6), 0, px(6), 0)
            add(slimButton, 0, MATCH, 1f)
            add(slimPaste, 46)
            add(key(R.drawable.ic_expand, "큰 말하기 버튼") { actions.showLetters(false) }.apply { radiusDp = 14f; raised = false }, 46)
        }, MATCH, 40)
        add(board, MATCH, 0, 1f)
    }

    // what was copied
    private val clear = TextView(context).apply {
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(px(14), 0, px(8), 0)
        setOnClickListener { if (sure) actions.deleteCopy(null) else sure = true }
    }
    private var sure = false                     // it is easily hit by a finger that comes from the paste key
        set(v) {
            field = v
            clear.text = if (v) "한 번 더 누르면 다 지워요" else "모두 지우기"
            clear.setTextColor(if (v) Theme.LISTEN else palette.label.alpha(0.6))
        }
    private val nothing = TextView(context).apply {
        text = "아직 복사한 글이 없어요"
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(palette.label.alpha(0.6))
    }
    private var copies = emptyList<String>()
    private val cards = object : BaseAdapter() {
        override fun getCount() = copies.size
        override fun getItem(i: Int) = copies[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup) = card(copies[i]).apply { layoutParams = AbsListView.LayoutParams(MATCH, px(62)) }
    }
    private val cardGrid = GridView(context).apply {
        numColumns = maxOf(2, resources.configuration.screenWidthDp / 190)
        horizontalSpacing = px(6)
        verticalSpacing = px(6)
        setPadding(0, 0, 0, px(6))
        clipToPadding = false
        isVerticalScrollBarEnabled = false
        selector = ColorDrawable(0)
        adapter = cards
    }
    private val copiesFace = column(8) {
        clipChildren = true                      // the cards scroll away below the title
        setPadding(px(6), px(6), px(6), 0)
        add(row(12) {
            add(key(R.drawable.ic_back, "키보드로 돌아가기") { actions.showCopies(false) }.apply { radiusDp = 14f; raised = false }, 46)
            add(TextView(context).apply {
                text = "복사 기록"
                textSize = 15f
                typeface = Typeface.create(Typeface.DEFAULT, 600, false)
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(palette.label)
            }, 0, MATCH, 1f)
            add(clear, WRAP)
        }, MATCH, 36)
        add(cardGrid, MATCH, 0, 1f)
        add(nothing, MATCH, 0, 1f)
    }

    private fun fillCopies(new: List<String>) {
        sure = false
        copies = new
        cards.notifyDataSetChanged()
        for (v in listOf(clear, cardGrid)) v.visibility = if (new.isEmpty()) GONE else VISIBLE
        nothing.visibility = if (new.isEmpty()) VISIBLE else GONE
    }

    /** Two lines of a copied text. A tap pastes it, the cross deletes it. */
    private fun card(copy: String) = row(0) {
        fun plate(color: Int) = LayerDrawable(Array(2) { GradientDrawable().apply { cornerRadius = dp(9); setColor(if (it == 0) palette.shadow else color) } })
            .apply { setLayerInset(0, 0, px(1), 0, 0); setLayerInset(1, 0, 0, 0, px(1)) }
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), plate(palette.special))
            addState(intArrayOf(), plate(palette.key))
        }
        val shown = copy.take(300).trim().replace(Regex("\\s+"), " ")
        contentDescription = shown
        setOnClickListener { actions.pasteCopy(copy) }
        add(TextView(context).apply {
            text = shown
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(palette.label)
            setPadding(px(12), 0, 0, 0)
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, 0, MATCH, 1f)
        add(ImageView(context).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(palette.label.alpha(0.45))
            setPadding(px(11), px(23), px(12), px(24))
            contentDescription = "지우기"
            setOnClickListener { actions.deleteCopy(copy) }
        }, 38)
    }

    private val bubble = KeyBubble(context, palette.dark) { actions.closeBubble() }.apply { visibility = GONE }

    init {
        background = InsetDrawable(ColorDrawable(palette.board), 0, headroom, 0, 0)
        setPadding(0, headroom, 0, 0)
        clipChildren = false
        clipToPadding = false
        layoutDirection = LAYOUT_DIRECTION_LTR
        isMotionEventSplittingEnabled = true
        hint.setTextColor(palette.label.alpha(0.6))
        addView(talkFace, LayoutParams(MATCH, MATCH))
        addView(lettersFace, LayoutParams(MATCH, MATCH))
        addView(copiesFace, LayoutParams(MATCH, MATCH))
        addView(bubble, LayoutParams(WRAP, WRAP))
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val sideways = resources.configuration.phoneSideways
        val big = look?.letters != true && look?.copies == null
        val widthPx = MeasureSpec.getSize(widthSpec).takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        // 천지인 자판은 삼성 키보드처럼 4줄×4칸. 키판 높이 = 화면 너비 × 0.714 (One UI 스크린샷을 픽셀로 잰 비율),
        // 그 위에 도구 줄(받아쓰기·붙여넣기·펼치기) 52dp. 영문과 숫자·기호 쪽은 원래 높이 그대로.
        val cheon = look?.cheonjiin == true && look?.hangul == true && page == KeyLayout.Page.LETTERS
        val h = keyboardBodyDp(widthPx, density, cheon, sideways, big)
        // 아래 여백은 총 높이에 더하고 같은 값을 패딩으로도 쓴다. 그래야 글자판(weight 1)이 줄지 않아
        // 키판 4줄(width×0.714)과 도구 줄 52dp가 그대로 남는다.
        val pad = if (cheon && !sideways) cheonBottomPadding(widthPx, bottomInset, px(LETTERS_BOTTOM_DP)) else bottomInset
        bottomSpace = pad
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(dp(h).toInt() + headroom + pad, MeasureSpec.EXACTLY))
    }

    /** The field changed: its keys start on this page. */
    fun open(page: KeyLayout.Page) {
        // 천지인(키판 높이 = 너비×0.714)과 숫자·기호 쪽(고정 높이)은 높이가 달라, 쪽이 바뀌면 반드시 다시 잰다.
        if (this.page != page) { this.page = page; refreshBoard(); syncBottom(); requestLayout() } else refreshBoard()
    }

    fun show(new: Look) {
        val old = look
        if (new == old) return
        look = new
        bigButton.state = new.talk
        slimButton.state = new.talk
        language.title = new.lang.short
        language.contentDescription = "언어: ${new.lang.label}"
        hint.text = hint(new.talk)
        enter.title = new.returnLabel
        enter.accent = new.returnLabel != null
        enter.contentDescription = new.returnLabel ?: "줄바꿈"
        for (key in listOf(bigPaste, slimPaste)) key.visibility = if (new.paste) VISIBLE else GONE
        if (old == null || old.letters != new.letters || old.hangul != new.hangul || old.cheonjiin != new.cheonjiin || (old.copies == null) != (new.copies == null)) {
            talkFace.visibility = if (new.copies == null && !new.letters) VISIBLE else INVISIBLE
            lettersFace.visibility = if (new.copies == null && new.letters) VISIBLE else INVISIBLE
            copiesFace.visibility = if (new.copies != null) VISIBLE else INVISIBLE
            cardGrid.setSelection(0)
            syncBottom()
            requestLayout()
        }
        if (new.copies != null && new.copies != old?.copies) fillCopies(new.copies)
        refreshBoard()
        val tip = new.bubble
        if (tip == null) bubble.visibility = GONE else if (tip != old?.bubble) {
            bubble.overKeys = tip == Tip.KEYBOARDS
            bubble.words = tip.words
            bubble.contentDescription = tip.spoken
            bubble.appear()
        }
    }

    /** Above the key it is about. */
    private fun placeBubble() {
        if (bubble.visibility != VISIBLE) return
        val key = Rect()
        val about = when (look?.bubble) {
            Tip.KEYBOARDS -> board
            Tip.COPIES -> if (look?.letters == true) slimPaste else bigPaste
            else -> toLetters
        }
        if (about === board) board.place(Key.Hangul, key) else about.getDrawingRect(key)
        offsetDescendantRectToMyCoords(about, key)
        val edge = dp(6).toInt()
        val x = (key.centerX() - bubble.measuredWidth / 2).coerceIn(edge, maxOf(edge, width - bubble.measuredWidth - edge))
        val y = maxOf(0, key.top - bubble.measuredHeight)
        bubble.tail = (key.centerX() - x).toFloat()
        bubble.layout(x, y, x + bubble.measuredWidth, y + bubble.measuredHeight)
    }

    /** Where in the window the bubble can be tapped, if it is there. */
    fun bubbleInWindow(): Rect? {
        if (bubble.visibility != VISIBLE) return null
        val at = IntArray(2)
        getLocationInWindow(at)                  // not the bubble's own: that one is still growing
        return Rect(bubble.left, bubble.top, bubble.right, bubble.bottom).apply { offset(at[0], at[1]) }
    }

    private fun refreshBoard() {
        val l = look ?: return
        board.look = LetterBoard.Look(page, l.hangul, l.shift, l.returnLabel, palette.dark, l.secret, cheonjiin = l.cheonjiin)
        board.fit(l.offsets)
        tintBoard(l)
    }

    /** 삼성 천지인 자판일 때는 바탕을 검정으로 (스크린샷과 같은 어두운 화면). */
    private fun tintBoard(l: Look) {
        val c = if (palette.dark && l.cheonjiin && l.hangul && l.letters && page == KeyLayout.Page.LETTERS) CJ_BOARD else palette.board
        if (c != tint) { tint = c; background = InsetDrawable(ColorDrawable(c), 0, headroom, 0, 0) }
    }

    private fun hint(t: Talk.State) = t.message.ifEmpty {
        when (t.phase) {
            Talk.Phase.LISTENING -> if (t.cancelArmed) "손을 떼면 취소돼요" else "위로 밀면 취소"
            Talk.Phase.PROCESSING -> "기기 안에서 받아쓰는 중"
            Talk.Phase.DONE -> "입력했어요"
            else -> "누른 채로 말하고, 떼면 입력"
        }
    }

    // building blocks

    private fun TalkButton.wired() = apply {
        onPress = { actions.press() }
        onArm = { actions.arm(it) }
        onRelease = { actions.release(it) }
    }

    private fun px(v: Int) = dp(v).toInt()

    private fun chip(tap: () -> Unit) = KeyButton(context, palette, tap).apply { radiusDp = 14f; raised = false; textDp = 13f; strong = true; insetDp = 8f }

    private fun KeyButton.pasting() = apply { icon = R.drawable.ic_paste; contentDescription = "붙여넣기"; onHold = { actions.showCopies(true) }; heldSpoken = "복사 기록" }

    private fun key(icon: Int, spoken: String, letter: Boolean = false, tap: () -> Unit) = KeyButton(context, palette, tap).apply {
        this.icon = icon
        this.letter = letter
        contentDescription = spoken
    }

    private class Box(context: Context, gap: Int) : LinearLayout(context) {
        init {                                     // unlike a margin, a divider goes away with its key
            showDividers = SHOW_DIVIDER_MIDDLE
            dividerDrawable = GradientDrawable().apply { setSize(dp(gap).toInt(), dp(gap).toInt()) }
        }

        fun add(v: View, width: Int, height: Int = MATCH, weight: Float = 0f) {
            fun px(n: Int) = if (n < 0) n else dp(n).toInt()
            addView(v, LayoutParams(px(width), px(height), weight))
        }
    }

    private fun column(gap: Int, fill: Box.() -> Unit) = Box(context, gap).apply { orientation = LinearLayout.VERTICAL; open(); fill() }
    private fun row(gap: Int, fill: Box.() -> Unit) = Box(context, gap).apply { gravity = Gravity.CENTER_VERTICAL; open(); fill() }

    /** Glows and the enlarged letter reach over the edges. */
    private fun Box.open() { clipChildren = false; clipToPadding = false }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val LETTERS_BOTTOM_DP = 2          // lettersFace가 이미 비우는 아래 여백
        val Configuration.isNight get() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }
}

/** One key with a title or an icon. Acts when the finger lifts; a repeating one at once, and again while held. */
@SuppressLint("ViewConstructor")
class KeyButton(context: Context, private val palette: Palette, private val tap: () -> Unit) : View(context) {
    var title: String? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    var icon = 0
    var iconDp = 22f
    var letter = false                 // the lighter color of keys that type something
    var accent = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var raised = true
    var strong = false
    var repeats = false
    var radiusDp = 8f
    var textDp = 15f
    var insetDp = 0f                   // narrower than the area that can be touched
    var onHold: (() -> Unit)? = null
        set(v) { field = v; isLongClickable = v != null }
    var heldSpoken: String? = null     // what holding it does, for TalkBack

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    init { isClickable = true }

    private val again = object : Runnable {
        override fun run() { if (isPressed) { tap(); postDelayed(this, 60) } }
    }
    private val held = Runnable { if (isPressed) { isPressed = false; onHold?.invoke() } }

    @SuppressLint("ClickableViewAccessibility")          // performClick below
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                if (repeats) { tap(); postDelayed(again, 400) } else if (onHold != null) postDelayed(held, 500)
            }
            MotionEvent.ACTION_UP -> {
                if (isPressed && !repeats && e.x in -dp(8)..width + dp(8) && e.y in -dp(8)..height + dp(8)) tap()
                isPressed = false
            }
            MotionEvent.ACTION_CANCEL -> isPressed = false
        }
        if (!isPressed) { removeCallbacks(again); removeCallbacks(held) }
        invalidate()
        return true
    }

    override fun performClick(): Boolean { super.performClick(); tap(); return true }

    override fun performLongClick() = onHold?.let { it(); true } ?: super.performLongClick()       // TalkBack

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Button::class.java.name
        if (heldSpoken != null) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, heldSpoken))
    }

    override fun onDraw(c: Canvas) {
        val down = isPressed
        val fill = if (accent) (if (down) Theme.BLUE.alpha(0.7) else Theme.BLUE) else if (letter != down) palette.key else palette.special
        val ink = if (accent) android.graphics.Color.WHITE else palette.label
        val r = dp(radiusDp)
        val i = dp(insetDp)
        if (raised) {
            paint.color = palette.shadow
            c.drawRoundRect(i, dp(1), width - i, height + dp(1), r, r, paint)
        }
        paint.color = fill
        c.drawRoundRect(i, 0f, width - i, height.toFloat(), r, r, paint)
        val s = title
        if (s != null) {
            text.textSize = dp(textDp)
            text.color = ink
            text.typeface = if (strong || accent) SEMIBOLD else Typeface.DEFAULT
            c.drawText(s, width / 2f, height / 2f - (text.ascent() + text.descent()) / 2, text)
        } else if (icon != 0) {
            val half = dp(iconDp / 2).toInt()
            context.getDrawable(icon)?.mutate()?.apply {
                setTint(ink)
                setBounds(width / 2 - half, height / 2 - half, width / 2 + half, height / 2 + half)
                draw(c)
            }
        }
    }

    private companion object { val SEMIBOLD: Typeface = Typeface.create(Typeface.DEFAULT, 600, false) }
}
