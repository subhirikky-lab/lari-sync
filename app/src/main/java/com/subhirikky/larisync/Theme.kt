package com.subhirikky.larisync

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// ---------- palet ----------
val Bg = Color(0xFF07070C)
val CardC = Color(0xFF15151F)
val Card2C = Color(0xFF232332)
val Lime = Color(0xFFC6FF3D)
val Mint = Color(0xFF5CFFC8)
val Purple = Color(0xFF8B5CF6)
val Pink = Color(0xFFFF4FD8)
val Sun = Color(0xFFFFD23F)
val Orange = Color(0xFFFF8A3D)
val Ink = Color(0xFFF7F7FB)
val Mut = Color(0xFF9C9CB0)
val Hot = Color(0xFFFF4D6D)

@Composable
fun LariTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Lime, onPrimary = Bg, secondary = Purple,
            background = Bg, onBackground = Ink, surface = CardC, onSurface = Ink
        ),
        content = content
    )
}

/** Latar gelap dengan "aurora" warna yang bergerak pelan. */
@Composable
fun Aurora(tint: Color = Purple, content: @Composable BoxScope.() -> Unit) {
    val tr = rememberInfiniteTransition(label = "aurora")
    val a by tr.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Reverse),
        label = "a"
    )
    Box(Modifier.fillMaxSize().background(Bg)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun blob(c: Color, cx: Float, cy: Float, r: Float) {
                drawCircle(
                    brush = Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(cx, cy), radius = r),
                    radius = r, center = Offset(cx, cy)
                )
            }
            blob(tint.copy(alpha = 0.38f), w * (0.10f + 0.25f * a), h * 0.10f, w * 0.95f)
            blob(Pink.copy(alpha = 0.20f), w * (0.95f - 0.30f * a), h * (0.42f + 0.10f * a), w * 0.80f)
            blob(Lime.copy(alpha = 0.10f), w * (0.25f + 0.35f * a), h * 0.98f, w * 0.95f)
        }
        content()
    }
}

/** Kartu kaca semi-transparan dengan garis tepi bergradasi. */
@Composable
fun Glass(modifier: Modifier = Modifier, pad: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardC.copy(alpha = 0.80f))
            .border(
                1.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.02f))),
                shape
            )
            .padding(pad),
        content = content
    )
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Glass(modifier, content = content)

@OptIn(ExperimentalTextApi::class)
@Composable
fun GradText(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    colors: List<Color> = listOf(Lime, Mint),
    italic: Boolean = false
) {
    Text(
        text,
        modifier = modifier,
        style = TextStyle(
            brush = Brush.linearGradient(colors),
            fontSize = size,
            fontWeight = FontWeight.Black,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            letterSpacing = (-0.5).sp
        )
    )
}

@Composable
fun GlowButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: List<Color> = listOf(Lime, Mint),
    textColor: Color = Bg,
    onClick: () -> Unit
) {
    val brush: Brush = if (enabled) Brush.horizontalGradient(colors) else SolidColor(Card2C)
    Box(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (enabled) textColor else Mut, fontWeight = FontWeight.Black, fontSize = 17.sp)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, color: Color = Ink, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(Card2C.copy(alpha = 0.7f))
            .border(1.dp, color.copy(alpha = 0.25f), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
fun Pill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** Kotak angka dengan emoji ikon. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, accent: Color = Ink, icon: String = "") {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .clip(shape)
            .background(Card2C.copy(alpha = 0.65f))
            .border(1.dp, accent.copy(alpha = 0.18f), shape)
            .padding(14.dp)
    ) {
        if (icon.isNotEmpty()) Text(icon, fontSize = 18.sp)
        Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, color = Mut, fontSize = 12.sp, maxLines = 1)
    }
}

data class Stat(val label: String, val value: String, val color: Color, val icon: String)

@Composable
fun StatGrid(items: List<Stat>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { s -> StatTile(s.label, s.value, Modifier.weight(1f), s.color, s.icon) }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/** Bar sinyal GPS (1–5) seperti indikator sinyal HP. */
@Composable
fun SignalBars(level: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.height(22.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        for (i in 1..5) {
            Box(
                Modifier
                    .width(6.dp)
                    .fillMaxHeight(i / 5f)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (i <= level) Lime else Card2C)
            )
        }
    }
}

fun gpsLevel(acc: Float?): Int = when {
    acc == null -> 0
    acc <= 5f -> 5
    acc <= 10f -> 4
    acc <= 15f -> 3
    acc <= 30f -> 2
    else -> 1
}

/** Lingkaran nomor langkah. */
@Composable
fun StepBadge(n: Int, done: Boolean) {
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(
                if (done) Brush.linearGradient(listOf(Lime, Mint))
                else Brush.linearGradient(listOf(Purple, Pink))
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(if (done) "✓" else n.toString(), color = if (done) Bg else Ink, fontWeight = FontWeight.Black, fontSize = 16.sp)
    }
}

fun hrColor(hr: Double): Color = when {
    hr.isNaN() -> Mut
    hr < 120 -> Mint
    hr < 140 -> Lime
    hr < 155 -> Sun
    hr < 170 -> Orange
    else -> Hot
}

// ---------- format angka ----------
val ID: Locale = Locale("id", "ID")

fun fmtKm(m: Double): String = String.format(ID, "%.2f km", m / 1000)
fun fmtKmNum(m: Double): String = String.format(ID, "%.2f", m / 1000)

fun fmtDur(s: Double): String {
    if (s.isNaN()) return "–"
    val x = s.roundToLong()
    val h = x / 3600
    val m = (x % 3600) / 60
    val sec = x % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
    else String.format(Locale.US, "%d:%02d", m, sec)
}

fun fmtPace(secPerKm: Double): String {
    if (secPerKm.isNaN() || secPerKm <= 0 || secPerKm > 3600) return "–"
    val x = secPerKm.roundToLong()
    return String.format(Locale.US, "%d:%02d", x / 60, x % 60)
}

fun f0(v: Double): String = if (v.isNaN()) "–" else v.roundToInt().toString()
