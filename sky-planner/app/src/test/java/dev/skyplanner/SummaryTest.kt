package dev.skyplanner

import dev.skyplanner.astro.Night
import dev.skyplanner.astro.Observer
import dev.skyplanner.data.Agreement
import dev.skyplanner.data.Forecasts
import dev.skyplanner.data.HourForecast
import dev.skyplanner.data.Summary
import dev.skyplanner.data.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class SummaryTest {
    private val z = ZoneId.of("America/Chicago")
    private val obs = Observer(43.11, -89.55)
    private val night = Night.events(obs, LocalDate.of(2026, 12, 13), z)
    private fun res(n: String) = javaClass.getResource("/$n")!!.readText()

    /** Hours 18:00..05:00 local with the given per-model clouds (GFS, ECMWF, ICON, GEM). */
    private fun hours(models: (Int) -> List<Int?>): List<HourForecast> {
        val start = LocalDate.of(2026, 12, 13).atTime(18, 0).atZone(z).toInstant()
        return (0 until 12).map { i ->
            HourForecast(start.plus(Duration.ofHours(i.toLong())), 50, 0, 0, 0, -3.0, -10.0, 70, 8.0, 15.0, 0,
                5, 2, 1, -30.0, -10.0, 0.2, models(i))
        }
    }

    @Test fun allModelsClearIsGo() {
        val s = Summary.build(night, hours { listOf(0, 5, 10, 0) }, z, true)
        assertEquals(Verdict.GO, s.verdict)
        assertTrue(s.headline, s.headline.startsWith("Go: clear 6 pm"))
    }

    @Test fun tonightsRealSplitIsMaybeNotGo() {
        // Middleton 13 Dec 18:00-20:00 from the live multi-model query: GFS/GEM clear, ECMWF 72-78%, ICON 8-55%.
        val real = listOf(listOf(0, 72, 20, 0), listOf(0, 73, 8, 0), listOf(2, 78, 55, 0), listOf(92, 80, 18, 0))
        val s = Summary.build(night, hours { real.getOrElse(it) { listOf(100, 100, 100, 100) } }, z, true)
        assertEquals(Verdict.MAYBE, s.verdict)
        assertTrue(s.headline, s.headline.contains("of 4 models"))
    }

    @Test fun clearThenOvercastSaysCloudingOver() {
        val s = Summary.build(night, hours { if (it < 3) listOf(0, 0, 5, 0) else listOf(100, 95, 100, 90) }, z, true)
        assertEquals(Verdict.GO, s.verdict)
        assertTrue(s.headline, s.headline.contains("6 pm–9 pm"))
        assertTrue(s.lines.toString(), s.lines.contains("Clouding over after 9 pm."))
    }

    @Test fun overcastIsPoor() {
        val s = Summary.build(night, hours { listOf(100, 100, 95, 90) }, z, false)
        assertEquals(Verdict.POOR, s.verdict)
    }

    @Test fun agreementLevels() {
        val h = hours { listOf(0, 72, 20, 0) }.first()
        assertEquals(Agreement.DISAGREE, h.agreement)
        assertEquals(23, h.cloud) // mean of models, not the 50 default blend
        assertEquals(3, h.clearModelCount)
    }

    @Test fun parsesLiveModelSample() {
        val m = Forecasts.parseModels(res("openmeteo_models_sample.json"))
        assertEquals(72, m.size)
        assertTrue(m.values.all { it.size == 4 })
        val b = Forecasts.build(res("openmeteo_sample.json"), null, null, Observer(40.0, -90.0), Instant.now(), res("openmeteo_models_sample.json"))
        assertTrue(b.hours.all { it.modelCount >= 2 })
    }
}
