package dev.skyplanner.data

import dev.skyplanner.astro.NightEvents
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

enum class Verdict(val label: String) { GO("Go"), MAYBE("Maybe"), POOR("Poor"), NO_DATA("No forecast") }

data class NightSummary(val verdict: Verdict, val headline: String, val lines: List<String>)

/**
 * Turns a night's hourly forecast into a verdict and a few plain sentences.
 * "Good hour" = score >= 50. GO needs a run of >= 2 good hours where, in every hour,
 * at least 3 of the models (or all, if fewer answered) show <= 30% cloud.
 */
object Summary {
    private val H = DateTimeFormatter.ofPattern("h a", Locale.US)
    private val HM = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private fun hr(t: Instant, z: ZoneId) = H.format(t.atZone(z)).lowercase()
    private fun hm(t: Instant, z: ZoneId) = HM.format(t.atZone(z)).lowercase()

    fun build(night: NightEvents, all: List<HourForecast>, zone: ZoneId, imperial: Boolean): NightSummary {
        val ds = night.darkStart
        val de = night.darkEnd
        if (ds == null || de == null) return NightSummary(Verdict.POOR, "No real darkness tonight", emptyList())
        // An hourly row covers [t, t+1h); include rows that overlap the dark window.
        val dark = all.filter { it.time.plus(Duration.ofHours(1)).isAfter(ds) && it.time.isBefore(de) }
        if (dark.isEmpty()) return NightSummary(Verdict.NO_DATA, "Forecast doesn't reach this night yet", emptyList())

        val run = bestRun(dark)
        val lines = mutableListOf<String>()
        val verdict: Verdict
        val headline: String
        if (run == null) {
            verdict = Verdict.POOR
            val avg = dark.mapNotNull { it.cloud }.average().takeIf { !it.isNaN() }?.roundToInt()
            val someModelClear = dark.any { it.modelCount >= 2 && it.clearModelCount >= 1 }
            headline = "Poor: cloudy through the dark hours" + (avg?.let { " (avg $it%)" } ?: "")
            if (someModelClear) lines += "At least one model shows breaks. Worth a look outside if you're ready to go anyway."
        } else {
            val start = run.first().time
            val end = run.last().time.plus(Duration.ofHours(1))
            val agreeAll = run.all { it.modelCount < 2 || it.clearModelCount >= minOf(3, it.modelCount) }
            val minClear = run.filter { it.modelCount >= 2 }.minOfOrNull { it.clearModelCount }
            val models = run.maxOf { it.modelCount }
            val span = "${hr(maxOf(start, ds), zone)}–${hr(minOf(end, de), zone)}"
            verdict = if (run.size >= 2 && agreeAll) Verdict.GO else Verdict.MAYBE
            headline = when {
                models < 2 -> "${verdict.label}: clear $span (single model, confidence unknown)"
                verdict == Verdict.GO -> "Go: clear $span, models agree"
                else -> "Maybe: clear $span per ${minClear ?: 0} of $models models"
            }
            val after = dark.firstOrNull { !it.time.isBefore(end) }
            if (after != null && (after.cloud ?: 0) >= 50) lines += "Clouding over after ${hr(end, zone)}."
            val before = dark.filter { it.time.isBefore(start) }
            if (before.isNotEmpty() && before.all { (it.cloud ?: 0) >= 50 }) lines += "Cloudy until ${hr(start, zone)}."
        }

        // Moon
        val moonUp = dark.filter { it.moonAlt > 0 }
        val illumPct = (night.moonIllumination * 100).roundToInt()
        lines += when {
            moonUp.isEmpty() -> "Moon down all night ($illumPct%)."
            night.moonset != null && night.moonset.isAfter(ds) && night.moonset.isBefore(de) ->
                "Moon ($illumPct%) sets ${hm(night.moonset, zone)}" + if (illumPct > 50) ": galaxies after that." else "."
            night.moonrise != null && night.moonrise.isAfter(ds) && night.moonrise.isBefore(de) ->
                "Moon ($illumPct%) rises ${hm(night.moonrise, zone)}" + if (illumPct > 50) ": do galaxies first." else "."
            illumPct > 50 -> "Bright Moon ($illumPct%) up all night: favor clusters, planetary nebulae, doubles."
            else -> "Moon ($illumPct%) up most of the night."
        }

        val focus = run ?: dark
        median(focus.mapNotNull { it.seeing })?.let { s ->
            lines += when (seeingWord(s)) {
                "Excellent", "Good" -> "Seeing ${seeingWord(s).lowercase()} (${seeingArcsec(s)}): good for planets, Moon and close doubles."
                "OK" -> "Seeing OK (${seeingArcsec(s)}): fine for deep sky, soft at high power."
                else -> "Seeing poor (${seeingArcsec(s)}): keep magnification low."
            }
        }
        median(focus.mapNotNull { it.transparency })?.let { t ->
            lines += when (transparencyWord(t)) {
                "Good" -> "Transparency good: faint galaxies will hold contrast."
                "OK" -> "Transparency OK."
                else -> "Hazy (transparency poor): stick to bright targets."
            }
        }
        when {
            focus.any { it.dewLevel == DewLevel.LIKELY } -> lines += "Dew likely: use a dew shield or heater."
            focus.any { it.dewLevel == DewLevel.POSSIBLE } -> lines += "Dew possible later on."
        }
        focus.mapNotNull { it.gustKmh }.maxOrNull()?.takeIf { it > 35 }?.let {
            lines += "Gusty: up to ${if (imperial) "${(it / 1.609).roundToInt()} mph" else "${it.roundToInt()} km/h"}."
        }
        focus.mapNotNull { it.tempC }.minOrNull()?.let {
            lines += "Low around ${if (imperial) "${(it * 9 / 5 + 32).roundToInt()} °F" else "${it.roundToInt()} °C"}."
        }
        return NightSummary(verdict, headline, lines)
    }

    /** Longest consecutive run of hours with score >= 50 (ties: earliest). */
    fun bestRun(h: List<HourForecast>): List<HourForecast>? {
        var best: List<HourForecast>? = null
        var cur = mutableListOf<HourForecast>()
        for (x in h + null) {
            if (x != null && x.score >= 50) cur.add(x) else {
                if (cur.isNotEmpty() && cur.size > (best?.size ?: 0)) best = cur
                cur = mutableListOf()
            }
        }
        return best
    }

    private fun median(v: List<Int>): Int? = if (v.isEmpty()) null else v.sorted()[v.size / 2]
}
