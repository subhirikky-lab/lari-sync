package com.subhirikky.larisync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Status rekaman yang ditampilkan di layar saat lari. */
data class RecState(
    val recording: Boolean = false,
    val runId: String? = null,
    val startMs: Long = 0L,
    val distM: Double = 0.0,
    val points: Int = 0,
    val acc: Float? = null,
    val lastFixMs: Long = 0L,
    val recentSpeed: Double = 0.0,
    val movingMs: Long = 0L,
    val state: Int = ST_DIAM
)

/**
 * Foreground service: merekam GPS HP tiap detik, tetap jalan walau layar mati.
 * Jarak di layar hanya perkiraan live; angka final dihitung ulang saat sinkron.
 */
class RunRecorderService : Service() {

    companion object {
        const val ACTION_START = "com.subhirikky.larisync.START"
        const val ACTION_STOP = "com.subhirikky.larisync.STOP"
        private const val CHANNEL = "larisync_rec"
        private const val NOTIF_ID = 42

        private val _state = MutableStateFlow(RecState())
        val state: StateFlow<RecState> = _state

        fun start(ctx: Context) {
            val i = Intent(ctx, RunRecorderService::class.java).setAction(ACTION_START)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, RunRecorderService::class.java).setAction(ACTION_STOP))
        }
    }

    private var store: RunStore? = null
    private var lm: LocationManager? = null
    private var wake: PowerManager.WakeLock? = null
    private var last: Location? = null
    private val recent = ArrayDeque<Pair<Long, Double>>()
    private var lastT = 0L
    private var curState = ST_DIAM
    private var pendState = ST_DIAM
    private var pendCount = 0

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onFix(location)
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> begin()
            ACTION_STOP -> end()
            else -> if (!_state.value.recording) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        if (_state.value.recording) return
        startFg()
        val s = RunStore(this)
        store = s
        val now = System.currentTimeMillis()
        val id = s.newRunId(now)
        s.begin(id, now)
        last = null
        recent.clear()
        lastT = 0L
        curState = ST_DIAM
        pendState = ST_DIAM
        pendCount = 0
        _state.value = RecState(recording = true, runId = id, startMs = now)

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LariSync:rec").apply {
            acquire(6L * 60 * 60 * 1000)
        }
        val m = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm = m
        try {
            m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
        } catch (e: SecurityException) {
            end()
        }
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Rekam lari", NotificationManager.IMPORTANCE_LOW)
        )
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("LariSync lagi ngerekam 🏃")
            .setContentText("GPS aktif — gas terus!")
            .setSmallIcon(R.drawable.ic_stat)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun onFix(loc: Location) {
        val s = _state.value
        val id = s.runId ?: return
        val st = store ?: return
        val t = if (loc.time > 0) loc.time else System.currentTimeMillis()
        val dop = if (loc.hasSpeed()) loc.speed else Float.NaN
        val p = GpsPoint(
            t, loc.latitude, loc.longitude,
            if (loc.hasAltitude()) loc.altitude else Double.NaN,
            if (loc.hasAccuracy()) loc.accuracy else 99f,
            dop
        )
        st.append(id, p)

        // jarak live: abaikan getaran GPS saat diam (kecepatan Doppler < 0,4 m/s)
        var dist = s.distM
        val prev = last
        if (p.acc <= 25f) {
            if (prev != null) {
                val d = prev.distanceTo(loc).toDouble()
                val dt = (loc.time - prev.time) / 1000.0
                val still = !dop.isNaN() && dop < 0.4f
                if (dt > 0 && d / dt < 8.0 && !still) dist += d
            }
            last = loc
        }

        // kecepatan 10 detik terakhir
        recent.addLast(t to dist)
        while (recent.size > 1 && t - recent.first().first > 10_000) recent.removeFirst()
        val sp = if (recent.size > 1) {
            val dtS = ((t - recent.first().first) / 1000.0).coerceAtLeast(1.0)
            (dist - recent.first().second) / dtS
        } else 0.0

        // status Lari / Jalan / Diam, ganti status kalau stabil 3 detik
        val v = if (!dop.isNaN()) 0.6 * dop + 0.4 * sp else sp
        val raw = classifyState(v, Double.NaN)
        if (raw == pendState) pendCount++ else { pendState = raw; pendCount = 1 }
        if (pendCount >= 3) curState = pendState

        var moving = s.movingMs
        if (lastT > 0 && curState != ST_DIAM) moving += (t - lastT).coerceIn(0L, 10_000L)
        lastT = t

        _state.value = s.copy(
            distM = dist,
            points = s.points + 1,
            acc = p.acc,
            lastFixMs = System.currentTimeMillis(),
            recentSpeed = sp,
            movingMs = moving,
            state = curState
        )
    }

    private fun end() {
        lm?.removeUpdates(listener)
        val s = _state.value
        val id = s.runId
        if (id != null) store?.finish(id, System.currentTimeMillis(), s.distM, s.movingMs / 1000.0)
        wake?.let { if (it.isHeld) it.release() }
        wake = null
        _state.value = RecState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        lm?.removeUpdates(listener)
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
