package com.subhirikky.larisync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

class StravaException(msg: String) : Exception(msg)

data class StravaActivity(
    val id: Long,
    val name: String,
    val startEpochS: Long,
    val elapsedS: Int,
    val distM: Double,
    val hasHr: Boolean,
    val externalId: String
)

/**
 * Koneksi ke Strava API resmi.
 * Client ID & Secret diisi sendiri di menu Setup (tidak disimpan di kode, repo-nya publik).
 */
class Strava(ctx: Context) {

    companion object {
        const val REDIRECT = "larisync://localhost"
        const val DEFAULT_DESC = "via aplikasi lari buatan saya 🏃⚡"
        private const val API = "https://www.strava.com/api/v3"
        private const val TOKEN_URL = "https://www.strava.com/oauth/token"
        private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    }

    private val p = ctx.getSharedPreferences("strava", Context.MODE_PRIVATE)

    var clientId: String
        get() = p.getString("cid", "") ?: ""
        set(v) { p.edit().putString("cid", v.trim()).apply() }

    var clientSecret: String
        get() = p.getString("secret", "") ?: ""
        set(v) { p.edit().putString("secret", v.trim()).apply() }

    /** Keterangan yang ditulis di aktivitas Strava saat upload (bisa diubah di Setup). */
    var description: String
        get() = p.getString("desc", null) ?: DEFAULT_DESC
        set(v) { p.edit().putString("desc", v).apply() }

    val connected: Boolean get() = !(p.getString("refresh", null).isNullOrEmpty())
    val athlete: String get() = p.getString("athlete", "") ?: ""

    fun authUrl(): String =
        "https://www.strava.com/oauth/authorize?client_id=${enc(clientId)}" +
            "&redirect_uri=${enc(REDIRECT)}&response_type=code&approval_prompt=force" +
            "&scope=${enc("read,activity:read_all,activity:write")}"

    fun disconnect() {
        p.edit().remove("access").remove("refresh").remove("exp").remove("athlete").apply()
    }

    suspend fun exchange(code: String): Unit = withContext(Dispatchers.IO) {
        val o = postForm(
            TOKEN_URL,
            mapOf(
                "client_id" to clientId,
                "client_secret" to clientSecret,
                "code" to code,
                "grant_type" to "authorization_code"
            )
        )
        saveToken(o)
        val name = o.optJSONObject("athlete")?.optString("firstname", "") ?: ""
        p.edit().putString("athlete", name).apply()
    }

    /** Cari aktivitas lari di sekitar waktu rekaman HP. */
    suspend fun activitiesAround(startS: Long, endS: Long): List<StravaActivity> = withContext(Dispatchers.IO) {
        val arr = JSONArray(get("/athlete/activities?after=${startS - 4 * 3600}&before=${endS + 3600}&per_page=50"))
        val out = ArrayList<StravaActivity>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val type = o.optString("sport_type", "") + " " + o.optString("type", "")
            if (!type.contains("Run")) continue
            out.add(
                StravaActivity(
                    id = o.getLong("id"),
                    name = o.optString("name", "Lari"),
                    startEpochS = Instant.parse(o.getString("start_date")).epochSecond,
                    elapsedS = o.optInt("elapsed_time", 0),
                    distM = o.optDouble("distance", 0.0),
                    hasHr = o.optBoolean("has_heartrate", false),
                    externalId = o.optString("external_id", "")
                )
            )
        }
        out
    }

    /** Ambil data per detik (HR, cadence, rute) dari aktivitas jam. */
    suspend fun watchData(a: StravaActivity): WatchData = withContext(Dispatchers.IO) {
        val o = JSONObject(get("/activities/${a.id}/streams?keys=time,heartrate,cadence,latlng&key_by_type=true"))
        fun arr(k: String): JSONArray? = o.optJSONObject(k)?.optJSONArray("data")
        val time = arr("time") ?: throw StravaException("Aktivitas jam nggak punya data waktu.")
        val n = time.length()
        val t = DoubleArray(n) { time.getDouble(it) }
        val hr = arr("heartrate")?.let { h -> DoubleArray(n) { i -> if (i < h.length()) h.optDouble(i, Double.NaN) else Double.NaN } }
        val cad = arr("cadence")?.let { c -> DoubleArray(n) { i -> if (i < c.length()) c.optDouble(i, Double.NaN) else Double.NaN } }
        val ll = ArrayList<Pair<Double, Double>>()
        arr("latlng")?.let { l ->
            for (i in 0 until l.length()) {
                val pt = l.optJSONArray(i) ?: continue
                ll.add(pt.getDouble(0) to pt.getDouble(1))
            }
        }
        WatchData(a.startEpochS.toDouble(), t, hr, cad, ll)
    }

    /** Upload file TCX, tunggu sampai Strava selesai memproses, kembalikan ID aktivitas baru. */
    suspend fun upload(tcx: String, name: String, desc: String, externalId: String): Long = withContext(Dispatchers.IO) {
        val boundary = "----LariSync${System.currentTimeMillis()}"
        val c = URL("$API/uploads").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.setRequestProperty("Authorization", "Bearer ${token()}")
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        val out = ByteArrayOutputStream()
        fun field(k: String, v: String) {
            out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n".toByteArray())
        }
        field("data_type", "tcx")
        field("name", name)
        field("description", desc)
        field("external_id", externalId)
        out.write(
            ("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$externalId\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n").toByteArray()
        )
        out.write(tcx.toByteArray())
        out.write("\r\n--$boundary--\r\n".toByteArray())
        c.outputStream.use { it.write(out.toByteArray()) }

        var st = JSONObject(read(c))
        val uploadId = st.getLong("id")
        var result = 0L
        for (attempt in 0 until 45) {
            val err = st.optString("error", "")
            if (err.isNotEmpty() && err != "null") {
                throw StravaException(
                    if (err.contains("duplicate", ignoreCase = true))
                        "Strava nolak karena masih ada aktivitas lain di jam yang sama. Hapus dulu aktivitas Mi Fitness-nya, terus upload lagi."
                    else err
                )
            }
            val aid = st.optLong("activity_id", 0L)
            if (aid > 0) { result = aid; break }
            delay(2000)
            st = JSONObject(get("/uploads/$uploadId"))
        }
        if (result == 0L) throw StravaException("Upload masih diproses Strava. Cek aplikasi Strava sebentar lagi ya.")
        result
    }

    // ---------- internal ----------

    private fun saveToken(o: JSONObject) {
        p.edit()
            .putString("access", o.getString("access_token"))
            .putString("refresh", o.getString("refresh_token"))
            .putLong("exp", o.getLong("expires_at"))
            .apply()
    }

    private fun token(): String {
        val exp = p.getLong("exp", 0L)
        val now = System.currentTimeMillis() / 1000
        if (now < exp - 120) return p.getString("access", "") ?: ""
        val refresh = p.getString("refresh", null) ?: throw StravaException("Belum login Strava. Buka Setup dulu.")
        val o = postForm(
            TOKEN_URL,
            mapOf(
                "client_id" to clientId,
                "client_secret" to clientSecret,
                "grant_type" to "refresh_token",
                "refresh_token" to refresh
            )
        )
        saveToken(o)
        return o.getString("access_token")
    }

    private fun read(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            val msg = when (code) {
                401 -> "Akses Strava ditolak (401). Coba putuskan & hubungkan ulang di Setup."
                429 -> "Kebanyakan request ke Strava. Tunggu 15 menit ya."
                else -> "Strava error $code: ${body.take(200)}"
            }
            throw StravaException(msg)
        }
        return body
    }

    private fun postForm(url: String, form: Map<String, String>): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 20_000
        c.readTimeout = 30_000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        val body = form.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        c.outputStream.use { it.write(body.toByteArray()) }
        return JSONObject(read(c))
    }

    private fun get(path: String): String {
        val c = URL("$API$path").openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 30_000
        c.setRequestProperty("Authorization", "Bearer ${token()}")
        return read(c)
    }
}
