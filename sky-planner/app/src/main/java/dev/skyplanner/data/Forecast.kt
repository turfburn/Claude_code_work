package dev.skyplanner.data

import dev.skyplanner.astro.Astro
import dev.skyplanner.astro.Observer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** One forecast hour, Open-Meteo hourly data merged with the nearest 7Timer ASTRO 3-hour point. */
data class HourForecast(
    val time: Instant,
    val cloudTotal: Int?, val cloudLow: Int?, val cloudMid: Int?, val cloudHigh: Int?,
    val tempC: Double?, val dewPointC: Double?, val humidity: Int?,
    val windKmh: Double?, val gustKmh: Double?, val precipProb: Int?,
    /** 7Timer indices: seeing 1 (<0.5") .. 8 (>2.5"); transparency 1 (<0.3 mag/airmass) .. 8 (>1); cloud 1..9. */
    val seeing: Int?, val transparency: Int?, val cloud7Timer: Int?,
    val sunAlt: Double, val moonAlt: Double, val moonIllum: Double,
) {
    val dewSpread: Double? get() = if (tempC != null && dewPointC != null) tempC - dewPointC else null
    val dewRisk: Boolean get() = (dewSpread ?: 99.0) < 2.5
    val score: Int get() = Scoring.score(this)
}

data class ForecastBundle(
    val hours: List<HourForecast>,
    val zone: ZoneId,
    val fetchedAt: Instant,
    val openMeteoRaw: String,
    val sevenTimerRaw: String?,
    val sevenTimerError: String?,
)

/** Raw Open-Meteo row before astro fields are attached. */
data class OmHour(
    val time: Instant, val cloudTotal: Int?, val low: Int?, val mid: Int?, val high: Int?,
    val tempC: Double?, val dewC: Double?, val rh: Int?, val wind: Double?, val gust: Double?, val pop: Int?,
)

data class StPoint(val time: Instant, val cloud: Int?, val seeing: Int?, val transparency: Int?)

object Forecasts {
    private const val OM_VARS = "cloud_cover,cloud_cover_low,cloud_cover_mid,cloud_cover_high,temperature_2m," +
        "dew_point_2m,relative_humidity_2m,wind_speed_10m,wind_gusts_10m,precipitation_probability"

    fun openMeteoUrl(lat: Double, lon: Double) =
        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&hourly=%s&forecast_days=3&timezone=auto"
            .format(Locale.US, lat, lon, OM_VARS)

    fun sevenTimerUrl(lat: Double, lon: Double) =
        "https://www.7timer.info/bin/astro.php?lon=%.3f&lat=%.3f&ac=0&unit=metric&output=json&tzshift=0"
            .format(Locale.US, lon, lat)

    /** Returns parsed rows and the location's time zone as reported by Open-Meteo. */
    fun parseOpenMeteo(json: String): Pair<List<OmHour>, ZoneId> {
        val root = Json.parseToJsonElement(json).jsonObject
        root["error"]?.let { if (it.jsonPrimitive.contentOrNull == "true") error("Open-Meteo: ${root["reason"]}") }
        val offset = ZoneOffset.ofTotalSeconds(root.int("utc_offset_seconds") ?: 0)
        val zone = runCatching { ZoneId.of(root.str("timezone")!!) }.getOrDefault(offset)
        val h = root["hourly"]!!.jsonObject
        val times = h["time"]!!.jsonArray.map { LocalDateTime.parse(it.jsonPrimitive.content).toInstant(offset) }
        fun ints(k: String) = h[k]?.jsonArray?.map { it.jsonPrimitive.doubleOrNull?.toInt() }
        fun dbls(k: String) = h[k]?.jsonArray?.map { it.jsonPrimitive.doubleOrNull }
        val cc = ints("cloud_cover"); val lo = ints("cloud_cover_low"); val mi = ints("cloud_cover_mid")
        val hi = ints("cloud_cover_high"); val t = dbls("temperature_2m"); val td = dbls("dew_point_2m")
        val rh = ints("relative_humidity_2m"); val ws = dbls("wind_speed_10m"); val wg = dbls("wind_gusts_10m")
        val pp = ints("precipitation_probability")
        val rows = times.indices.map { i ->
            OmHour(times[i], cc?.getOrNull(i), lo?.getOrNull(i), mi?.getOrNull(i), hi?.getOrNull(i), t?.getOrNull(i),
                td?.getOrNull(i), rh?.getOrNull(i), ws?.getOrNull(i), wg?.getOrNull(i), pp?.getOrNull(i))
        }
        return rows to zone
    }

    fun parseSevenTimer(json: String): List<StPoint> {
        val root = Json.parseToJsonElement(json).jsonObject
        val init = LocalDateTime.parse(root.str("init")!!, DateTimeFormatter.ofPattern("yyyyMMddHH")).toInstant(ZoneOffset.UTC)
        return (root["dataseries"] as JsonArray).map { e ->
            val o = e.jsonObject
            fun idx(k: String) = o.int(k)?.takeIf { it != -9999 }
            StPoint(init.plus(Duration.ofHours((o.int("timepoint") ?: 0).toLong())), idx("cloudcover"), idx("seeing"), idx("transparency"))
        }
    }

    fun merge(om: List<OmHour>, st: List<StPoint>, obs: Observer): List<HourForecast> = om.map { r ->
        val near = st.minByOrNull { abs(Duration.between(it.time, r.time).toMinutes()) }
            ?.takeIf { abs(Duration.between(it.time, r.time).toMinutes()) <= 90 }
        val jd = Astro.julianDay(r.time)
        HourForecast(
            r.time, r.cloudTotal, r.low, r.mid, r.high, r.tempC, r.dewC, r.rh, r.wind, r.gust, r.pop,
            near?.seeing, near?.transparency, near?.cloud,
            Astro.sunAltDeg(obs, jd), Astro.moonAltDeg(obs, jd), Astro.moonIllumination(jd),
        )
    }

    /** Builds a bundle from raw JSON (fresh or cached). 7Timer is optional: it is down fairly often. */
    fun build(omRaw: String, stRaw: String?, stError: String?, obs: Observer, fetchedAt: Instant): ForecastBundle {
        val (om, zone) = parseOpenMeteo(omRaw)
        val st = stRaw?.let { runCatching { parseSevenTimer(it) }.getOrNull() } ?: emptyList()
        val err = stError ?: if (stRaw != null && st.isEmpty()) "7Timer response unreadable" else null
        return ForecastBundle(merge(om, st, obs), zone, fetchedAt, omRaw, stRaw, err)
    }

    /** Blocking fetch; call off the main thread. Throws if Open-Meteo fails, tolerates 7Timer failure. */
    fun fetch(obs: Observer): ForecastBundle {
        val om = httpGet(openMeteoUrl(obs.latDeg, obs.lonDeg))
        var stErr: String? = null
        val st = try { httpGet(sevenTimerUrl(obs.latDeg, obs.lonDeg), timeoutMs = 20_000) } catch (e: Exception) {
            stErr = "7Timer unavailable (${e.message})"; null
        }
        return build(om, st, stErr, obs, Instant.now())
    }

    fun httpGet(url: String, timeoutMs: Int = 15_000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", "SkyPlanner/0.1 (Android)")
        try {
            val code = c.responseCode
            if (code !in 200..299) error("HTTP $code from ${URL(url).host}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.int(k: String) = this[k]?.jsonPrimitive?.intOrNull
}

/**
 * Heuristic 0-100 "worth setting up" score. Weights are a judgment call, not a published model:
 * cloud dominates; darkness and moon next; 7Timer transparency/seeing and wind trim the result.
 */
object Scoring {
    fun darkness(sunAlt: Double): Double = when {
        sunAlt <= -18 -> 1.0
        sunAlt <= -12 -> 0.6 + 0.4 * (-12 - sunAlt) / 6.0
        sunAlt <= -6 -> 0.2 * (-6 - sunAlt) / 6.0
        else -> 0.0
    }

    fun moonFactor(moonAlt: Double, illum: Double): Double {
        if (moonAlt <= 0) return 1.0
        return 1.0 - 0.6 * illum * sqrt(sin(Math.toRadians(moonAlt)).coerceAtLeast(0.0))
    }

    fun score(h: HourForecast): Int {
        val cloud = (h.cloudTotal ?: h.cloud7Timer?.let { (it - 1) * 12 } ?: 100).coerceIn(0, 100)
        val clear = 1.0 - cloud / 100.0
        val trans = h.transparency?.let { 1.0 - (it - 1) / 7.0 * 0.45 } ?: 0.85
        val seeing = h.seeing?.let { 1.0 - (it - 1) / 7.0 * 0.25 } ?: 0.9
        val wind = max(h.windKmh ?: 0.0, (h.gustKmh ?: 0.0) * 0.6)
        val windF = when { wind > 35 -> 0.6; wind > 25 -> 0.8; else -> 1.0 }
        val s = clear * clear * darkness(h.sunAlt) * moonFactor(h.moonAlt, h.moonIllum) * trans * seeing * windF
        return (s * 100).toInt().coerceIn(0, 100)
    }
}
