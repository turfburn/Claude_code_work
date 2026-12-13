package dev.skyplanner

import dev.skyplanner.astro.Night
import dev.skyplanner.astro.Observer
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs

/**
 * Cross-check against times shown by another planning app (Messier Pro, 2026-12-13) for
 * Middleton, WI (43.11 N, 89.55 W). Their elevation/refraction conventions are unknown,
 * so tolerance is 3 minutes.
 */
class CrossCheckTest {
    @Test fun middletonDec13() {
        val z = ZoneId.of("America/Chicago")
        val ev = Night.events(Observer(43.11, -89.55), LocalDate.of(2026, 12, 13), z)
        fun at(s: String) = LocalDateTime.parse(s).atZone(z).toInstant()
        val expected = listOf(
            Triple("sunset", ev.sunset, "2026-12-13T16:23"), Triple("civilDusk", ev.civilDusk, "2026-12-13T16:55"),
            Triple("nauticalDusk", ev.nauticalDusk, "2026-12-13T17:31"), Triple("astroDusk", ev.astroDusk, "2026-12-13T18:06"),
            Triple("astroDawn", ev.astroDawn, "2026-12-14T05:39"), Triple("sunrise", ev.sunrise, "2026-12-14T07:22"),
            Triple("moonset", ev.moonset, "2026-12-13T20:42"), Triple("moonrise", ev.moonrise, "2026-12-14T11:02"),
        )
        val failures = mutableListOf<String>()
        for ((name, got, exp) in expected) {
            val d = Duration.between(at(exp), got!!).toMinutes()
            println("$name: got ${got.atZone(z).toLocalTime().withNano(0)} vs ${exp.substring(11)} (diff ${d}m)")
            if (abs(d) > 3) failures += "$name off by $d min"
        }
        println("moon illumination ${"%.1f".format(ev.moonIllumination * 100)}% at local midnight")
        assertTrue(failures.joinToString(), failures.isEmpty())
    }
}
