package com.saturnstudio.tinykey

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

private enum class Page { HOME, SETTINGS, PRACTICE }

@Composable
fun Home(app: AppState) {
    var page by remember { mutableStateOf(Page.HOME) }
    var toast by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(toast) { if (toast != null) { delay(1400); toast = null } }

    fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("tinykey", text))
        if (Build.VERSION.SDK_INT < 33) toast = "복사했어요"          // later versions say so themselves
    }

    when (page) {
        Page.SETTINGS -> Settings(app, practice = { page = Page.PRACTICE }) { page = Page.HOME }
        Page.PRACTICE -> FitPractice { page = Page.HOME }
        Page.HOME -> Box(Modifier.fillMaxSize()) {
            Box(Modifier.alpha(.8f)) { GlowBackground(6) }
            val bars = WindowInsets.systemBars.asPaddingValues()
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(20.dp, bars.calculateTopPadding() + 8.dp, 20.dp, bars.calculateBottomPadding() + 40.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item("header") { Header { page = Page.SETTINGS } }
                item("setup") { SetupCard(app) }
                item("try") { TryCard(app) }
                if (!Store.fitOffered) item("fit") { FitCard({ Store.fitOffered = true; page = Page.PRACTICE }) { Store.fitOffered = true } }
                item("title") {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        T("최근 받아쓰기", 20, weight = FontWeight.Bold)
                        if (Store.history.isNotEmpty()) T("${Store.history.size}개", 13, weight = FontWeight.Medium, color = Dim)
                    }
                }
                if (Store.history.isEmpty()) item("empty") { EmptyHistory() }
                items(Store.history, key = { it.id }) { HistoryRow(it, Modifier.animateItem(), ::copy) }
                item("footer") {
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                        Glyph(R.drawable.ic_lock, 13, tint = Color.White.copy(alpha = .4f))
                        T("모든 처리는 이 휴대폰 안에서 이뤄져요", 12, weight = FontWeight.Medium, color = Color.White.copy(alpha = .4f))
                    }
                }
            }
            AnimatedVisibility(toast != null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 18.dp),
                               enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
                T(toast ?: "복사했어요", 15, Modifier.clip(CircleShape).background(Signal).padding(18.dp, 12.dp), FontWeight.SemiBold, Ink)
            }
        }
    }
}

@Composable
private fun Header(settings: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        LogoMark(32.dp)
        T("tinykey 천지인", 26, Modifier.weight(1f), FontWeight.Bold)
        Box(Modifier.size(44.dp).clip(CircleShape).background(Ink2).border(1.dp, Line, CircleShape).clickable(role = Role.Button, onClick = settings), Alignment.Center) {
            Glyph(R.drawable.ic_settings, 21, tint = Color.White.copy(alpha = .85f), spoken = "설정")
        }
    }

/** One card at a time: what is missing, or, when all is set, where to use it first. */
@Composable
private fun SetupCard(app: AppState) {
    when (app.setup) {
        AppState.Setup.MICROPHONE -> Callout(R.drawable.ic_mic_off, "마이크 권한이 꺼져 있어요", "받아쓰려면 마이크가 필요해요. 소리는 이 휴대폰 밖으로 나가지 않아요.", "허용", app::requestMic)
        AppState.Setup.ENABLE -> Callout(R.drawable.ic_keyboard, "키보드를 켜 주세요", "키보드 목록에서 ‘tinykey’를 켜면 어떤 앱에서든 말로 쓸 수 있어요.", "키보드 목록 열기", app::openKeyboardSettings)
        AppState.Setup.CHOOSE -> Callout(R.drawable.ic_checklist, "거의 다 됐어요", "지금은 다른 키보드를 쓰고 있어요. ‘tinykey’로 바꿔 보세요.", "키보드 고르기", app::chooseKeyboard)
        AppState.Setup.DONE -> if (!Store.usedElsewhere) Card {
            Row {
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    T("이제 다른 앱에서 써 보세요", 16, weight = FontWeight.SemiBold)
                    T("어떤 앱이든 입력창을 누르면 tinykey가 나와요.", 13, color = Dim)
                }
                CloseButton { Store.usedElsewhere = true }
            }
            TryElsewhere()
        }
    }
}

@Composable
private fun Callout(@DrawableRes icon: Int, title: String, detail: String, button: String, action: () -> Unit) =
    Row(Modifier.fillMaxWidth().panel(20, Warn.copy(alpha = .06f), Warn.copy(alpha = .2f)).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Warn.copy(alpha = .14f)), Alignment.Center) { Glyph(icon, 19, tint = Warn) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            T(title, 15, weight = FontWeight.SemiBold)
            T(detail, 13, color = Dim)
            PillButton(button, Modifier.padding(top = 6.dp), action)
        }
    }

@Composable
private fun TryCard(app: AppState) = Card {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T("여기서 바로 말해 보기", 16, weight = FontWeight.SemiBold)
        Box {
            Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .08f)).clickable(role = Role.DropdownList) { menu = true }.padding(12.dp, 7.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                T(Store.lang.label, 13, weight = FontWeight.SemiBold, color = Color.White.copy(alpha = .85f))
                Glyph(R.drawable.ic_unfold, 14, tint = Color.White.copy(alpha = .85f))
            }
            LanguageMenu(menu) { menu = false }
        }
    }
    AndroidView(factory = { TalkButton(it, radius = 22f).apply { idleTitle = "길게 눌러 말하기" } }, modifier = Modifier.fillMaxWidth().height(84.dp)) { b ->
        b.state = app.talking
        b.onPress = app.talk::press
        b.onArm = app.talk::arm
        b.onRelease = app.talk::release
    }
    val last = Store.lastResult
    if (last != null && app.talking.phase !in listOf(Talk.Phase.STARTING, Talk.Phase.LISTENING) && app.talking.message.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectionContainer { T(last.text, 16) }
            T("%.1f초 음성 → %d ms · 이 휴대폰에서 처리".format(last.seconds, last.ms), 12, color = Mint.copy(alpha = .9f))
        }
    } else {
        T(app.talking.message.ifEmpty { "누른 채로 말하고, 위로 밀면 취소돼요" }, 13, color = Dim)
    }
}

@Composable
private fun LanguageMenu(open: Boolean, close: () -> Unit) = DropdownMenu(open, close) {
    Lang.entries.forEach { lang ->
        DropdownMenuItem({ T(lang.menu, 15) }, onClick = { Store.lang = lang; close() },
                         trailingIcon = { if (lang == Store.lang) Glyph(R.drawable.ic_check, 18, tint = Mint) })
    }
}

@Composable
private fun FitCard(start: () -> Unit, close: () -> Unit) = Card {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Mint.copy(alpha = .14f)), Alignment.Center) { Glyph(R.drawable.ic_touch, 19, tint = Mint) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            T("글자 키를 내 손에 맞추기", 16, weight = FontWeight.SemiBold)
            T("세 줄만 쳐 보세요. 엄지가 실제로 닿는 자리에 맞춰 키 모양이 바뀌어요.", 13, color = Dim)
            PillButton("맞춰 보기", Modifier.padding(top = 6.dp), start)
        }
        CloseButton(close)
    }
}

@Composable
private fun EmptyHistory() =
    Column(Modifier.fillMaxWidth().panel(20, Color.Transparent).padding(vertical = 28.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Glyph(if (Store.saveHistory) R.drawable.ic_chat else R.drawable.ic_history_off, 30, tint = Mint.copy(alpha = .8f))
        T(if (Store.saveHistory) "아직 받아쓴 글이 없어요" else "기록 저장이 꺼져 있어요", 15, weight = FontWeight.SemiBold)
        T(if (Store.saveHistory) "키보드나 위의 버튼으로 말해 보세요.\n기록은 이 휴대폰에만 남아요." else "설정에서 다시 켤 수 있어요.", 13, color = Dim, align = TextAlign.Center)
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(item: Dictation, modifier: Modifier, copy: (String) -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(Modifier.fillMaxWidth().panel(18, Ink2.copy(alpha = .9f))
                   .combinedClickable(onClickLabel = "복사", onLongClickLabel = "메뉴", onLongClick = { menu = true }) { copy(item.text) }.padding(16.dp),
               Arrangement.spacedBy(8.dp)) {
            T(item.text, 16, lines = 5)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                T("${ago(item.date)} · %.1f초".format(item.seconds), 12, color = Dim)
                Glyph(R.drawable.ic_copy, 15, tint = Dim)
            }
        }
        DropdownMenu(menu, { menu = false }) {
            fun act(work: () -> Unit) = { menu = false; work() }
            DropdownMenuItem({ T("복사", 15) }, act { copy(item.text) }, leadingIcon = { Glyph(R.drawable.ic_copy, 20) })
            DropdownMenuItem({ T("공유", 15) }, act {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.text), null))
            }, leadingIcon = { Glyph(R.drawable.ic_share, 20) })
            DropdownMenuItem({ T("삭제", 15, color = Danger) }, act { Store.delete(item) }, leadingIcon = { Glyph(R.drawable.ic_delete, 20, tint = Danger) })
        }
    }
}

private val Danger = Color(0xFFFF6B70)

private const val CHEONJIIN_HELP = """
자음 키 — 짧은 사이에 이어 누르면 바뀜
ㄱㅋ: ㄱ → ㅋ → ㄲ
ㄴㄹ: ㄴ → ㄹ
ㄷㅌ: ㄷ → ㅌ → ㄸ
ㅂㅍ: ㅂ → ㅍ → ㅃ
ㅅㅎ: ㅅ → ㅎ → ㅆ
ㅈㅊ: ㅈ → ㅊ → ㅉ
ㅇㅁ: ㅇ → ㅁ

모음 — ㅣ ㆍ ㅡ 순서
ㅏ ㅣㆍ   ㅑ ㅣㆍㆍ   ㅓ ㆍㅣ   ㅕ ㆍㆍㅣ
ㅗ ㆍㅡ   ㅛ ㆍㆍㅡ   ㅜ ㅡㆍ   ㅠ ㅡㆍㆍ
ㅡ ㅡ   ㅣ ㅣ
ㅐ ㅣㆍㅣ   ㅒ ㅣㆍㆍㅣ   ㅔ ㆍㅣㅣ   ㅖ ㆍㆍㅣㅣ
ㅚ ㆍㅡㅣ   ㅘ ㆍㅡㅣㆍ   ㅙ ㆍㅡㅣㆍㅣ
ㅟ ㅡㆍㅣ   ㅝ ㅡㆍㆍㅣ   ㅞ ㅡㆍㆍㅣㅣ
ㅢ ㅡㅣ

받침 — 모음 다음에 자음 키. 겹받침은 이어서
값: ㄱ → ㅣㆍ → ㅂ → ㅅ
닭: ㄷ → ㅣㆍ → ㄴ → ㄴ → ㄱ

지우기(⌫) — 누른 키를 하나씩 되감기
가기 → 각 → 가 → 기 → ㄱ
""".trimIndent()

private fun ago(date: Long): String =
    if (System.currentTimeMillis() - date < 60_000) "방금" else DateUtils.getRelativeTimeSpanString(date).toString()

/** Two places everyone has, one tap away. */
@Composable
fun TryElsewhere() {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Triple("메시지에서 써 보기", R.drawable.ic_sms, "smsto:"), Triple("메일에서 써 보기", R.drawable.ic_mail, "mailto:")).forEach { (title, icon, uri) ->
            Column(Modifier.weight(1f).panel(18, Color(0xFF1A1E26)).clickable(role = Role.Button) { context.open(Intent(Intent.ACTION_SENDTO, Uri.parse(uri))) }.padding(15.dp),
                   Arrangement.spacedBy(10.dp)) {
                Glyph(icon, 21, tint = Mint)
                T(title, 14, weight = FontWeight.SemiBold)
            }
        }
    }
}

private fun Context.open(intent: Intent) {
    try { startActivity(intent) } catch (_: ActivityNotFoundException) { Store.log("nothing opens ${intent.data?.scheme}") }
}

// settings

private const val SOURCE = "https://github.com/shaircast/tinykey"

@Composable
private fun Settings(app: AppState, practice: () -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    var license by remember { mutableStateOf<Pair<String, String>?>(null) }      // title, file
    var confirm by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    license?.let { (title, file) ->
        Titled(title, { license = null }) {
            val text = remember(file) { context.assets.open(file).bufferedReader().readText() }
            SelectionContainer { Text(text, color = Color.White.copy(alpha = .75f), fontSize = 11.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace) }
        }
        return
    }
    Titled("설정", back) {
        Section("받아쓰기", "키보드가 열려 있는 동안 마이크를 켜 둬서, 누르자마자 받아써요. 버튼을 누르지 않을 때 들어온 소리는 바로 버려요. 그동안 휴대폰의 마이크 표시가 계속 켜져 있어요.") {
            Box {
                Item("언어", value = Store.lang.menu) { menu = true }
                Box(Modifier.align(Alignment.BottomEnd)) { LanguageMenu(menu) { menu = false } }
            }
            Toggle("마이크 켜 두기", Store.keepMic) { Store.keepMic = it }
        }
        Section("기록", "기록은 이 휴대폰의 tinykey 앱 안에만 저장돼요. 클라우드 백업에도 넣지 않고, 녹음은 저장하지 않아요. 복사한 글의 기록은 키보드의 붙여넣기 버튼을 꾹 누르면 보고 지울 수 있어요.") {
            Toggle("받아쓰기 기록 저장", Store.saveHistory) { Store.saveHistory = it }
            Item("기록 모두 지우기", color = Danger, enabled = Store.history.isNotEmpty()) { confirm = true }
        }
        Section("한글 자판", "천지인은 ㅣ·ㆍ·ㅡ 세 획과 일곱 자음 키로 치는 10키 자판이에요. 끄면 두벌식 쿼티로 돌아가요. 영문과 숫자·기호는 어느 쪽이든 그대로예요.") {
            Toggle("천지인 자판 (10키)", Store.cheonjiin) { Store.cheonjiin = it }
            Item("천지인 입력표 보기", color = Mint) { help = true }
        }
        Section("글자 자판", "다시 맞출 때마다 다른 문장이 나와요. 평소에 칠 때도 조금씩 배워요. 키마다 누른 자리의 평균만 이 휴대폰에 저장하고, 무엇을 썼는지는 저장하지 않아요. 두벌식·영문 쿼티에서 쓰여요.") {
            Toggle("키를 내 손에 맞추기", Store.fitKeys) { Store.fitKeys = it }
            Item("손에 다시 맞추기", color = Mint, onClick = practice)
            Item("원래 모양으로 되돌리기", color = Danger, enabled = listOf(false, true).any { Store.touchFit(it).taps > 0 }) {
                listOf(false, true).forEach { Store.setTouchFit(it, TouchFit()) }
            }
        }
        Section("키보드") {
            Item("키보드 목록 열기", color = Mint, onClick = app::openKeyboardSettings)
            Item("키보드 바꾸기", color = Mint, onClick = app::chooseKeyboard)
            Item("처음 안내 다시 보기", color = Mint) { Store.onboardingStep = 0; Store.onboarded = false }
        }
        val mic = if (Store.keepMic) "버튼을 누르는 동안의 소리만 받아쓰고" else "마이크는 버튼을 누르는 동안에만 켜지고"
        Section("개인정보", "tinykey에는 서버도, 계정도, 분석 도구도 없고, 인터넷 권한 자체가 없어요. $mic, 소리는 받아쓴 직후 메모리에서 지워져요.") {
            Item("음성 인식", value = "tinyasr · 기기 안에서")
            Item("인터넷 권한", value = "없음")
            Item("수집하는 정보", value = "없음")
            Item("개인정보 처리방침", color = Mint) { context.open(Intent(Intent.ACTION_VIEW, Uri.parse("$SOURCE/blob/main/PRIVACY.md"))) }
        }
        Section("정보", "tinykey ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") {
            Item("소스 코드", color = Mint) { context.open(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE))) }
            Item("tinykey · tinyasr", value = "GNU GPL v3.0 이상") { license = "GNU GPL v3.0" to "LICENSE" }
            Item("함께 쓴 오픈소스", value = "MIT, CC BY, Apache 2.0") { license = "함께 쓴 오픈소스" to "NOTICES.txt" }
        }
    }
    if (confirm) AlertDialog(
        { confirm = false },
        confirmButton = { TextButton({ Store.clearHistory(); confirm = false }) { T("모두 지우기", 15, weight = FontWeight.SemiBold, color = Danger) } },
        dismissButton = { TextButton({ confirm = false }) { T("취소", 15) } },
        title = { T("기록을 모두 지울까요?", 18, weight = FontWeight.SemiBold) },
    )
    if (help) AlertDialog(
        { help = false },
        confirmButton = { TextButton({ help = false }) { T("닫기", 15, weight = FontWeight.SemiBold, color = Mint) } },
        title = { T("천지인 입력표", 18, weight = FontWeight.SemiBold) },
        text = { SelectionContainer { Text(CHEONJIIN_HELP, color = Color.White.copy(alpha = .82f), fontSize = 13.sp, lineHeight = 19.sp) } },
    )
}

@Composable
private fun Titled(title: String, back: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = back), Alignment.Center) { Glyph(R.drawable.ic_back, 24, spoken = "뒤로") }
            T(title, 20, weight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 32.dp), content = content)
    }
}

@Composable
private fun Section(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    T(title, 13, Modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp), FontWeight.SemiBold, Dim)
    Column(Modifier.fillMaxWidth().panel(18), content = content)
    if (note != null) T(note, 12, Modifier.padding(6.dp, 8.dp, 6.dp, 0.dp), color = Dim)
}

@Composable
private fun Item(title: String, value: String? = null, color: Color = Color.White, enabled: Boolean = true, onClick: (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(enabled, role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 52.dp).padding(16.dp, 8.dp).alpha(if (enabled) 1f else .35f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        T(title, 16, color = color)
        Spacer(Modifier.weight(1f))
        if (value != null) T(value, 14, color = Dim)
    }

@Composable
private fun Toggle(title: String, on: Boolean, set: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { set(!on) }.heightIn(min = 52.dp).padding(16.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, 16, Modifier.weight(1f))
        Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Mint, checkedThumbColor = Ink))
    }
