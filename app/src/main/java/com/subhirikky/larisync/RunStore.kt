package com.subhirikky.larisync

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Satu titik GPS dari HP. t = epoch milidetik (UTC). */
data class GpsPoint(
    val t: Long,
    val lat: Double,
    val lon: Double,
    val alt: Double,
    val acc: Float,
    val spd: Float = Float.NaN   // kecepatan Doppler dari chip GPS (m/s), NaN kalau tidak ada
)

/** Ringkasan satu rekaman lari. */
data class RunMeta(
    val id: String,
    val start: Long,
    val end: Long,
    val distM: Double,
    val stravaId: Long,
    val matchId: Long,
    val matchName: String,
    val movingS: Double = 0.0
)

/**
 * Penyimpanan lokal sederhana di folder files/runs:
 *  - <id>.csv  : titik GPS (ditulis tiap detik, aman kalau aplikasi mati mendadak)
 *  - <id>.json : ringkasan
 *  - <id>.tcx  : hasil gabungan siap upload
 */
class RunStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "runs").apply { mkdirs() }

    private fun csv(id: String) = File(dir, "$id.csv")
    private fun meta(id: String) = File(dir, "$id.json")
    private fun tcxFile(id: String) = File(dir, "$id.tcx")

    fun newRunId(start: Long): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(start))

    fun begin(id: String, start: Long) {
        csv(id).writeText("")
        writeMeta(RunMeta(id, start, 0L, 0.0, 0L, 0L, ""))
    }

    fun append(id: String, p: GpsPoint) {
        csv(id).appendText("${p.t},${p.lat},${p.lon},${p.alt},${p.acc},${p.spd}\n")
    }

    fun finish(id: String, end: Long, distM: Double, movingS: Double) {
        val m = get(id) ?: return
        writeMeta(m.copy(end = end, distM = distM, movingS = movingS))
    }

    fun setMatch(id: String, actId: Long, name: String) {
        val m = get(id) ?: return
        writeMeta(m.copy(matchId = actId, matchName = name))
    }

    fun setStrava(id: String, stravaId: Long) {
        val m = get(id) ?: return
        writeMeta(m.copy(stravaId = stravaId))
    }

    fun saveTcx(id: String, text: String) = tcxFile(id).writeText(text)

    fun files(id: String): List<File> = listOf(csv(id), tcxFile(id), meta(id)).filter { it.exists() }

    fun tcx(id: String): String? = tcxFile(id).takeIf { it.exists() }?.readText()

    fun points(id: String): List<GpsPoint> {
        val f = csv(id)
        if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { line ->
            val a = line.split(',')
            if (a.size < 5) null else try {
                GpsPoint(
                    a[0].toLong(), a[1].toDouble(), a[2].toDouble(), a[3].toDouble(), a[4].toFloat(),
                    if (a.size >= 6) a[5].toFloat() else Float.NaN
                )
            } catch (e: NumberFormatException) {
                null
            }
        }
    }

    fun list(): List<RunMeta> =
        (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
            .mapNotNull { get(it.nameWithoutExtension) }
            .sortedByDescending { it.start }

    fun delete(id: String) {
        csv(id).delete(); meta(id).delete(); tcxFile(id).delete()
    }

    fun get(id: String): RunMeta? = try {
        val o = JSONObject(meta(id).readText())
        RunMeta(
            o.getString("id"),
            o.getLong("start"),
            o.optLong("end", 0L),
            o.optDouble("dist", 0.0),
            o.optLong("strava", 0L),
            o.optLong("match", 0L),
            o.optString("matchName", ""),
            o.optDouble("moving", 0.0)
        )
    } catch (e: Exception) {
        null
    }

    private fun writeMeta(m: RunMeta) {
        meta(m.id).writeText(
            JSONObject()
                .put("id", m.id)
                .put("start", m.start)
                .put("end", m.end)
                .put("dist", m.distM)
                .put("strava", m.stravaId)
                .put("match", m.matchId)
                .put("matchName", m.matchName)
                .put("moving", m.movingS)
                .toString()
        )
    }
}
