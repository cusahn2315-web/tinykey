package com.saturnstudio.tinykey

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

val Mint = Color(Theme.MINT)
val Cyan = Color(Theme.CYAN)
val Ink = Color(Theme.INK)
val Ink2 = Color(Theme.INK2)
val Line = Color.White.copy(alpha = 0.08f)
val Dim = Color.White.copy(alpha = 0.58f)
val Warn = Color(0xFFFF9F0A)
val Signal = Brush.linearGradient(listOf(Mint, Cyan))

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(darkColorScheme(primary = Mint, onPrimary = Ink, surface = Ink2, background = Ink, surfaceContainer = Color(0xFF1C2028))) {
        // Korean lines break between words, not inside them.
        val style = TextStyle(color = Color.White, fontSize = 16.sp, lineBreak = LineBreak.Heading, platformStyle = PlatformTextStyle(includeFontPadding = false))
        CompositionLocalProvider(LocalTextStyle provides style, content = content)
    }
}

@Composable
fun T(text: String, size: Int, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal, color: Color = Color.White,
      align: TextAlign? = null, lines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color = color, fontSize = size.sp, fontWeight = weight, textAlign = align, lineHeight = (size * 1.36f).sp, maxLines = lines,
         overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)

@Composable
fun Glyph(@DrawableRes id: Int, size: Int, modifier: Modifier = Modifier, tint: Color = Color.White, spoken: String? = null) =
    Icon(painterResource(id), spoken, modifier.size(size.dp), tint)

/** Milliseconds, moving with the frames while on screen. */
@Composable
fun frameTime(): Long {
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (isActive) withFrameMillis { t = it } }
    return t
}

/** Two soft lights behind everything; they drift to a new spot on every page. */
@Composable
fun GlowBackground(step: Int) {
    val spots = listOf(-.28f to -.30f, .32f to -.26f, -.22f to -.18f, .30f to -.32f, -.30f to -.24f, .24f to -.20f, 0f to -.42f)
    val (px, py) = spots[step % spots.size]
    val x by animateFloatAsState(px, tween(1200), label = "x")
    val y by animateFloatAsState(py, tween(1200), label = "y")
    Canvas(Modifier.fillMaxSize().background(Ink)) {
        fun light(color: Color, alpha: Float, at: Offset, r: Float) =
            drawCircle(Brush.radialGradient(0f to color.copy(alpha = alpha), .35f to color.copy(alpha = alpha * .72f), .7f to color.copy(alpha = alpha * .2f), 1f to Color.Transparent, center = at, radius = r), r, at)
        light(Mint, .20f, Offset(size.width * (.5f + x), size.height * (.5f + y)), size.width * .95f)
        light(Cyan, .12f, Offset(size.width * (.5f - x * .8f), size.height * .88f), size.width * .85f)
    }
}

/** The app icon's five bars. */
@Composable
fun LogoMark(size: Dp) {
    Canvas(Modifier.size(size).clip(RoundedCornerShape(size * .27f)).background(Color(0xFF171C26)).border(1.dp, Line, RoundedCornerShape(size * .27f))) {
        val bar = this.size.width * .088f * .9f
        val gap = this.size.width * .058f * .9f
        var x = (this.size.width - 5 * bar - 4 * gap) / 2
        for (h in listOf(.26f, .46f, .64f, .40f, .22f)) {
            val tall = this.size.height * h * .9f
            drawRoundRect(Signal, Offset(x, (this.size.height - tall) / 2), Size(bar, tall), CornerRadius(bar / 2))
            x += bar + gap
        }
    }
}

/** Bars that breathe on their own, or follow a level (0...1). */
@Composable
fun WaveformBars(level: Double?, bars: Int, barWidth: Dp, modifier: Modifier, brush: Brush = Signal) {
    frameTime().let { now ->
        Canvas(modifier) {
            now.hashCode()                                   // redraw with every frame
            val w = barWidth.toPx()
            var x = (size.width - w * (2 * bars - 1)) / 2
            for (h in Waveform.heights(bars, level)) {
                val tall = maxOf(w, size.height * h.toFloat())
                drawRoundRect(brush, Offset(x, (size.height - tall) / 2), Size(w, tall), CornerRadius(w / 2))
                x += 2 * w
            }
        }
    }
}

/** Full-width call to action. */
@Composable
fun SignalButton(title: String, modifier: Modifier = Modifier, filled: Boolean = true, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) .97f else 1f, spring(.7f, 600f), label = "press")
    Box(
        modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (down) .9f else 1f }.clip(CircleShape)
            .then(if (filled) Modifier.background(Signal) else Modifier.border(1.dp, Color.White.copy(alpha = .14f), CircleShape))
            .clickable(touch, null, role = Role.Button, onClick = onClick).heightIn(min = 56.dp),
        Alignment.Center,
    ) { T(title, 17, weight = FontWeight.SemiBold, color = if (filled) Ink else Color.White) }
}

@Composable
fun PillButton(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    T(title, 14, modifier.clip(CircleShape).background(Color.White.copy(alpha = .10f)).clickable(role = Role.Button, onClick = onClick).padding(16.dp, 9.dp), FontWeight.SemiBold)

@Composable
fun TextLink(title: String, onClick: () -> Unit) =
    Box(Modifier.fillMaxWidth().clip(CircleShape).clickable(role = Role.Button, onClick = onClick).heightIn(min = 44.dp), Alignment.Center) {
        T(title, 15, weight = FontWeight.SemiBold, color = Color.White.copy(alpha = .6f))
    }

fun Modifier.panel(radius: Int, fill: Color = Ink2, line: Color = Line) =
    clip(RoundedCornerShape(radius.dp)).background(fill).border(1.dp, line, RoundedCornerShape(radius.dp))

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().panel(22).padding(18.dp), Arrangement.spacedBy(14.dp), content = content)

@Composable
fun FeatureRow(@DrawableRes icon: Int, title: String, detail: String, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth().panel(18, Ink2.copy(alpha = .85f)).padding(14.dp), Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Mint.copy(alpha = .12f)), Alignment.Center) { Glyph(icon, 21, tint = Mint) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            T(title, 16, weight = FontWeight.SemiBold)
            T(detail, 14, color = Dim)
        }
    }

@Composable
fun StatusChip(@DrawableRes icon: Int, text: String, tint: Color, modifier: Modifier = Modifier) =
    Row(modifier.clip(CircleShape).background(tint.copy(alpha = .12f)).padding(12.dp, 9.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        Glyph(icon, 17, tint = tint)
        T(text, 14, weight = FontWeight.SemiBold, color = tint)
    }

@Composable
fun CloseButton(onClick: () -> Unit) =
    Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick), Alignment.Center) { Glyph(R.drawable.ic_close, 18, tint = Dim, spoken = "닫기") }

/** Fades and lifts content in, one after another. */
@Composable
fun Modifier.staggerIn(index: Int): Modifier {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(100L + index * 70); shown.animateTo(1f, spring(.85f, 130f)) }
    return graphicsLayer { alpha = shown.value.coerceIn(0f, 1f); translationY = (1 - shown.value) * 14.dp.toPx() }
}
