package com.subhirikky.larisync

import java.time.Instant
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Data per detik dari aktivitas jam (Mi Fitness → Strava). time = detik sejak start. */
class WatchData(
    val startEpochS: Double,
    val time: DoubleArray,
    val hr: DoubleArray?,
    val cad: DoubleArray?,
    val latlng: List<Pair<Double, Double>>
)

data class Split(
    val distM: Double,
    val movingS: Double,
    val pace: Double,     // detik per km
    val hr: Double,
    val hrMax: Double,
    val spm: Double,      // langkah per menit
    val stride: Double,   // meter per langkah
    val steps: Double,
    val partial: Boolean
)

class MergeResult(
    val t: DoubleArray,
    val lat: DoubleArray,
    val lon: DoubleArray,
    val alt: DoubleArray,
    val dist: DoubleArray,
    val speed: DoubleArray,
    val hr: DoubleArray,
    val cadRpm: DoubleArray,
    val x: DoubleArray,
    val y: DoubleArray,
    val watchXY: List<Pair<Double, Double>>,
    val total: Split,
    val elapsedS: Double,
    val splits: List<Split>,
    val spikes: Int,
    val startDiffS: Double,
    val hrCover: Double,
    val hasHr: Boolean,
    val hasCad: Boolean,
    val maxSpeed: Double,
    val state: IntArray,
    val runS: Double,
    val walkS: Double,
    val idleS: Double,
    val distMode: Int,
    val smoothDistM: Double,   // GPS HP dibersihkan + dihaluskan
    val rawCleanDistM: Double, // GPS HP dibersihkan (titik loncat dibuang), tanpa perataan
    val rawFullDistM: Double,  // GPS HP mentah, seluruh rekaman (sama seperti angka live)
    val watchDistM: Double,    // jarak versi jam (aktivitas Mi Fitness di Strava)
    val trimStartS: Double,    // rekaman HP yang dibuang di awal
    val trimEndS: Double       // rekaman HP yang dibuang di akhir
)

// ---------- sumber jarak ----------
const val DIST_SMOOTH = 0
const val DIST_RAW = 1
const val DIST_WATCH = 2

private const val R_E = 6371008.8
private const val DEG = PI / 180
private const val VMAX = 1000.0 / 150    // pace tercepat wajar 2:30/km

// ---------- status gerak ----------
const val ST_DIAM = 0
const val ST_JALAN = 1
const val ST_LARI = 2

/**
 * Tentukan status dari kecepatan (m/s) + cadence jam (langkah/menit, NaN kalau tidak ada).
 *  - Diam : < 0,6 m/s (lebih lambat dari ~28 menit/km)
 *  - Lari : >= 1,9 m/s (lebih cepat dari ~8:45/km), atau cadence >= 135 spm dan >= 1,3 m/s
 *  - Jalan: sisanya; cadence < 125 spm dan < 2,6 m/s tetap dianggap jalan cepat
 */
fun classifyState(v: Double, spm: Double): Int {
    if (v.isNaN() || v < 0.6) return ST_DIAM
    if (!spm.isNaN()) {
        if (spm >= 135 && v >= 1.3) return ST_LARI
        if (spm < 125 && v < 2.6) return ST_JALAN
    }
    return if (v >= 1.9) ST_LARI else ST_JALAN
}

/** Buang status yang cuma sebentar (< minLen detik) supaya tidak kedip-kedip. */
private fun smoothStates(s: IntArray, minLen: Int) {
    val n = s.size
    val starts = ArrayList<Int>()
    val vals = ArrayList<Int>()
    var i = 0
    while (i < n) {
        var j = i
        while (j < n && s[j] == s[i]) j++
        starts.add(i); vals.add(s[i]); i = j
    }
    for (k in vals.indices) {
        val st = starts[k]
        val en = if (k + 1 < starts.size) starts[k + 1] else n
        if (en - st < minLen) {
            val repl = if (k > 0) vals[k - 1] else if (k + 1 < vals.size) vals[k + 1] else vals[k]
            for (x in st until en) s[x] = repl
            vals[k] = repl
        }
    }
}

/** Deret waktu dengan interpolasi linear, abaikan celah yang terlalu panjang. */
private class Series(tIn: DoubleArray, vIn: DoubleArray) {
    val t: DoubleArray
    val v: DoubleArray

    init {
        val idx = tIn.indices.filter { !tIn[it].isNaN() && !vIn[it].isNaN() }
        t = DoubleArray(idx.size) { tIn[idx[it]] }
        v = DoubleArray(idx.size) { vIn[idx[it]] }
    }

    val isEmpty: Boolean get() = t.isEmpty()

    fun at(tt: Double, maxGap: Double): Double {
        val n = t.size
        if (n == 0) return Double.NaN
        if (tt <= t[0]) return if (t[0] - tt <= maxGap / 2) v[0] else Double.NaN
        if (tt >= t[n - 1]) return if (tt - t[n - 1] <= maxGap / 2) v[n - 1] else Double.NaN
        var lo = 0
        var hi = n - 1
        while (hi - lo > 1) {
            val m = (lo + hi) ushr 1
            if (t[m] <= tt) lo = m else hi = m
        }
        val gap = t[hi] - t[lo]
        if (gap > maxGap) {
            val dl = tt - t[lo]
            val dh = t[hi] - tt
            if (min(dl, dh) > maxGap / 2) return Double.NaN
            return if (dl <= dh) v[lo] else v[hi]
        }
        val f = if (gap > 0) (tt - t[lo]) / gap else 0.0
        return v[lo] + f * (v[hi] - v[lo])
    }
}

private class Acc {
    var dist = 0.0
    var mt = 0.0
    var hrS = 0.0
    var hrT = 0.0
    var hrMax = 0.0
    var cadS = 0.0
    var cadT = 0.0
    var steps = 0.0

    fun toSplit(partial: Boolean) = Split(
        distM = dist,
        movingS = mt,
        pace = if (dist > 0) mt / (dist / 1000) else Double.NaN,
        hr = if (hrT > 0) hrS / hrT else Double.NaN,
        hrMax = if (hrMax > 0) hrMax else Double.NaN,
        spm = if (cadT > 0) cadS / cadT else Double.NaN,
        stride = if (steps > 0) dist / steps else Double.NaN,
        steps = steps,
        partial = partial
    )
}

private fun fillNaN(a: DoubleArray) {
    var last = Double.NaN
    for (i in a.indices) { if (!a[i].isNaN()) last = a[i] else a[i] = last }
    var next = Double.NaN
    for (i in a.indices.reversed()) { if (!a[i].isNaN()) next = a[i] else a[i] = next }
}

private fun kalman(t: DoubleArray, xs: DoubleArray, ys: DoubleArray, order: IntProgression, q: Double, acc: Double): Pair<DoubleArray, DoubleArray> {
    val ox = DoubleArray(t.size)
    val oy = DoubleArray(t.size)
    var x = 0.0
    var y = 0.0
    var v = -1.0
    var lt = 0.0
    for (i in order) {
        if (v < 0) {
            x = xs[i]; y = ys[i]; v = acc * acc; lt = t[i]
        } else {
            val dt = abs(t[i] - lt)
            if (dt > 0) { v += dt * q * q; lt = t[i] }
            val k = v / (v + acc * acc)
            x += k * (xs[i] - x)
            y += k * (ys[i] - y)
            v *= (1 - k)
        }
        ox[i] = x; oy[i] = y
    }
    return ox to oy
}

/**
 * Gabungkan GPS HP (rute, jarak, pace) dengan data jam (HR, cadence) berdasarkan waktu.
 * Hanya bagian yang terekam oleh kedua alat yang dipakai.
 */
fun merge(phone: List<GpsPoint>, w: WatchData, mode: Int = DIST_SMOOTH, watchDistM: Double = 0.0): MergeResult {
    val pts = phone
        .filter { !it.lat.isNaN() && !it.lon.isNaN() && !(it.lat == 0.0 && it.lon == 0.0) }
        .sortedBy { it.t }
    if (pts.size < 10) throw IllegalStateException("Rekaman GPS di HP terlalu sedikit.")
    if (w.time.size < 10) throw IllegalStateException("Data jam di Strava terlalu sedikit.")

    val pt = DoubleArray(pts.size) { pts[it].t / 1000.0 }
    val wt = DoubleArray(w.time.size) { w.startEpochS + w.time[it] }
    val ps = pt.first()
    val pe = pt.last()
    val ws = wt.first()
    val we = wt.last()
    if (min(pe, we) - max(ps, ws) < 60) throw IllegalStateException("Waktu rekaman HP & jam nggak ketemu. Pastikan dua-duanya dari lari yang sama.")
    // Selisih start/stop kecil (<= 2 menit, mis. telat pencet start di jam) -> rekaman HP tetap dipakai utuh.
    // Selisih besar (mis. lupa stop HP) -> dipotong ke waktu jam.
    val t0 = ceil(if (abs(ps - ws) <= 120) ps else max(ps, ws))
    val t1 = floor(if (abs(pe - we) <= 120) pe else min(pe, we))

    // jarak GPS mentah seluruh rekaman (cara hitung sama dengan angka live)
    var rawFull = 0.0
    run {
        var prev: GpsPoint? = null
        for (q in pts) {
            if (q.acc > 25f) continue
            val pp = prev
            if (pp != null) {
                val c = cos(pp.lat * DEG)
                val d = hypot((q.lon - pp.lon) * DEG * R_E * c, (q.lat - pp.lat) * DEG * R_E)
                val dt = (q.t - pp.t) / 1000.0
                val still = !q.spd.isNaN() && q.spd < 0.4f
                if (dt > 0 && d / dt < 8.0 && !still) rawFull += d
            }
            prev = q
        }
    }

    val sLat = Series(pt, DoubleArray(pts.size) { pts[it].lat })
    val sLon = Series(pt, DoubleArray(pts.size) { pts[it].lon })
    val sAlt = Series(pt, DoubleArray(pts.size) { pts[it].alt })
    val sDop = Series(pt, DoubleArray(pts.size) { pts[it].spd.toDouble() })
    val hrIn = w.hr
    val cadIn = w.cad
    val sHr = if (hrIn != null) Series(wt, DoubleArray(hrIn.size) { i -> if (hrIn[i] > 20 && hrIn[i] < 250) hrIn[i] else Double.NaN }) else null
    val sCad = if (cadIn != null) Series(wt, DoubleArray(cadIn.size) { i -> if (cadIn[i] > 0) cadIn[i] else Double.NaN }) else null

    val n = (t1 - t0).toInt() + 1
    val t = DoubleArray(n) { t0 + it }
    val lat = DoubleArray(n) { sLat.at(t[it], 60.0) }
    val lon = DoubleArray(n) { sLon.at(t[it], 60.0) }
    val alt = DoubleArray(n) { if (sAlt.isEmpty) Double.NaN else sAlt.at(t[it], 60.0) }
    val hr = DoubleArray(n) {
        val v = sHr?.at(t[it], 30.0) ?: Double.NaN
        if (v.isNaN()) v else v.roundToInt().toDouble()
    }
    val cadRaw = DoubleArray(n) { sCad?.at(t[it], 30.0) ?: Double.NaN }
    fillNaN(lat)
    fillNaN(lon)
    if (lat[0].isNaN()) throw IllegalStateException("GPS HP kosong di rentang waktu lari.")

    // koordinat lokal (meter)
    val lat0 = lat[0]
    val lon0 = lon[0]
    val cosL = cos(lat0 * DEG)
    val rx = DoubleArray(n) { (lon[it] - lon0) * DEG * R_E * cosL }
    val ry = DoubleArray(n) { (lat[it] - lat0) * DEG * R_E }

    // 1) buang titik loncat
    var spikes = 0
    val good = BooleanArray(n)
    var s = 0
    while (s < min(n - 3, 20)) {
        var ok = 0
        for (j in 1..3) {
            val b = s + j
            val v = (hypot(rx[b] - rx[s], ry[b] - ry[s]) - 10) / max(1.0, t[b] - t[s])
            if (v <= VMAX) ok++
        }
        if (ok >= 2) break
        spikes++
        s++
    }
    var lg = s
    good[lg] = true
    var run = 0
    for (i in s + 1 until n) {
        val dt = max(1.0, t[i] - t[lg])
        val v = (hypot(rx[i] - rx[lg], ry[i] - ry[lg]) - 10) / dt
        if (v > VMAX && run < 8) {
            run++; spikes++
        } else {
            good[i] = true; lg = i; run = 0
        }
    }
    val prev = IntArray(n)
    val next = IntArray(n)
    var pg = -1
    for (i in 0 until n) { if (good[i]) pg = i; prev[i] = pg }
    var ng = -1
    for (i in n - 1 downTo 0) { if (good[i]) ng = i; next[i] = ng }
    val ix = DoubleArray(n)
    val iy = DoubleArray(n)
    for (i in 0 until n) {
        if (good[i]) { ix[i] = rx[i]; iy[i] = ry[i]; continue }
        val a = prev[i]
        val b = next[i]
        when {
            a < 0 -> { ix[i] = rx[b]; iy[i] = ry[b] }
            b < 0 -> { ix[i] = rx[a]; iy[i] = ry[a] }
            else -> {
                val f = (t[i] - t[a]) / max(1e-9, t[b] - t[a])
                ix[i] = rx[a] + f * (rx[b] - rx[a])
                iy[i] = ry[a] + f * (ry[b] - ry[a])
            }
        }
    }

    // 2) haluskan (Kalman maju + mundur)
    val (fx, fy) = kalman(t, ix, iy, 0 until n, 3.0, 5.0)
    val (bx, by) = kalman(t, ix, iy, n - 1 downTo 0, 3.0, 5.0)
    val x = DoubleArray(n) { (fx[it] + bx[it]) / 2 }
    val y = DoubleArray(n) { (fy[it] + by[it]) / 2 }

    // 3) jarak, abaikan getaran < 1 m
    fun cumDist(xs: DoubleArray, ys: DoubleArray): DoubleArray {
        val out = DoubleArray(n)
        var cum = 0.0
        var ax = xs[0]
        var ay = ys[0]
        for (i in 1 until n) {
            val d = hypot(xs[i] - ax, ys[i] - ay)
            if (d >= 1.0 || i == n - 1) { cum += d; ax = xs[i]; ay = ys[i] }
            out[i] = cum
        }
        return out
    }
    val distSmooth = cumDist(x, y)
    val distRaw = cumDist(ix, iy)
    val dist = when (mode) {
        DIST_RAW -> distRaw.copyOf()
        DIST_WATCH -> {
            val base = distSmooth.copyOf()
            val f = if (watchDistM > 0 && base[n - 1] > 0) watchDistM / base[n - 1] else 1.0
            for (i in 0 until n) base[i] *= f
            base
        }
        else -> distSmooth.copyOf()
    }
    val outLat = DoubleArray(n) { lat0 + y[it] / (R_E * DEG) }
    val outLon = DoubleArray(n) { lon0 + x[it] / (R_E * DEG * cosL) }

    // 4) kecepatan dari jarak (jendela 10 detik)
    val speed = DoubleArray(n) {
        val k = max(0, it - 5)
        val j = min(n - 1, it + 5)
        if (j > k) (dist[j] - dist[k]) / (t[j] - t[k]) else 0.0
    }

    // 5) cadence: Strava menyimpan per kaki (rpm); tampilan = langkah/menit
    val cadVals = cadRaw.filter { !it.isNaN() && it > 0 }.sorted()
    val med = if (cadVals.isEmpty()) 0.0 else cadVals[cadVals.size / 2]
    val half = med < 120
    val spm = DoubleArray(n) { if (cadRaw[it].isNaN()) Double.NaN else if (half) cadRaw[it] * 2 else cadRaw[it] }
    val cadRpm = DoubleArray(n) { if (spm[it].isNaN()) Double.NaN else spm[it] / 2 }

    // 6) status Lari / Jalan / Diam: pakai kecepatan Doppler GPS kalau ada (lebih stabil), + cadence jam
    val dop = DoubleArray(n) { if (sDop.isEmpty) Double.NaN else sDop.at(t[it], 5.0) }
    val vState = DoubleArray(n) { i ->
        var sum = 0.0
        var cnt = 0
        for (j in max(0, i - 2)..min(n - 1, i + 2)) if (!dop[j].isNaN()) { sum += dop[j]; cnt++ }
        if (cnt >= 3) sum / cnt else speed[i]
    }
    val state = IntArray(n) { classifyState(vState[it], spm[it]) }
    smoothStates(state, 6)
    val moving = BooleanArray(n) { it > 0 && state[it] != ST_DIAM }
    var runS = 0.0
    var walkS = 0.0
    var idleS = 0.0
    for (i in 1 until n) {
        val dt = t[i] - t[i - 1]
        when (state[i]) {
            ST_LARI -> runS += dt
            ST_JALAN -> walkS += dt
            else -> idleS += dt
        }
    }

    fun add(c: Acc, i: Int, dd: Double, tt: Double) {
        c.dist += dd
        if (!moving[i]) return
        c.mt += tt
        if (!hr[i].isNaN()) { c.hrS += hr[i] * tt; c.hrT += tt; c.hrMax = max(c.hrMax, hr[i]) }
        if (!spm[i].isNaN()) { c.cadS += spm[i] * tt; c.cadT += tt; c.steps += spm[i] / 60 * tt }
    }

    val splitLen = 1000.0
    val splits = ArrayList<Split>()
    val tot = Acc()
    var cur = Acc()
    for (i in 1 until n) {
        val dt = t[i] - t[i - 1]
        if (dt <= 0) continue
        var rd = max(0.0, dist[i] - dist[i - 1])
        var rt = dt
        add(tot, i, rd, dt)
        while (rd > 0 && cur.dist + rd >= splitLen) {
            val need = splitLen - cur.dist
            val tt = rt * (need / rd)
            add(cur, i, need, tt)
            splits.add(cur.toSplit(false))
            cur = Acc()
            rd -= need
            rt -= tt
        }
        add(cur, i, rd, rt)
    }
    if (cur.dist >= 20) splits.add(cur.toSplit(true))

    val watchXY = w.latlng.map { (la, lo) -> ((lo - lon0) * DEG * R_E * cosL) to ((la - lat0) * DEG * R_E) }
    val hrCount = hr.count { !it.isNaN() }

    return MergeResult(
        t = t, lat = outLat, lon = outLon, alt = alt, dist = dist, speed = speed,
        hr = hr, cadRpm = cadRpm, x = x, y = y, watchXY = watchXY,
        total = tot.toSplit(false), elapsedS = t1 - t0, splits = splits,
        spikes = spikes, startDiffS = ws - ps, hrCover = hrCount.toDouble() / n,
        hasHr = hrCount > 0, hasCad = spm.any { !it.isNaN() },
        maxSpeed = speed.maxOrNull() ?: 0.0,
        state = state, runS = runS, walkS = walkS, idleS = idleS,
        distMode = mode, smoothDistM = distSmooth[n - 1], rawCleanDistM = distRaw[n - 1],
        rawFullDistM = rawFull, watchDistM = watchDistM,
        trimStartS = t0 - ps, trimEndS = pe - t1
    )
}

/** Tulis hasil gabungan sebagai TCX (dibaca Strava: rute, jarak, HR, cadence). */
fun buildTcx(r: MergeResult): String {
    val us = Locale.US
    fun iso(s: Double): String = Instant.ofEpochSecond(s.roundToLong()).toString()
    fun f(v: Double, d: Int): String = String.format(us, "%.${d}f", v)
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
    sb.append("<TrainingCenterDatabase xmlns=\"http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2\" ")
    sb.append("xmlns:ns3=\"http://www.garmin.com/xmlschemas/ActivityExtension/v2\">\n")
    sb.append("<Activities><Activity Sport=\"Running\"><Id>").append(iso(r.t[0])).append("</Id>\n")
    sb.append("<Lap StartTime=\"").append(iso(r.t[0])).append("\">")
    sb.append("<TotalTimeSeconds>").append(f(r.elapsedS, 0)).append("</TotalTimeSeconds>")
    sb.append("<DistanceMeters>").append(f(r.dist.last(), 2)).append("</DistanceMeters>")
    sb.append("<MaximumSpeed>").append(f(r.maxSpeed, 3)).append("</MaximumSpeed>")
    sb.append("<Calories>0</Calories>")
    if (!r.total.hr.isNaN()) sb.append("<AverageHeartRateBpm><Value>").append(r.total.hr.roundToInt()).append("</Value></AverageHeartRateBpm>")
    if (!r.total.hrMax.isNaN()) sb.append("<MaximumHeartRateBpm><Value>").append(r.total.hrMax.roundToInt()).append("</Value></MaximumHeartRateBpm>")
    sb.append("<Intensity>Active</Intensity><TriggerMethod>Manual</TriggerMethod><Track>\n")
    for (i in r.t.indices) {
        sb.append("<Trackpoint><Time>").append(iso(r.t[i])).append("</Time>")
        sb.append("<Position><LatitudeDegrees>").append(f(r.lat[i], 7)).append("</LatitudeDegrees>")
        sb.append("<LongitudeDegrees>").append(f(r.lon[i], 7)).append("</LongitudeDegrees></Position>")
        if (!r.alt[i].isNaN()) sb.append("<AltitudeMeters>").append(f(r.alt[i], 1)).append("</AltitudeMeters>")
        sb.append("<DistanceMeters>").append(f(r.dist[i], 2)).append("</DistanceMeters>")
        if (!r.hr[i].isNaN()) sb.append("<HeartRateBpm><Value>").append(r.hr[i].roundToInt()).append("</Value></HeartRateBpm>")
        val rpm = if (r.cadRpm[i].isNaN()) -1 else min(254, r.cadRpm[i].roundToInt())
        if (rpm >= 0) sb.append("<Cadence>").append(rpm).append("</Cadence>")
        sb.append("<Extensions><ns3:TPX><ns3:Speed>").append(f(r.speed[i], 3)).append("</ns3:Speed>")
        if (rpm >= 0) sb.append("<ns3:RunCadence>").append(rpm).append("</ns3:RunCadence>")
        sb.append("</ns3:TPX></Extensions></Trackpoint>\n")
    }
    sb.append("</Track></Lap></Activity></Activities>\n</TrainingCenterDatabase>\n")
    return sb.toString()
}
