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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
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
        Box(
            Modifier
                .fillMaxSize()
                .background(Bg)
                .statusBarsPadding()
        ) {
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

// ======================================================================
// HOME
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
    val acc = gps.acc
    val fresh = now - gps.fixAt < 5000
    val ready = granted && acc != null && acc <= 15f && fresh

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LariSync", color = Ink, fontSize = 38.sp, fontWeight = FontWeight.Black)
                Text("GPS dari HP, HR dari jam. No drama ⚡", color = Mut, fontSize = 14.sp)
            }
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(CardC)
                    .clickable(onClick = onSetup),
                contentAlignment = Alignment.Center
            ) { Text("⚙️", fontSize = 22.sp) }
        }

        if (!strava.connected) {
            Box(Modifier.clickable(onClick = onSetup)) {
                Pill("Strava belum nyambung → tap buat setup", Pink.copy(alpha = 0.18f), Pink)
            }
        } else {
            Pill("Strava: ${strava.athlete.ifBlank { "nyambung" }} ✅", Lime.copy(alpha = 0.14f), Lime)
        }

        Panel {
            if (!granted) {
                Text("Izinin lokasi dulu ya 📍", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text("Biar HP bisa jadi antena GPS pas lari.", color = Mut, fontSize = 14.sp)
                Spacer(Modifier.height(14.dp))
                GlowButton("Kasih izin lokasi") {
                    val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                    launcher.launch(perms.toTypedArray())
                }
            } else {
                val title = when {
                    ready -> "GPS siap, gas! ✅"
                    acc != null && fresh -> "GPS hampir siap… 🛰️"
                    else -> "Nyari sinyal GPS… 🛰️"
                }
                Text(title, color = if (ready) Lime else Ink, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Text(
                    "Satelit dipakai ${gps.used}/${gps.sats} · akurasi " + (if (acc != null && fresh) "±${acc.roundToInt()} m" else "–"),
                    color = Mut, fontSize = 14.sp
                )
                if (!ready) Text("Tips: berdiri di tempat terbuka 30–60 detik.", color = Mut, fontSize = 13.sp)
                Spacer(Modifier.height(18.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(170.dp)
                            .clip(CircleShape)
                            .background(
                                if (ready) Brush.linearGradient(listOf(Lime, Purple))
                                else Brush.linearGradient(listOf(Card2C, Card2C))
                            )
                            .clickable(enabled = ready, onClick = onStart),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (ready) "GAS!\n🏃" else "Tunggu\nGPS",
                            color = if (ready) Bg else Mut,
                            fontSize = 28.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Jangan lupa start lari di jam juga ⌚",
                    color = Mut, fontSize = 13.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                )
                if (!ready) {
                    TextButton(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                        Text("Mulai aja tanpa nunggu", color = Mut)
                    }
                }
            }
        }

        Text("Riwayat lari", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
        if (runs.isEmpty()) {
            Text("Belum ada rekaman. Lari dulu yuk 🔥", color = Mut)
        }
        runs.forEach { r ->
            val date = SimpleDateFormat("EEE, d MMM · HH.mm", ID).format(Date(r.start))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardC)
                    .clickable { onOpen(r.id) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(date, color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("±" + fmtKm(r.distM) + " (GPS live)", color = Mut, fontSize = 13.sp)
                }
                if (r.stravaId > 0) Pill("Di Strava ✅", Lime.copy(alpha = 0.14f), Lime)
                else Pill("Siap sync", Purple.copy(alpha = 0.2f), Purple)
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

// ======================================================================
// REKAM
// ======================================================================

@Composable
fun RecordingScreen(rec: RecState, onStop: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(500); now = System.currentTimeMillis() } }
    var confirm by remember { mutableStateOf(false) }
    val elapsed = (now - rec.startMs) / 1000.0
    val pace = if (rec.recentSpeed > 0.5) 1000.0 / rec.recentSpeed else Double.NaN
    val gpsOk = now - rec.lastFixMs < 5000
    val acc = rec.acc

    Column(
        Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill("● LIVE", Hot.copy(alpha = 0.18f), Hot)
            Spacer(Modifier.width(10.dp))
            Pill(
                if (gpsOk && acc != null) "GPS ±${acc.roundToInt()} m" else "GPS ilang sebentar…",
                if (gpsOk) Lime.copy(alpha = 0.14f) else Pink.copy(alpha = 0.18f),
                if (gpsOk) Lime else Pink
            )
        }
        Spacer(Modifier.height(10.dp))
        Text("Waktu", color = Mut, fontSize = 14.sp)
        Text(fmtDur(elapsed), color = Ink, fontSize = 72.sp, fontWeight = FontWeight.Black)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Jarak (kasar)", fmtKm(rec.distM), Modifier.weight(1f), Lime)
            StatTile("Pace sekarang", fmtPace(pace) + " /km", Modifier.weight(1f), Ink)
        }
        Text(
            "Angka di sini cuma perkiraan live. Hasil final (plus HR & cadence dari jam) dihitung pas sinkron.",
            color = Mut, fontSize = 13.sp
        )
        Spacer(Modifier.weight(1f))
        GlowButton("STOP", colors = listOf(Hot, Pink), textColor = Ink) { confirm = true }
        Spacer(Modifier.height(10.dp))
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Udahan larinya?") },
            text = { Text("Jangan lupa stop lari di jam juga ya ⌚") },
            confirmButton = { TextButton(onClick = { confirm = false; onStop() }) { Text("Udah, stop", color = Hot) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Belum, lanjut") } },
            containerColor = CardC
        )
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
    var match by remember { mutableStateOf<StravaActivity?>(null) }
    var result by remember { mutableStateOf<MergeResult?>(null) }
    var askDelete by remember { mutableStateOf(false) }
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
                match = best
                say("Ketemu: \"${best.name}\". Lagi digabung… ⚙️")
                val wd = strava.watchData(best)
                if (wd.hr == null) throw IllegalStateException("Aktivitas \"${best.name}\" nggak punya data HR.")
                val r = withContext(Dispatchers.Default) { merge(pts, wd) }
                val tcx = withContext(Dispatchers.Default) { buildTcx(r) }
                withContext(Dispatchers.IO) {
                    store.saveTcx(id, tcx)
                    store.setMatch(id, best.id, best.name)
                }
                result = r
                meta = store.get(id)
                say("Sip, data udah nyatu! Cek hasilnya di bawah 👇")
            } catch (e: Exception) {
                say(e.message ?: "Ada error", true)
            } finally {
                busy = false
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
                val desc = "GPS: HP Android · HR & cadence: Redmi Watch 5 Lite · via LariSync ⚡"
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
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(CardC)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("←", color = Ink, fontSize = 22.sp) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Sinkron lari", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Black)
                if (m != null) Text(SimpleDateFormat("EEEE, d MMM yyyy · HH.mm", ID).format(Date(m.start)), color = Mut, fontSize = 13.sp)
            }
        }

        if (m == null) {
            Text("Rekaman nggak ketemu.", color = Hot)
            return@Column
        }

        if (!strava.connected) {
            Panel {
                Text("Hubungin Strava dulu 🔗", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text("Biar data HR & cadence jam bisa diambil.", color = Mut, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                GlowButton("Buka Setup", onClick = onSetup)
            }
        }

        if (status.isNotEmpty()) {
            Text(status, color = if (isError) Hot else Lime, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        // Langkah 1
        Panel {
            Text("1 · Ambil data jam", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
            Text("Pastikan jam udah sync ke Mi Fitness (iPhone) dan muncul di Strava.", color = Mut, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            GlowButton(
                if (busy) "Bentar ya…" else if (result != null) "Gabung ulang 🔁" else "Cari & gabung 🔍",
                enabled = !busy && strava.connected
            ) { findAndMerge() }
        }

        val r = result
        if (r != null) {
            Panel {
                Text("Hasil gabungan", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                val diff = r.startDiffS.roundToInt()
                Text(
                    when {
                        abs(diff) < 2 -> "Start jam & HP barengan 👌"
                        diff > 0 -> "Jam di-start $diff detik setelah HP (udah disesuaikan)"
                        else -> "Jam di-start ${-diff} detik sebelum HP (udah disesuaikan)"
                    },
                    color = Mut, fontSize = 13.sp
                )
                if (r.hasHr && r.hrCover < 0.8) Text("⚠ HR cuma ada di ${(r.hrCover * 100).roundToInt()}% waktu lari", color = Pink, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                RouteMap(r)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Text("━ GPS HP (dipakai)", color = Lime, fontSize = 12.sp)
                    Text("━ GPS jam", color = Mut, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                val t = r.total
                StatGrid(
                    listOf(
                        Triple("Jarak", fmtKm(r.dist.last()), Lime),
                        Triple("Pace rata-rata", fmtPace(t.pace) + " /km", Ink),
                        Triple("Waktu gerak", fmtDur(t.movingS), Ink),
                        Triple("Waktu total", fmtDur(r.elapsedS), Ink),
                        Triple("HR rata-rata", f0(t.hr) + " bpm", Hot),
                        Triple("HR maks", f0(t.hrMax) + " bpm", Hot),
                        Triple("Cadence", f0(t.spm) + " spm", Purple),
                        Triple("Stride", if (t.stride.isNaN()) "–" else String.format(ID, "%.2f m", t.stride), Purple),
                        Triple("Langkah", f0(t.steps), Ink),
                        Triple("Titik GPS loncat dibuang", r.spikes.toString(), Mut)
                    )
                )
                Spacer(Modifier.height(16.dp))
                Text("Split per km", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(6.dp))
                SplitTable(r.splits)
            }
        } else if (savedTcx != null && m.matchId > 0) {
            Panel {
                Text("Data gabungan tersimpan ✅", color = Lime, fontSize = 16.sp, fontWeight = FontWeight.Black)
                Text("Dari aktivitas \"${m.matchName}\". Tinggal lanjut ke langkah 2 & 3.", color = Mut, fontSize = 14.sp)
            }
        }

        val canUpload = savedTcx != null || result != null
        if (canUpload && m.matchId > 0) {
            Panel {
                Text("2 · Hapus aktivitas Mi Fitness", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text(
                    "Strava nggak ngizinin 2 aktivitas di jam yang sama. Buka aktivitas lamanya → ⋯ → Delete, terus balik ke sini.",
                    color = Mut, fontSize = 14.sp
                )
                Spacer(Modifier.height(12.dp))
                GhostButton("Buka \"${m.matchName}\" di Strava 🗑️") {
                    openUrl(ctx, "https://www.strava.com/activities/${m.matchId}")
                }
            }
            Panel {
                Text("3 · Upload hasil gabungan", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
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

        Spacer(Modifier.height(6.dp))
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
            .height(260.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Card2C)
    ) {
        var x0 = Double.MAX_VALUE
        var x1 = -Double.MAX_VALUE
        var y0 = Double.MAX_VALUE
        var y1 = -Double.MAX_VALUE
        for (i in r.x.indices) {
            x0 = min(x0, r.x[i]); x1 = max(x1, r.x[i]); y0 = min(y0, r.y[i]); y1 = max(y1, r.y[i])
        }
        val pad = 20f
        val w = size.width
        val h = size.height
        val sc = min((w - 2 * pad) / max(1.0, x1 - x0), (h - 2 * pad) / max(1.0, y1 - y0)).toFloat()
        val ox = (w - ((x1 - x0) * sc).toFloat()) / 2
        val oy = (h - ((y1 - y0) * sc).toFloat()) / 2
        fun px(x: Double) = ox + ((x - x0) * sc).toFloat()
        fun py(y: Double) = h - oy - ((y - y0) * sc).toFloat()

        if (r.watchXY.size > 1) {
            val wp = Path()
            r.watchXY.forEachIndexed { i, (wx, wy) ->
                if (i == 0) wp.moveTo(px(wx), py(wy)) else wp.lineTo(px(wx), py(wy))
            }
            drawPath(wp, Mut.copy(alpha = 0.6f), style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val p = Path()
        for (i in r.x.indices) {
            if (i == 0) p.moveTo(px(r.x[i]), py(r.y[i])) else p.lineTo(px(r.x[i]), py(r.y[i]))
        }
        drawPath(p, Lime, style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Mint, 12f, Offset(px(r.x.first()), py(r.y.first())))
        drawCircle(Pink, 12f, Offset(px(r.x.last()), py(r.y.last())))
    }
}

@Composable
fun SplitTable(splits: List<Split>) {
    val best = splits.filter { !it.partial }.minOfOrNull { it.pace }
    val heads = listOf("Km", "Pace", "HR", "Cad", "Stride")
    val weights = listOf(0.8f, 1.2f, 1f, 1f, 1.1f)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        heads.forEachIndexed { i, h ->
            Text(h, color = Mut, fontSize = 12.sp, modifier = Modifier.weight(weights[i]), textAlign = if (i == 0) TextAlign.Start else TextAlign.End)
        }
    }
    splits.forEachIndexed { idx, s ->
        val fast = best != null && s.pace == best
        val cells = listOf(
            if (s.partial) String.format(ID, "%.2f", s.distM / 1000) else "${idx + 1}",
            fmtPace(s.pace),
            f0(s.hr),
            f0(s.spm),
            if (s.stride.isNaN()) "–" else String.format(ID, "%.2f", s.stride)
        )
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (fast) Lime.copy(alpha = 0.1f) else Color.Transparent)
                .padding(vertical = 8.dp, horizontal = 2.dp)
        ) {
            cells.forEachIndexed { i, c ->
                Text(
                    c,
                    color = if (fast && i == 1) Lime else Ink,
                    fontSize = 15.sp,
                    fontWeight = if (i == 1) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.weight(weights[i]),
                    textAlign = if (i == 0) TextAlign.Start else TextAlign.End
                )
            }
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
    val connected = remember(refresh) { strava.connected }
    var conn by remember(refresh) { mutableStateOf(connected) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Lime, unfocusedBorderColor = Card2C,
        focusedTextColor = Ink, unfocusedTextColor = Ink, cursorColor = Lime,
        focusedLabelColor = Lime, unfocusedLabelColor = Mut
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(CardC)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("←", color = Ink, fontSize = 22.sp) }
            Spacer(Modifier.width(12.dp))
            Text("Setup", color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Black)
        }

        Panel {
            Text("Strava", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
            if (conn) {
                Text("Nyambung sebagai ${strava.athlete.ifBlank { "kamu" }} ✅", color = Lime, fontSize = 15.sp)
                Spacer(Modifier.height(12.dp))
                GhostButton("Putuskan Strava", color = Hot) { strava.disconnect(); conn = false }
            } else {
                Text("Isi dari strava.com/settings/api. Pastikan Authorization Callback Domain = localhost.", color = Mut, fontSize = 14.sp)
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

        Panel {
            Text("Biar GPS nggak dimatiin 🔋", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Text(
                "Samsung suka matiin aplikasi pas layar mati. Izinkan LariSync jalan tanpa batasan baterai.",
                color = Mut, fontSize = 14.sp
            )
            Spacer(Modifier.height(12.dp))
            GhostButton("Matikan optimasi baterai") {
                try {
                    ctx.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                    )
                } catch (e: Exception) {
                    ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }

        Panel {
            Text("Cara kerja", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Text(
                "1. Start di HP (GPS) + start lari di jam\n" +
                    "2. Selesai: stop dua-duanya\n" +
                    "3. Di rumah: jam sync ke Mi Fitness → Strava\n" +
                    "4. Buka rekaman di LariSync → Cari & gabung → hapus aktivitas lama → Upload",
                color = Mut, fontSize = 14.sp, lineHeight = 22.sp
            )
        }
        Spacer(Modifier.height(30.dp))
    }
}
