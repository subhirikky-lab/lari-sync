package com.subhirikky.larisync

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

val Bg = Color(0xFF0B0B10)
val CardC = Color(0xFF17171F)
val Card2C = Color(0xFF22222D)
val Lime = Color(0xFFC6FF3D)
val Mint = Color(0xFF7CFFB2)
val Purple = Color(0xFF8B5CF6)
val Pink = Color(0xFFFF4FD8)
val Ink = Color(0xFFF5F5F7)
val Mut = Color(0xFF9A9AA8)
val Hot = Color(0xFFFF5470)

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

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CardC)
            .padding(18.dp),
        content = content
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
    val brush: Brush = if (enabled) Brush.horizontalGradient(colors) else SolidColor(Color(0xFF2A2A35))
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
    Box(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Card2C)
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

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, accent: Color = Ink) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Card2C)
            .padding(14.dp)
    ) {
        Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, color = Mut, fontSize = 12.sp)
    }
}

@Composable
fun StatGrid(items: List<Triple<String, String, Color>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (l, v, c) -> StatTile(l, v, Modifier.weight(1f), c) }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

// ---------- format angka ----------
val ID: Locale = Locale("id", "ID")

fun fmtKm(m: Double): String = String.format(ID, "%.2f km", m / 1000)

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
