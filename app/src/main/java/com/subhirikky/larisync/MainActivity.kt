package com.subhirikky.larisync

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val authCode = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent { LariSyncApp(authCode) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        val d = i?.data ?: return
        if (d.scheme == "larisync") authCode.value = d.getQueryParameter("code") ?: ""
    }
}

sealed class Screen {
    object Home : Screen()
    object Setup : Screen()
    data class Detail(val id: String) : Screen()
}

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        toast(ctx, "Nggak bisa buka link: $url")
    }
}

/** Buka link di browser (bukan app Strava), supaya login OAuth stabil. */
fun openInBrowser(ctx: Context, url: String) {
    val pm = ctx.packageManager
    val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
    val browsers = pm.queryIntentActivities(probe, PackageManager.MATCH_ALL)
        .map { it.activityInfo.packageName }
        .filter { it != "com.strava" && it != ctx.packageName }
    val pkg = listOf("com.android.chrome", "com.sec.android.app.sbrowser").firstOrNull { it in browsers }
        ?: browsers.firstOrNull()
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    if (pkg != null) i.setPackage(pkg)
    try {
        ctx.startActivity(i)
    } catch (e: Exception) {
        openUrl(ctx, url)
    }
}

/** Kirim file mentah rekaman (CSV GPS + TCX gabungan) lewat WhatsApp/Email/Drive. */
fun shareRun(ctx: Context, store: RunStore, id: String) {
    val uris = ArrayList<Uri>()
    for (f in store.files(id)) uris.add(FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f))
    if (uris.isEmpty()) { toast(ctx, "Nggak ada file buat dikirim"); return }
    val i = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        putExtra(Intent.EXTRA_SUBJECT, "Data lari $id")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        ctx.startActivity(Intent.createChooser(i, "Kirim data lari"))
    } catch (e: Exception) {
        toast(ctx, "Gagal kirim: ${e.message}")
    }
}

@Composable
fun LariSyncApp(authCode: MutableState<String?>) {
    val ctx = LocalContext.current
    val strava = remember { Strava(ctx) }
    val store = remember { RunStore(ctx) }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var refresh by remember { mutableIntStateOf(0) }
    val rec by RunRecorderService.state.collectAsState()

    val code = authCode.value
    LaunchedEffect(code) {
        if (code != null) {
            authCode.value = null
            screen = Screen.Setup
            if (code.isEmpty()) {
                toast(ctx, "Login Strava dibatalin")
            } else {
                try {
                    strava.exchange(code)
                    toast(ctx, "Strava nyambung ✅")
                } catch (e: Exception) {
                    toast(ctx, "Gagal login: ${e.message}")
                }
                refresh++
            }
        }
    }

    LariTheme {
        Aurora(tint = if (rec.recording) Hot else Purple) {
            Box(Modifier.fillMaxSize().statusBarsPadding()) {
                BackHandler(enabled = !rec.recording && screen != Screen.Home) { screen = Screen.Home }
                if (rec.recording) {
                    RecordingScreen(rec) {
                        val id = rec.runId
                        RunRecorderService.stop(ctx)
                        refresh++
                        if (id != null) screen = Screen.Detail(id)
                    }
                } else {
                    when (val s = screen) {
                        is Screen.Home -> HomeScreen(store, strava, refresh,
                            onStart = { RunRecorderService.start(ctx) },
                            onOpen = { screen = Screen.Detail(it) },
                            onSetup = { screen = Screen.Setup })
                        is Screen.Setup -> SetupScreen(strava, refresh) { screen = Screen.Home }
                        is Screen.Detail -> DetailScreen(s.id, store, strava,
                            onBack = { refresh++; screen = Screen.Home },
                            onSetup = { screen = Screen.Setup })
                    }
                }
            }
        }
    }
}

// ======================================================================
// GPS STATUS
// ======================================================================

data class GpsStatus(val acc: Float? = null, val sats: Int = 0, val used: Int = 0, val fixAt: Long = 0L)

@Composable
fun rememberGpsStatus(enabled: Boolean): State<GpsStatus> {
    val ctx = LocalContext.current
    val st = remember { mutableStateOf(GpsStatus()) }
    DisposableEffect(enabled) {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                st.value = st.value.copy(acc = location.accuracy, fixAt = System.currentTimeMillis())
            }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        val cb = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                var u = 0
                for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) u++
                st.value = st.value.copy(sats = status.satelliteCount, used = u)
            }
        }
        if (enabled) {
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
                lm.registerGnssStatusCallback(cb, Handler(Looper.getMainLooper()))
            } catch (e: SecurityException) {
                // izin belum ada
            }
        }
        onDispose {
            lm.removeUpdates(listener)
            lm.unregisterGnssStatusCallback(cb)
        }
    }
    return st
}

fun hasLocation(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

// ======================================================================
// KOMPONEN VISUAL
// ======================================================================

/** Tombol bulat besar dengan cincin gradien berputar + denyut saat siap. */
@Composable
fun GasButton(ready: Boolean, onClick: () -> Unit) {
    val tr = rememberInfiniteTransition(label = "gas")
    val rot by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "rot")
    val pulse by tr.animateFloat(1f, 1.10f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
        if (ready) {
            Box(
                Modifier
                    .size(230.dp)
                    .graphicsLayer { scaleX = pulse; scaleY = pulse }
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Lime.copy(alpha = 0.40f), Color.Transparent)))
            )
        }
        Canvas(Modifier.size(196.dp)) {
            rotate(if (ready) rot else 0f) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        if (ready) listOf(Lime, Purple, Pink, Lime)
                        else listOf(Card2C, Mut.copy(alpha = 0.5f), Card2C)
                    ),
                    radius = size.minDimension / 2 - 6.dp.toPx(),
                    style = Stroke(width = 10.dp.toPx())
                )
            }
        }
        Box(
            Modifier
                .size(162.dp)
                .clip(CircleShape)
                .background(
                    if (ready) Brush.linearGradient(listOf(Lime, Mint))
                    else Brush.linearGradient(listOf(Card2C, CardC))
                )
                .clickable(enabled = ready, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (ready) "GAS!" else "• • •",
                    color = if (ready) Bg else Mut,
                    fontSize = 42.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic
                )
                Text(
                    if (ready) "tap buat mulai" else "nunggu GPS",
                    color = if (ready) Bg.copy(alpha = 0.7f) else Mut,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** Peta mini rute (koordinat sudah dinormalisasi 0..1). */
@Composable
fun MiniRoute(pts: List<Pair<Float, Float>>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (pts.size < 2) {
            drawCircle(Mut.copy(alpha = 0.4f), radius = 4.dp.toPx(), center = center)
            return@Canvas
        }
        val pad = 8.dp.toPx()
        val w = size.width - 2 * pad
        val h = size.height - 2 * pad
        val p = Path()
        pts.forEachIndexed { i, (x, y) ->
            val px = pad + x * w
            val py = pad + (1 - y) * h
            if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
        drawPath(p, Lime.copy(alpha = 0.25f), style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(p, Brush.linearGradient(listOf(Lime, Pink)), style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

fun thumbOf(pts: List<GpsPoint>): List<Pair<Float, Float>> {
    val ok = pts.filter { !it.lat.isNaN() && it.acc <= 30f }
    if (ok.size < 2) return emptyList()
    val step = max(1, ok.size / 80)
    val s = ok.filterIndexed { i, _ -> i % step == 0 }
    val k = cos(Math.toRadians(s[0].lat))
    val xs = s.map { it.lon * k }
    val ys = s.map { it.lat }
    val x0 = xs.min()
    val y0 = ys.min()
    val span = max(max(xs.max() - x0, ys.max() - y0), 1e-6)
    val ox = (span - (xs.max() - x0)) / 2
    val oy = (span - (ys.max() - y0)) / 2
    return s.indices.map { i -> ((xs[i] - x0 + ox) / span).toFloat() to ((ys[i] - y0 + oy) / span).toFloat() }
}

// ======================================================================
// HOME
// ======================================================================

@Composable
fun HomeScreen(
    store: RunStore,
    strava: Strava,
    refresh: Int,
    onStart: () -> Unit,
    onOpen: (String) -> Unit,
    onSetup: () -> Unit
) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasLocation(ctx)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasLocation(ctx)
    }
    val gps by rememberGpsStatus(granted)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val runs = remember(refresh) { store.list() }
    val thumbs by produceState(initialValue = emptyMap<String, List<Pair<Float, Float>>>(), refresh) {
        value = withContext(Dispatchers.IO) { runs.take(15).associate { it.id to thumbOf(store.points(it.id)) } }
    }
    val acc = gps.acc
    val fresh = now - gps.fixAt < 5000
    val ready = granted && acc != null && acc <= 15f && fresh

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greet = when (hour) {
        in 4..10 -> "Pagi"
        in 11..14 -> "Siang"
        in 15..17 -> "Sore"
        else -> "Malam"
    }
    val name = strava.athlete.ifBlank { "runner" }
    val weekAgo = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
    val week = runs.filter { it.start >= weekAgo }
    val weekKm = week.sumOf { it.distM }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$greet, $name 👋", color = Mut, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                GradText("LariSync", 42.sp, colors = listOf(Lime, Mint, Purple), italic = true)
            }
            Box(
                Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(CardC.copy(alpha = 0.8f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .clickable(onClick = onSetup),
                contentAlignment = Alignment.Center
            ) { Text("⚙️", fontSize = 22.sp) }
        }

        // ringkasan minggu ini
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("km minggu ini", fmtKmNum(weekKm), Modifier.weight(1f), Lime, "🔥")
            StatTile("lari minggu ini", week.size.toString(), Modifier.weight(1f), Pink, "🏃")
            StatTile(
                "Strava", if (strava.connected) "ON" else "OFF",
                Modifier.weight(1f).clickable(onClick = onSetup),
                if (strava.connected) Mint else Hot, "🔗"
            )
        }

        // kartu GPS + tombol GAS
        Glass {
            if (!granted) {
                Text("📍", fontSize = 36.sp)
                Text("Izinin lokasi dulu ya", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Text("Biar HP bisa jadi antena GPS pas kamu lari.", color = Mut, fontSize = 14.sp)
                Spacer(Modifier.height(14.dp))
                GlowButton("Kasih izin lokasi") {
                    val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                    launcher.launch(perms.toTypedArray())
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                ready -> "GPS siap, gas! ✅"
                                acc != null && fresh -> "Dikit lagi… 🛰️"
                                else -> "Nyari sinyal… 🛰️"
                            },
                            color = if (ready) Lime else Ink, fontSize = 20.sp, fontWeight = FontWeight.Black
                        )
                        Text(
                            "${gps.used}/${gps.sats} satelit · " + (if (acc != null && fresh) "±${acc.roundToInt()} m" else "akurasi –"),
                            color = Mut, fontSize = 13.sp
                        )
                    }
                    SignalBars(if (fresh) gpsLevel(acc) else 0)
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    GasButton(ready, onStart)
                }
                Text(
                    if (ready) "Jangan lupa start lari di jam juga ⌚"
                    else "Tips: berdiri di tempat terbuka 30–60 detik",
                    color = Mut, fontSize = 13.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                )
                if (!ready) {
                    TextButton(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                        Text("Mulai aja tanpa nunggu →", color = Mut)
                    }
                }
            }
        }

        // riwayat
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Riwayat lari", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            Text("${runs.size} rekaman", color = Mut, fontSize = 13.sp)
        }
        if (runs.isEmpty()) {
            Glass {
                Text("Masih kosong nih 👀", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Lari pertama kamu bakal muncul di sini.", color = Mut, fontSize = 14.sp)
            }
        }
        runs.forEach { r ->
            val date = SimpleDateFormat("EEE, d MMM · HH.mm", ID).format(Date(r.start))
            val shape = RoundedCornerShape(24.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(CardC.copy(alpha = 0.80f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
                    .clickable { onOpen(r.id) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniRoute(
                    thumbs[r.id] ?: emptyList(),
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Card2C)
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(fmtKm(r.distM), color = Ink, fontWeight = FontWeight.Black, fontSize = 20.sp)
                    Text(
                        (if (r.movingS > 0) "⏱️ ${fmtDur(r.movingS)} gerak · " else "") + date,
                        color = Mut, fontSize = 13.sp
                    )
                }
                if (r.stravaId > 0) Pill("✅ Strava", Lime.copy(alpha = 0.14f), Lime)
                else Pill("Sync →", Purple.copy(alpha = 0.25f), Pink)
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

// ======================================================================
// REKAM
// ======================================================================

@Composable
fun stateLook(state: Int): Triple<String, String, Color> = when (state) {
    ST_LARI -> Triple("🏃", "LARI", Lime)
    ST_JALAN -> Triple("🚶", "JALAN", Sun)
    else -> Triple("🧍", "DIAM", Mut)
}

@Composable
fun RecordingScreen(rec: RecState, onStop: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(500); now = System.currentTimeMillis() } }
    val elapsed = (now - rec.startMs) / 1000.0
    val movingS = rec.movingMs / 1000.0
    val pace = if (rec.state != ST_DIAM && rec.recentSpeed > 0.5) 1000.0 / rec.recentSpeed else Double.NaN
    val avgPace = if (rec.distM > 50 && movingS > 0) movingS / (rec.distM / 1000) else Double.NaN
    val gpsOk = now - rec.lastFixMs < 5000
    val acc = rec.acc
    val kmIndex = floor(rec.distM / 1000).toInt() + 1
    val kmFrac = ((rec.distM % 1000) / 1000).toFloat()
    val (emoji, label, stColor) = stateLook(rec.state)

    val tr = rememberInfiniteTransition(label = "live")
    val blink by tr.animateFloat(1f, 0.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "blink")
    val bob by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "bob")

    // tahan untuk stop
    val hold = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val stopNow by rememberUpdatedState(onStop)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Hot.copy(alpha = 0.18f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("● LIVE", color = Hot.copy(alpha = blink), fontSize = 13.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (gpsOk && acc != null) "±${acc.roundToInt()} m  " else "GPS ilang…  ",
                color = if (gpsOk) Mut else Pink, fontSize = 13.sp
            )
            SignalBars(if (gpsOk) gpsLevel(acc) else 0)
        }

        // status gerak sekarang
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(stColor.copy(alpha = 0.16f))
                .border(1.dp, stColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                emoji, fontSize = 22.sp,
                modifier = Modifier.graphicsLayer { translationY = if (rec.state == ST_DIAM) 0f else -6f * bob }
            )
            Spacer(Modifier.width(8.dp))
            Text(label, color = stColor, fontSize = 18.sp, fontWeight = FontWeight.Black)
        }

        // cincin progres km
        Box(Modifier.size(270.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 18.dp.toPx()
                val r = size.minDimension / 2 - sw
                drawCircle(Card2C.copy(alpha = 0.8f), radius = r, style = Stroke(width = sw))
                rotate(-90f) {
                    drawArc(
                        brush = Brush.sweepGradient(listOf(Lime, Mint, Purple, Pink, Lime)),
                        startAngle = 0f,
                        sweepAngle = 360f * kmFrac,
                        useCenter = false,
                        topLeft = Offset(center.x - r, center.y - r),
                        size = Size(2 * r, 2 * r),
                        style = Stroke(width = sw, cap = StrokeCap.Round)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("waktu gerak", color = Mut, fontSize = 13.sp)
                Text(fmtDur(movingS), color = Ink, fontSize = 56.sp, fontWeight = FontWeight.Black)
                Text("total ${fmtDur(elapsed)}", color = Mut, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                GradText("km ke-$kmIndex · ${(kmFrac * 100).roundToInt()}%", 15.sp, colors = listOf(Lime, Pink))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("jarak (kasar)", fmtKmNum(rec.distM), Modifier.weight(1f), Lime, "📏")
            StatTile("pace sekarang", fmtPace(pace), Modifier.weight(1f), Pink, "⚡")
            StatTile("pace rata²", fmtPace(avgPace), Modifier.weight(1f), Purple, "📈")
        }
        Text(
            "Waktu gerak cuma jalan pas kamu lari/jalan — berhenti di lampu merah nggak dihitung. Angka final + HR & cadence dihitung pas sinkron.",
            color = Mut, fontSize = 12.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))

        // tombol tahan untuk stop
        Box(
            Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Card2C.copy(alpha = 0.85f))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        val job = scope.launch {
                            hold.animateTo(1f, tween(1200, easing = LinearEasing))
                            stopNow()
                        }
                        tryAwaitRelease()
                        if (hold.value < 1f) {
                            job.cancel()
                            scope.launch { hold.animateTo(0f, tween(250)) }
                        }
                    })
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(hold.value.coerceIn(0.001f, 1f))
                    .background(Brush.horizontalGradient(listOf(Hot, Pink)))
            )
            Text(
                if (hold.value > 0f) "Tahan terus… 🛑" else "Tahan buat STOP ✋",
                color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
            )
        }
        Text("Jangan lupa stop di jam juga ⌚", color = Mut, fontSize = 12.sp)
    }
}

// ======================================================================
// DETAIL & SINKRON
// ======================================================================

@Composable
fun DetailScreen(id: String, store: RunStore, strava: Strava, onBack: () -> Unit, onSetup: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var meta by remember { mutableStateOf(store.get(id)) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<MergeResult?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    var openedStrava by remember { mutableStateOf(false) }
    val prefs = remember { ctx.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var distMode by remember { mutableIntStateOf(prefs.getInt("distMode", DIST_SMOOTH)) }
    var lastPts by remember { mutableStateOf<List<GpsPoint>?>(null) }
    var lastWd by remember { mutableStateOf<WatchData?>(null) }
    var lastAct by remember { mutableStateOf<StravaActivity?>(null) }
    val savedTcx = remember(meta) { store.tcx(id) }
    val m = meta

    fun say(msg: String, err: Boolean = false) { status = msg; isError = err }

    fun findAndMerge() {
        val mm = meta ?: return
        busy = true
        say("Nyari aktivitas Mi Fitness di Strava… 🔍")
        scope.launch {
            try {
                val pts = withContext(Dispatchers.IO) { store.points(id) }
                if (pts.size < 10) throw IllegalStateException("Rekaman GPS di HP terlalu sedikit.")
                val startS = pts.first().t / 1000
                val endS = pts.last().t / 1000
                val list = strava.activitiesAround(startS, endS)
                val best = list
                    .filter { !it.externalId.startsWith("larisync") && it.id != mm.stravaId }
                    .map { a -> a to (min(endS, a.startEpochS + a.elapsedS) - max(startS, a.startEpochS)) }
                    .filter { it.second >= 60 }
                    .maxByOrNull { it.second }
                    ?.first
                    ?: throw IllegalStateException("Belum nemu aktivitas jam di Strava. Pastikan jam udah sync ke Mi Fitness → Strava, terus coba lagi.")
                say("Ketemu \"${best.name}\" — lagi digabung… ⚙️")
                val wd = strava.watchData(best)
                if (wd.hr == null) throw IllegalStateException("Aktivitas \"${best.name}\" nggak punya data HR.")
                lastPts = pts
                lastWd = wd
                lastAct = best
                val r = withContext(Dispatchers.Default) { merge(pts, wd, distMode, best.distM) }
                val tcx = withContext(Dispatchers.Default) { buildTcx(r) }
                withContext(Dispatchers.IO) {
                    store.saveTcx(id, tcx)
                    store.setMatch(id, best.id, best.name)
                }
                result = r
                meta = store.get(id)
                say("Data udah nyatu! Cek hasilnya 👇")
            } catch (e: Exception) {
                say(e.message ?: "Ada error", true)
            } finally {
                busy = false
            }
        }
    }

    fun changeMode(newMode: Int) {
        val pts = lastPts ?: return
        val wd = lastWd ?: return
        val act = lastAct ?: return
        distMode = newMode
        prefs.edit().putInt("distMode", newMode).apply()
        scope.launch {
            try {
                val r = withContext(Dispatchers.Default) { merge(pts, wd, newMode, act.distM) }
                val tcx = withContext(Dispatchers.Default) { buildTcx(r) }
                withContext(Dispatchers.IO) { store.saveTcx(id, tcx) }
                result = r
                say("Jarak diganti: ${fmtKm(r.dist.last())} ✅")
            } catch (e: Exception) {
                say(e.message ?: "Ada error", true)
            }
        }
    }

    fun upload() {
        val mm = meta ?: return
        val tcx = store.tcx(id) ?: return
        busy = true
        say("Upload ke Strava… 🚀")
        scope.launch {
            try {
                val name = mm.matchName.ifBlank { "Lari" }
                val desc = strava.description
                val aid = strava.upload(tcx, name, desc, "larisync-$id.tcx")
                withContext(Dispatchers.IO) { store.setStrava(id, aid) }
                meta = store.get(id)
                say("Mantap! Udah masuk Strava 🎉")
            } catch (e: Exception) {
                say(e.message ?: "Upload gagal", true)
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(CardC.copy(alpha = 0.8f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("←", color = Ink, fontSize = 22.sp) }
            Spacer(Modifier.width(12.dp))
            Text("Sinkron lari", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
        }

        if (m == null) {
            Text("Rekaman nggak ketemu.", color = Hot)
            return@Column
        }

        val r = result

        // kartu utama bergradasi
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(Brush.linearGradient(listOf(Purple, Pink, Orange)))
                .padding(22.dp)
        ) {
            Column {
                Text(
                    SimpleDateFormat("EEEE, d MMM yyyy · HH.mm", ID).format(Date(m.start)),
                    color = Ink.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        fmtKmNum(r?.dist?.last() ?: m.distM),
                        color = Ink, fontSize = 64.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic
                    )
                    Text(
                        " km", color = Ink.copy(alpha = 0.85f), fontSize = 22.sp, fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                if (r != null) {
                    Text(
                        "⚡ ${fmtPace(r.total.pace)} /km   ❤️ ${f0(r.total.hr)} bpm",
                        color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        "⏱️ gerak ${fmtDur(r.total.movingS)}  ·  total ${fmtDur(r.elapsedS)}",
                        color = Ink.copy(alpha = 0.9f), fontSize = 14.sp, fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        if (m.stravaId > 0) "Udah di Strava ✅" else "Jarak live (kasar) — sinkron buat angka final",
                        color = Ink.copy(alpha = 0.85f), fontSize = 13.sp
                    )
                    if (m.movingS > 0) {
                        Text(
                            "⏱️ gerak ${fmtDur(m.movingS)}  ·  total ${fmtDur(max(0L, m.end - m.start) / 1000.0)}",
                            color = Ink.copy(alpha = 0.9f), fontSize = 14.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (!strava.connected) {
            Glass {
                Text("Hubungin Strava dulu 🔗", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text("Biar data HR & cadence jam bisa diambil.", color = Mut, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                GlowButton("Buka Setup", onClick = onSetup)
            }
        }

        if (status.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background((if (isError) Hot else Lime).copy(alpha = 0.12f))
                    .padding(14.dp)
            ) {
                Text(status, color = if (isError) Hot else Lime, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }

        val merged = r != null || (savedTcx != null && m.matchId > 0)

        // langkah 1
        Glass {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepBadge(1, merged)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Ambil data jam", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    Text("Jam harus udah sync ke Mi Fitness → Strava", color = Mut, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            GlowButton(
                if (busy) "Bentar ya…" else if (r != null) "Gabung ulang 🔁" else "Cari & gabung 🔍",
                enabled = !busy && strava.connected
            ) { findAndMerge() }
        }

        if (r != null) {
            Glass {
                val diff = r.startDiffS.roundToInt()
                Text("Rute", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text(
                    when {
                        abs(diff) < 2 -> "Start jam & HP barengan 👌"
                        diff > 0 -> "Jam di-start $diff detik setelah HP — udah disesuaikan"
                        else -> "Jam di-start ${-diff} detik sebelum HP — udah disesuaikan"
                    },
                    color = Mut, fontSize = 13.sp
                )
                if (r.hasHr && r.hrCover < 0.8) {
                    Text("⚠ HR cuma ada di ${(r.hrCover * 100).roundToInt()}% waktu lari", color = Pink, fontSize = 13.sp)
                }
                Spacer(Modifier.height(10.dp))
                RouteMap(r)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Text("━ lari", color = Lime, fontSize = 12.sp)
                    Text("━ jalan", color = Sun, fontSize = 12.sp)
                    Text("━ diam", color = Mut, fontSize = 12.sp)
                    Text("┄ GPS jam", color = Mut.copy(alpha = 0.6f), fontSize = 12.sp)
                }
                Text("${r.spikes} titik GPS loncat dibuang", color = Mut, fontSize = 12.sp)
            }
            Glass {
                Text("Sumber jarak", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text("Pilih yang paling cocok sama jarak aslinya. Pilihan diingat buat lari berikutnya.", color = Mut, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                listOf(
                    Triple(DIST_SMOOTH, "📡 GPS HP (dibersihkan)", r.smoothDistM),
                    Triple(DIST_RAW, "📍 GPS HP (tanpa perataan)", r.rawCleanDistM),
                    Triple(DIST_WATCH, "⌚ Samakan dengan jam", r.watchDistM)
                ).forEach { (mode, label, d) ->
                    val sel = distMode == mode
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(shape)
                            .background(if (sel) Lime.copy(alpha = 0.14f) else Card2C.copy(alpha = 0.6f))
                            .border(1.dp, if (sel) Lime else Color.Transparent, shape)
                            .clickable(enabled = !busy && d > 0) { changeMode(mode) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, color = if (sel) Lime else Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(if (d > 0) fmtKm(d) else "–", color = if (sel) Lime else Ink, fontSize = 16.sp, fontWeight = FontWeight.Black)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Rincian", color = Mut, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("• GPS HP mentah (seluruh rekaman, = angka live): ${fmtKm(r.rawFullDistM)}", color = Mut, fontSize = 13.sp)
                Text("• Rekaman HP dipotong: awal ${fmtDur(r.trimStartS)}, akhir ${fmtDur(r.trimEndS)}", color = Mut, fontSize = 13.sp)
                Text("• Titik GPS loncat dibuang: ${r.spikes}", color = Mut, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                GhostButton("📤 Kirim data mentah (buat kalibrasi)", color = Purple) { shareRun(ctx, store, id) }
            }
            Glass {
                Text("Aktivitas", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text("Dideteksi dari kecepatan GPS + cadence jam", color = Mut, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                ActivityBreakdown(r.runS, r.walkS, r.idleS)
            }
            Glass {
                Text("Statistik", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(10.dp))
                val t = r.total
                StatGrid(
                    listOf(
                        Stat("pace rata-rata /km", fmtPace(t.pace), Lime, "⚡"),
                        Stat("waktu gerak", fmtDur(t.movingS), Ink, "⏱️"),
                        Stat("waktu total", fmtDur(r.elapsedS), Mut, "🕒"),
                        Stat("pace total /km", fmtPace(if (r.dist.last() > 0) r.elapsedS / (r.dist.last() / 1000) else Double.NaN), Mut, "🐢"),
                        Stat("HR rata-rata", f0(t.hr) + " bpm", hrColor(t.hr), "❤️"),
                        Stat("HR maks", f0(t.hrMax) + " bpm", hrColor(t.hrMax), "💥"),
                        Stat("cadence", f0(t.spm) + " spm", Purple, "👟"),
                        Stat("stride", if (t.stride.isNaN()) "–" else String.format(ID, "%.2f m", t.stride), Pink, "📏"),
                        Stat("langkah", f0(t.steps), Mint, "🦶"),
                        Stat("titik GPS loncat", r.spikes.toString(), Mut, "🧹")
                    )
                )
            }
            Glass {
                Text("Split per km", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(8.dp))
                SplitBars(r.splits)
            }
        } else if (savedTcx != null && m.matchId > 0) {
            Glass {
                Text("Data gabungan tersimpan ✅", color = Lime, fontSize = 16.sp, fontWeight = FontWeight.Black)
                Text("Dari \"${m.matchName}\". Tinggal langkah 2 & 3.", color = Mut, fontSize = 14.sp)
            }
        }

        if (merged && m.matchId > 0) {
            Glass {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBadge(2, m.stravaId > 0 || openedStrava)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Hapus aktivitas Mi Fitness", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text("Strava nolak 2 aktivitas di jam yang sama", color = Mut, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Buka → ⋯ → Delete → balik ke sini.", color = Mut, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                GhostButton("🗑️  Buka \"${m.matchName}\" di Strava", color = Pink) {
                    openedStrava = true
                    openUrl(ctx, "https://www.strava.com/activities/${m.matchId}")
                }
            }
            Glass {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBadge(3, m.stravaId > 0)
                    Spacer(Modifier.width(12.dp))
                    Text("Upload hasil gabungan", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.height(12.dp))
                if (m.stravaId > 0) {
                    GlowButton("Lihat di Strava ✅", colors = listOf(Purple, Pink), textColor = Ink) {
                        openUrl(ctx, "https://www.strava.com/activities/${m.stravaId}")
                    }
                } else {
                    GlowButton(if (busy) "Bentar ya…" else "Upload ke Strava 🚀", enabled = !busy && strava.connected) { upload() }
                }
            }
        }

        if (r == null) {
            TextButton(onClick = { shareRun(ctx, store, id) }, modifier = Modifier.fillMaxWidth()) {
                Text("📤 Kirim data mentah rekaman ini", color = Mut)
            }
        }
        TextButton(onClick = { askDelete = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Hapus rekaman ini dari HP", color = Mut)
        }
        Spacer(Modifier.height(30.dp))
    }

    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("Hapus rekaman?") },
            text = { Text("Cuma dihapus dari HP. Aktivitas di Strava nggak kena.") },
            confirmButton = {
                TextButton(onClick = { askDelete = false; store.delete(id); onBack() }) { Text("Hapus", color = Hot) }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Batal") } },
            containerColor = CardC
        )
    }
}

@Composable
fun RouteMap(r: MergeResult) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(270.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Card2C, Bg)))
    ) {
        var x0 = Double.MAX_VALUE
        var x1 = -Double.MAX_VALUE
        var y0 = Double.MAX_VALUE
        var y1 = -Double.MAX_VALUE
        for (i in r.x.indices) {
            x0 = min(x0, r.x[i]); x1 = max(x1, r.x[i]); y0 = min(y0, r.y[i]); y1 = max(y1, r.y[i])
        }
        val pad = 24f
        val w = size.width
        val h = size.height
        val sc = min((w - 2 * pad) / max(1.0, x1 - x0), (h - 2 * pad) / max(1.0, y1 - y0)).toFloat()
        val ox = (w - ((x1 - x0) * sc).toFloat()) / 2
        val oy = (h - ((y1 - y0) * sc).toFloat()) / 2
        fun px(x: Double) = ox + ((x - x0) * sc).toFloat()
        fun py(y: Double) = h - oy - ((y - y0) * sc).toFloat()

        // grid halus
        val g = 40.dp.toPx()
        var gx = 0f
        while (gx < w) { drawLine(Color.White.copy(alpha = 0.04f), Offset(gx, 0f), Offset(gx, h)); gx += g }
        var gy = 0f
        while (gy < h) { drawLine(Color.White.copy(alpha = 0.04f), Offset(0f, gy), Offset(w, gy)); gy += g }

        if (r.watchXY.size > 1) {
            val wp = Path()
            r.watchXY.forEachIndexed { i, (wx, wy) ->
                if (i == 0) wp.moveTo(px(wx), py(wy)) else wp.lineTo(px(wx), py(wy))
            }
            drawPath(wp, Mut.copy(alpha = 0.5f), style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val p = Path()
        for (i in r.x.indices) {
            if (i == 0) p.moveTo(px(r.x[i]), py(r.y[i])) else p.lineTo(px(r.x[i]), py(r.y[i]))
        }
        drawPath(p, Lime.copy(alpha = 0.14f), style = Stroke(width = 26f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val runP = Path()
        val walkP = Path()
        val idleP = Path()
        for (i in 1 until r.x.size) {
            val tp = when (r.state[i]) {
                ST_LARI -> runP
                ST_JALAN -> walkP
                else -> idleP
            }
            tp.moveTo(px(r.x[i - 1]), py(r.y[i - 1]))
            tp.lineTo(px(r.x[i]), py(r.y[i]))
        }
        drawPath(idleP, Mut, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(walkP, Sun, style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(runP, Lime, style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val s0 = Offset(px(r.x.first()), py(r.y.first()))
        val s1 = Offset(px(r.x.last()), py(r.y.last()))
        drawCircle(Bg, 15f, s0)
        drawCircle(Mint, 10f, s0)
        drawCircle(Bg, 15f, s1)
        drawCircle(Pink, 10f, s1)
    }
}

/** Bar bertumpuk Lari / Jalan / Diam + rincian waktu. */
@Composable
fun ActivityBreakdown(runS: Double, walkS: Double, idleS: Double) {
    val tot = max(1.0, runS + walkS + idleS)
    Row(
        Modifier
            .fillMaxWidth()
            .height(20.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Card2C)
    ) {
        if (runS > 0) Box(Modifier.weight((runS / tot).toFloat()).fillMaxHeight().background(Brush.horizontalGradient(listOf(Lime, Mint))))
        if (walkS > 0) Box(Modifier.weight((walkS / tot).toFloat()).fillMaxHeight().background(Sun))
        if (idleS > 0) Box(Modifier.weight((idleS / tot).toFloat()).fillMaxHeight().background(Mut.copy(alpha = 0.6f)))
    }
    Spacer(Modifier.height(12.dp))
    listOf(
        Triple("🏃  Lari", runS, Lime),
        Triple("🚶  Jalan", walkS, Sun),
        Triple("🧍  Diam / berhenti", idleS, Mut)
    ).forEach { (label, sec, c) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c))
            Spacer(Modifier.width(10.dp))
            Text(label, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(fmtDur(sec), color = c, fontSize = 16.sp, fontWeight = FontWeight.Black)
            Text("${(sec / tot * 100).roundToInt()}%", color = Mut, fontSize = 13.sp, modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
        }
    }
}

/** Split per km sebagai bar (lebih cepat = lebih panjang), HR diwarnai per zona. */
@Composable
fun SplitBars(splits: List<Split>) {
    val full = splits.filter { !it.partial && !it.pace.isNaN() }
    val fastest = full.minOfOrNull { it.pace }
    val slowest = full.maxOfOrNull { it.pace }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("km", color = Mut, fontSize = 12.sp, modifier = Modifier.width(36.dp))
        Text("pace", color = Mut, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("HR", color = Mut, fontSize = 12.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.End)
        Text("cad", color = Mut, fontSize = 12.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.End)
        Text("stride", color = Mut, fontSize = 12.sp, modifier = Modifier.width(50.dp), textAlign = TextAlign.End)
    }
    splits.forEachIndexed { idx, s ->
        val isFast = fastest != null && s.pace == fastest && !s.partial
        val frac = if (fastest != null && slowest != null && slowest > fastest && !s.pace.isNaN()) {
            (0.35 + 0.65 * (slowest - s.pace) / (slowest - fastest)).toFloat().coerceIn(0.2f, 1f)
        } else 1f
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (s.partial) String.format(ID, "%.1f", s.distM / 1000) else "${idx + 1}",
                color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp)
            )
            Box(Modifier.weight(1f).height(30.dp), contentAlignment = Alignment.CenterStart) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(frac)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.horizontalGradient(
                                if (isFast) listOf(Lime, Mint)
                                else listOf(Purple.copy(alpha = 0.75f), Pink.copy(alpha = 0.75f))
                            )
                        )
                )
                Text(
                    (if (isFast) "🔥 " else "") + fmtPace(s.pace),
                    color = if (isFast) Bg else Ink, fontSize = 14.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
            Text(
                f0(s.hr), color = hrColor(s.hr), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(42.dp), textAlign = TextAlign.End
            )
            Text(f0(s.spm), color = Ink, fontSize = 15.sp, modifier = Modifier.width(42.dp), textAlign = TextAlign.End)
            Text(
                if (s.stride.isNaN()) "–" else String.format(ID, "%.2f", s.stride),
                color = Ink, fontSize = 15.sp, modifier = Modifier.width(50.dp), textAlign = TextAlign.End
            )
        }
    }
}

// ======================================================================
// SETUP
// ======================================================================

@Composable
fun SetupScreen(strava: Strava, refresh: Int, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var cid by remember { mutableStateOf(strava.clientId) }
    var secret by remember { mutableStateOf(strava.clientSecret) }
    var conn by remember(refresh) { mutableStateOf(strava.connected) }
    var desc by remember { mutableStateOf(strava.description) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Lime, unfocusedBorderColor = Card2C,
        focusedTextColor = Ink, unfocusedTextColor = Ink, cursorColor = Lime,
        focusedLabelColor = Lime, unfocusedLabelColor = Mut
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(CardC.copy(alpha = 0.8f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("←", color = Ink, fontSize = 22.sp) }
            Spacer(Modifier.width(12.dp))
            GradText("Setup", 32.sp, colors = listOf(Lime, Purple), italic = true)
        }

        Glass {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔗", fontSize = 26.sp)
                Spacer(Modifier.width(10.dp))
                Text("Strava", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                if (conn) Pill("ON", Lime.copy(alpha = 0.14f), Lime) else Pill("OFF", Hot.copy(alpha = 0.16f), Hot)
            }
            Spacer(Modifier.height(8.dp))
            if (conn) {
                Text("Nyambung sebagai ${strava.athlete.ifBlank { "kamu" }} ✅", color = Lime, fontSize = 15.sp)
                Spacer(Modifier.height(12.dp))
                GhostButton("Putuskan Strava", color = Hot) { strava.disconnect(); conn = false }
            } else {
                Text(
                    "Isi dari strava.com/settings/api. Pastikan Authorization Callback Domain = localhost.",
                    color = Mut, fontSize = 14.sp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = cid, onValueChange = { cid = it.trim() },
                    label = { Text("Client ID") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = fieldColors, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = secret, onValueChange = { secret = it.trim() },
                    label = { Text("Client Secret") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                GlowButton("Hubungkan Strava 🔗", enabled = cid.isNotBlank() && secret.isNotBlank()) {
                    strava.clientId = cid
                    strava.clientSecret = secret
                    openInBrowser(ctx, strava.authUrl())
                }
            }
        }

        Glass {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("✍️", fontSize = 26.sp)
                Spacer(Modifier.width(10.dp))
                Text("Keterangan di Strava", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
            }
            Text("Teks ini muncul di bawah judul aktivitas tiap kali upload. Kosongkan kalau nggak mau ada keterangan.", color = Mut, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = desc, onValueChange = { desc = it },
                label = { Text("Keterangan") },
                colors = fieldColors, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Reset", Modifier.weight(1f), color = Mut) {
                    desc = Strava.DEFAULT_DESC
                    strava.description = desc
                    toast(ctx, "Keterangan dikembalikan ke awal")
                }
                GhostButton("Simpan ✅", Modifier.weight(1f), color = Lime) {
                    strava.description = desc.trim()
                    toast(ctx, "Keterangan disimpan")
                }
            }
        }

        Glass {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔋", fontSize = 26.sp)
                Spacer(Modifier.width(10.dp))
                Text("Biar GPS nggak dimatiin", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
            }
            Text(
                "Samsung suka matiin aplikasi pas layar mati. Izinin LariSync jalan tanpa batasan baterai.",
                color = Mut, fontSize = 14.sp
            )
            Spacer(Modifier.height(12.dp))
            GhostButton("Matikan optimasi baterai", color = Lime) {
                try {
                    ctx.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                    )
                } catch (e: Exception) {
                    ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }

        Glass {
            Text("Cara main 🎮", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(10.dp))
            listOf(
                "Tap GAS! di HP + start lari di jam",
                "Selesai: tahan STOP di HP + stop jam",
                "Di rumah: jam sync ke Mi Fitness → Strava",
                "Buka rekaman → Cari & gabung → hapus yang lama → Upload"
            ).forEachIndexed { i, txt ->
                Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    StepBadge(i + 1, false)
                    Spacer(Modifier.width(12.dp))
                    Text(txt, color = Ink, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}
