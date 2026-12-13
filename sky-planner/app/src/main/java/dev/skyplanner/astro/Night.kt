package dev.skyplanner.astro

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Sun/Moon events for the night that starts on [date] (local noon -> next local noon).
 * Any field is null when the crossing does not happen in that window (e.g. no astronomical
 * darkness near midsummer at high latitude).
 */
data class NightEvents(
    val windowStart: Instant,
    val windowEnd: Instant,
    val sunset: Instant?, val sunrise: Instant?,
    val civilDusk: Instant?, val civilDawn: Instant?,
    val nauticalDusk: Instant?, val nauticalDawn: Instant?,
    val astroDusk: Instant?, val astroDawn: Instant?,
    val moonrise: Instant?, val moonset: Instant?,
    val moonIllumination: Double, val moonWaxing: Boolean,
) {
    /** Best available "dark" window: astronomical, else nautical, else civil. */
    val darkStart: Instant? get() = astroDusk ?: nauticalDusk ?: civilDusk
    val darkEnd: Instant? get() = astroDawn ?: nauticalDawn ?: civilDawn
    val darkness: String get() = when {
        astroDusk != null && astroDawn != null -> "astronomical"
        nauticalDusk != null && nauticalDawn != null -> "nautical only"
        civilDusk != null && civilDawn != null -> "civil only"
        else -> "none"
    }
}

object Night {
    private const val STEP_MIN = 5L

    fun events(obs: Observer, date: LocalDate, zone: ZoneId): NightEvents {
        val start = date.atTime(LocalTime.NOON).atZone(zone).toInstant()
        val end = date.plusDays(1).atTime(LocalTime.NOON).atZone(zone).toInstant()
        val sunAlt: (Instant) -> Double = { Astro.sunAltDeg(obs, Astro.julianDay(it)) }
        val moonAlt: (Instant) -> Double = { Astro.moonAltDeg(obs, Astro.julianDay(it)) }

        fun pair(f: (Instant) -> Double, threshold: Double): Pair<Instant?, Instant?> {
            val down = crossings(f, threshold, start, end, falling = true).firstOrNull()
            val up = crossings(f, threshold, start, end, falling = false).lastOrNull()
            return down to up
        }
        val (ss, sr) = pair(sunAlt, -0.833)
        val (cd, cw) = pair(sunAlt, -6.0)
        val (nd, nw) = pair(sunAlt, -12.0)
        val (ad, aw) = pair(sunAlt, -18.0)
        val mr = crossings(moonAlt, -0.833, start, end, falling = false).firstOrNull()
        val ms = crossings(moonAlt, -0.833, start, end, falling = true).firstOrNull()
        val mid = Astro.julianDay(start.plus(Duration.ofHours(12)))
        return NightEvents(start, end, ss, sr, cd, cw, nd, nw, ad, aw, mr, ms,
            Astro.moonIllumination(mid), Astro.moonWaxing(mid))
    }

    /** All times in [start, end] where f crosses threshold in the given direction, refined by bisection. */
    fun crossings(f: (Instant) -> Double, threshold: Double, start: Instant, end: Instant, falling: Boolean): List<Instant> {
        val out = mutableListOf<Instant>()
        var t0 = start
        var v0 = f(t0) - threshold
        while (t0.isBefore(end)) {
            val t1 = t0.plus(Duration.ofMinutes(STEP_MIN))
            val v1 = f(t1) - threshold
            val hit = if (falling) v0 > 0 && v1 <= 0 else v0 < 0 && v1 >= 0
            if (hit) {
                var lo = t0
                var hi = t1
                repeat(12) {
                    val m = lo.plusMillis(Duration.between(lo, hi).toMillis() / 2)
                    val vm = f(m) - threshold
                    if ((vm > 0) == falling) lo = m else hi = m
                }
                out += hi
            }
            t0 = t1
            v0 = v1
        }
        return out
    }
}
