package com.saturnstudio.tinykey

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private const val LAST = 6

/**
 * Welcome → microphone → privacy (right before the system warns about keyboards) → switch the keyboard on and choose it →
 * answer by voice → fit the letter keys to the hand → use it anywhere. The step is remembered.
 */
@Composable
fun Onboarding(app: AppState) {
    val step = Store.onboardingStep
    fun go(to: Int) { Store.onboardingStep = to.coerceIn(0, LAST) }
    fun finish() { Store.onboarded = true; Store.onboardingStep = 0 }
    BackHandler(step > 0) { go(step - 1) }
    Box(Modifier.fillMaxSize()) {
        GlowBackground(step)
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (step > 0) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = .07f)).clickable { go(step - 1) }, Alignment.Center) {
                        Glyph(R.drawable.ic_back, 20, spoken = "이전")
                    }
                    Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        for (i in 1..LAST) Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).then(if (i <= step) Modifier.background(Signal) else Modifier.background(Color.White.copy(alpha = .12f))))
                    }
                    Spacer(Modifier.size(36.dp))
                }
            }
            AnimatedContent(step, Modifier.weight(1f), transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(350)) { way * it / 6 } + fadeIn(tween(350))) togetherWith (slideOutHorizontally(tween(250)) { -way * it / 6 } + fadeOut(tween(200)))
            }, label = "page") { s ->
                when (s) {
                    0 -> Welcome { go(1) }
                    1 -> MicPage(app) { go(2) }
                    2 -> PrivacyPage { go(3) }
                    3 -> KeyboardPage(app, { go(4) }, ::finish)
                    4 -> TryPage(app) { go(5) }
                    5 -> FitPractice(onboarding = true) { go(6) }
                    else -> EverywherePage(::finish)
                }
            }
        }
    }
}

/** Eyebrow, title, subtitle, a visual, and the buttons pinned to the bottom. */
@Composable
private fun Scaffold(eyebrow: String, title: String, subtitle: String? = null, followEnd: Any? = null, actions: @Composable ColumnScope.() -> Unit,
                     visual: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        val scroll = rememberScrollState()
        // Like a chat: stay at the bottom as it grows.
        if (followEnd != null) LaunchedEffect(followEnd, scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(24.dp, 12.dp, 24.dp, 24.dp), Arrangement.spacedBy(12.dp)) {
            T(eyebrow, 13, Modifier.staggerIn(0), FontWeight.Bold, Mint)
            T(title, 31, Modifier.staggerIn(1), FontWeight.Bold)
            if (subtitle != null) T(subtitle, 16, Modifier.staggerIn(2), color = Dim)
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).staggerIn(3), Arrangement.spacedBy(12.dp), content = visual)
        }
        Column(Modifier.padding(24.dp, 0.dp, 24.dp, 14.dp), Arrangement.spacedBy(4.dp), content = actions)
    }

// 0: the two things tinykey is

@Composable
private fun Welcome(next: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
    val small = maxHeight < 640.dp
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        DictationDemo(if (small) 72 else 100)
        Spacer(Modifier.weight(1f).height(14.dp))
        T("말로 쓰고,\n손에 맞춰 쳐요", if (small) 31 else 36, Modifier.staggerIn(0), FontWeight.Bold, align = TextAlign.Center)
        Column(Modifier.padding(top = if (small) 14.dp else 20.dp), Arrangement.spacedBy(10.dp)) {
            FeatureRow(R.drawable.ic_mic, "구독 없는 받아쓰기", "서버 없이 휴대폰 안에서만 받아써요.", Modifier.staggerIn(1))
            FeatureRow(R.drawable.ic_touch, "손에 맞춰지는 자판", "엄지가 닿는 자리를 배워 키 모양이 바뀌어요.", Modifier.staggerIn(2))
        }
        Spacer(Modifier.weight(1f).height(14.dp))
        SignalButton("시작하기", Modifier.padding(bottom = 14.dp).staggerIn(3), onClick = next)
    }
}

/** A voice waveform that "speaks" and then types the sentence, in a loop. */
@Composable
private fun DictationDemo(high: Int) {
    val lines = listOf("내일 오후 세 시에 회의 잡아 줘", "이 브랜치에 커밋하고 머지해 줘", "Let's grab lunch at noon", "장 볼 거: 우유, 계란, 사과")
    val began = remember { SystemClock.uptimeMillis() }
    frameTime()
    val t = (SystemClock.uptimeMillis() - began) / 1000.0
    val line = lines[(t / 5.2).toInt() % lines.size]
    val local = t % 5.2
    val listening = local < 1.7
    val typed = if (listening) 0 else minOf(line.length, ((local - 1.7) / .05).toInt() + 1)
    val level by androidx.compose.animation.core.animateFloatAsState(if (listening) .95f else .08f, tween(350), label = "level")
    Column(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(22.dp), Alignment.CenterHorizontally) {
        Box(Modifier.height((high + 30).dp).fillMaxWidth(), Alignment.Center) {
            Box(Modifier.size(240.dp).background(Brush.radialGradient(listOf(Mint.copy(alpha = .06f + .16f * level), Color.Transparent))))
            WaveformBars(level.toDouble(), 24, 5.dp, Modifier.width(240.dp).height(high.dp))
        }
        Row(Modifier.fillMaxWidth().height(62.dp).panel(20, Ink2.copy(alpha = .9f)).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            T(line.take(typed), 18, weight = FontWeight.Medium, lines = 1)
            Box(Modifier.padding(start = 1.dp).width(2.dp).height(22.dp).background(if (listening || (t * 2.4).toInt() % 2 == 0) Mint else Color.Transparent))
        }
    }
}

// 1: the microphone

@Composable
private fun MicPage(app: AppState, next: () -> Unit) {
    val before = remember { app.micGranted }
    LaunchedEffect(app.micGranted) { if (app.micGranted && !before) { delay(650); next() } }
    Scaffold("마이크", if (app.micGranted) "준비됐어요" else "마이크를\n허용해 주세요",
             "버튼을 누르고 있는 동안에만 마이크가 켜져요. 손을 떼면 바로 꺼지고, 녹음은 남지 않아요.",
             actions = { if (app.micGranted) SignalButton("다음", onClick = next) else SignalButton("마이크 허용", onClick = app::requestMic) }) {
        Box(Modifier.fillMaxWidth().height(290.dp), Alignment.Center) {
            val pulse = rememberInfiniteTransition(label = "orb")
            for (i in 0 until 3) {
                val s by pulse.animateFloat(.94f, 1.06f, infiniteRepeatable(tween(1800), RepeatMode.Reverse, StartOffset(i * 250)), label = "ring")
                Box(Modifier.size((132 + i * 58).dp).scale(s).border(1.2.dp, Mint.copy(alpha = .30f - i * .08f), CircleShape))
            }
            Box(Modifier.size(200.dp).background(Brush.radialGradient(listOf(Mint.copy(alpha = .4f), Color.Transparent))))
            Box(Modifier.size(112.dp).clip(CircleShape).background(Signal), Alignment.Center) {
                AnimatedContent(app.micGranted, label = "mic") { Glyph(if (it) R.drawable.ic_check else R.drawable.ic_mic, 50, tint = Ink) }
            }
        }
    }
}

// 2: privacy

@Composable
private fun PrivacyPage(next: () -> Unit) =
    Scaffold("개인정보", "키보드를 켜기 전에,\n약속할게요", actions = { SignalButton("좋아요", onClick = next) }) {
        FeatureRow(R.drawable.ic_memory, "목소리는 휴대폰을 떠나지 않아요", "녹음도 인식도 키보드 안에서 끝나요. 받아쓴 뒤에는 바로 지워요.")
        FeatureRow(R.drawable.ic_airplane, "인터넷 권한이 아예 없어요", "보내고 싶어도 보낼 수 없어요. 구독도 계정도 없고, 비행기 모드에서도 똑같이 받아써요.")
        FeatureRow(R.drawable.ic_keyboard, "무엇을 쳤는지 저장하지 않아요", "키를 맞추려고 누른 자리의 평균만 남겨요. 비밀번호 칸에서는 그것도 하지 않아요.")
        FeatureRow(R.drawable.ic_hand, "켤 때 경고가 나와요", "‘입력한 내용을 수집할 수 있다’는 안내는 기본 키보드가 아닌 모든 키보드에 똑같이 나와요.")
    }

// 3: switch the keyboard on, and choose it

@Composable
private fun KeyboardPage(app: AppState, next: () -> Unit, later: () -> Unit) {
    val before = remember { app.chosen }
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (!app.chosen) { delay(500); app.refresh() } }
    LaunchedEffect(app.chosen) { if (app.chosen && !before) { delay(1100); next() } }
    Scaffold("키보드", when { app.chosen -> "tinykey를\n쓸 준비가 됐어요"; app.enabled -> "이제 tinykey를\n골라 주세요"; else -> "tinykey 키보드를\n켜 주세요" }, actions = {
        when {
            app.chosen -> SignalButton("다음", onClick = next)
            app.enabled -> SignalButton("키보드 고르기", onClick = app::chooseKeyboard)
            else -> SignalButton("키보드 목록 열기") { opened = true; app.openKeyboardSettings() }
        }
        if (!app.chosen) TextLink("나중에 할게요", later)
    }) {
        SetupDemo(choosing = app.enabled)
        if (app.chosen) {
            StatusChip(R.drawable.ic_check_circle, "tinykey를 쓰고 있어요", Mint)
        } else Column(Modifier.padding(top = 10.dp).animateContentSize(), Arrangement.spacedBy(13.dp)) {
            Numbered(1, "키보드 목록에서 ‘tinykey’ 켜기", app.enabled)
            Numbered(2, "뒤로 가기로 여기로 돌아오기", app.enabled)
            Numbered(3, "‘tinykey’ 고르기", app.chosen)
            if (opened && !app.enabled) T("아직 꺼져 있어요. 목록에서 tinykey 옆의 스위치를 켜 주세요.", 14, color = Warn)
        }
    }
}

@Composable
private fun Numbered(n: Int, text: String, done: Boolean) =
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(Signal), Alignment.Center) {
            if (done) Glyph(R.drawable.ic_check, 16, tint = Ink) else T("$n", 13, weight = FontWeight.Bold, color = Ink)
        }
        T(text, 16, weight = FontWeight.Medium, color = if (done) Dim else Color.White)
    }

/** The phases 0 ..< waits.size, over and over. */
@Composable
private fun loop(vararg waits: Long): Int {
    var phase by remember { mutableIntStateOf(0) }
    LaunchedEffect(waits.size) { while (true) for (i in waits.indices) { phase = i; delay(waits[i]) } }
    return phase.coerceAtMost(waits.size - 1)
}

/** A miniature of the system's screens: switching tinykey on in the list, or choosing it. */
@Composable
private fun SetupDemo(choosing: Boolean) {
    val phase = loop(1300, 700, 2000)
    Column(Modifier.fillMaxWidth().panel(24, Color.Black).padding(16.dp).clearAndSetSemantics {}, Arrangement.spacedBy(12.dp)) {
        T(if (choosing) "입력 방법 선택" else "키보드 목록", 15, weight = FontWeight.SemiBold)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1C1C1E))) {
            listOf("삼성 키보드", "tinykey").forEach { name ->
                val ours = name == "tinykey"
                Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = if (ours && phase == 1) .10f else 0f)).height(50.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    T(name, 16, Modifier.weight(1f))
                    if (choosing) Radio(if (ours) phase == 2 else phase < 2) else FakeSwitch(!ours || phase == 2)
                }
            }
        }
    }
}

@Composable
private fun FakeSwitch(on: Boolean) {
    val x by animateDpAsState(if (on) 20.dp else 0.dp, label = "switch")
    Box(Modifier.width(46.dp).height(26.dp).clip(CircleShape).background(if (on) Mint else Color(0xFF4D4D4D)).padding(3.dp)) {
        Box(Modifier.offset(x = x).size(20.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun Radio(on: Boolean) =
    Box(Modifier.size(22.dp).border(2.dp, if (on) Mint else Color(0xFF8A8A8E), CircleShape), Alignment.Center) {
        if (on) Box(Modifier.size(12.dp).clip(CircleShape).background(Mint))
    }

// 4: answer a message by voice, with the real keyboard

private class Bubble(val text: String, val mine: Boolean)

@Composable
private fun TryPage(app: AppState, next: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val bubbles = remember { mutableStateListOf(Bubble("내일 몇 시에 만날까?", false)) }
    val success = bubbles.any { it.mine }
    val focus = remember { FocusRequester() }
    val before = remember { Store.keyboardDictations }
    LaunchedEffect(Unit) { delay(600); runCatching { focus.requestFocus() } }       // after the page's transition
    // The keyboard just typed: let the text be seen in the field, then send it off like a message.
    LaunchedEffect(Store.keyboardDictations) {
        if (Store.keyboardDictations == before) return@LaunchedEffect
        delay(800)
        val said = text.trim()
        if (said.isEmpty()) return@LaunchedEffect
        val first = bubbles.none { it.mine }
        text = ""
        bubbles += Bubble(said, true)
        if (first) { delay(1000); bubbles += Bubble("좋아, 그때 봐!", false) }
    }
    Scaffold(if (success) "성공" else "연습", if (success) "이게 전부예요!" else "말로 답장해 보세요", followEnd = bubbles.size,
             actions = { if (success) SignalButton("다음", onClick = next) else TextLink("건너뛰기", next) }) {
        bubbles.takeLast(4).forEach { b ->
            Box(Modifier.fillMaxWidth(), if (b.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                T(b.text, 17, Modifier.clip(RoundedCornerShape(20.dp)).then(if (b.mine) Modifier.background(Signal) else Modifier.background(Color(0xFF2B2B2B))).padding(15.dp, 10.dp),
                  color = if (b.mine) Ink else Color.White)
            }
        }
        BasicTextField(text, { text = it }, Modifier.fillMaxWidth().padding(top = 4.dp).focusRequester(focus), maxLines = 3,
                       textStyle = TextStyle(color = Color.White, fontSize = 17.sp), cursorBrush = SolidColor(Mint)) { field ->
            Box(Modifier.fillMaxWidth().panel(24, Ink2, Mint.copy(alpha = .45f)).padding(17.dp, 13.dp)) {
                if (text.isEmpty()) T("“세 시에 만나자”", 17, color = Color.White.copy(alpha = .3f))
                field()
            }
        }
        val last = Store.lastResult
        when {
            success -> if (last != null) StatusChip(R.drawable.ic_bolt, "%.1f초 말하고, %.2f초 만에 글이 됐어요".format(last.seconds, last.ms / 1000.0), Mint)
            !app.enabled -> Problem("tinykey 키보드가 아직 꺼져 있어요", "목록 열기", app::openKeyboardSettings)
            !app.chosen -> Problem("지금은 다른 키보드예요", "tinykey 고르기", app::chooseKeyboard)
            else -> T("아래 버튼을 누른 채로 말하고, 다 말하면 떼세요.", 14, color = Dim)
        }
    }
}

@Composable
private fun Problem(text: String, button: String, fix: () -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        T(text, 14, Modifier.weight(1f), FontWeight.SemiBold, Warn)
        PillButton(button, onClick = fix)
    }

// 6: anywhere

@Composable
private fun EverywherePage(finish: () -> Unit) =
    Scaffold("준비 끝", "어떤 앱에서든\n똑같이 써요", "입력창을 누르면 tinykey가 나와요. 다른 키보드로 바꾸고 싶을 때는 화면 맨 아래의 키보드 아이콘을 누르세요.",
             actions = { SignalButton("시작하기", onClick = finish) }) {
        SwitchDemo()
        TryElsewhere()
    }

/** Pressing the keyboard icon below and choosing tinykey, in a loop. */
@Composable
private fun SwitchDemo() {
    val phase = loop(900, 600, 1100, 1900)               // idle, icon pressed, menu, tinykey chosen
    Box(Modifier.fillMaxWidth().height(196.dp).panel(24, Color.Black).padding(14.dp).clearAndSetSemantics {}) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            AnimatedContent(phase == 3, label = "board") { ours ->
                Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(14.dp)).then(if (ours) Modifier.background(Signal) else Modifier.background(Color(0xFF333333))), Alignment.Center) {
                    if (ours) Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(R.drawable.ic_mic, 20, tint = Ink)
                        T("누르고 말하기", 15, weight = FontWeight.SemiBold, color = Ink)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.End) {
                val held = phase == 1 || phase == 2
                Box(Modifier.size(44.dp, 34.dp).clip(RoundedCornerShape(10.dp)).then(if (held) Modifier.background(Signal) else Modifier), Alignment.Center) {
                    Glyph(R.drawable.ic_keyboard, 20, tint = if (held) Ink else Color.White.copy(alpha = .8f))
                }
            }
        }
        AnimatedVisibility(phase == 2, Modifier.align(Alignment.TopEnd), enter = fadeIn() + slideInVertically { it / 4 }, exit = fadeOut() + slideOutVertically { it / 4 }) {
            Column(Modifier.width(180.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF2C2C2E))) {
                listOf("삼성 키보드", "tinykey").forEach {
                    Row(Modifier.fillMaxWidth().then(if (it == "tinykey") Modifier.background(Color.White.copy(alpha = .12f)) else Modifier).height(42.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(it, 15, weight = if (it == "tinykey") FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}
