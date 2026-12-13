package dev.skyplanner

import dev.skyplanner.astro.Observer
import dev.skyplanner.data.Catalog
import dev.skyplanner.data.Forecasts
import dev.skyplanner.data.HourForecast
import dev.skyplanner.data.Scoring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/** Parsers run against real responses captured from the live APIs on 2026-12-13 (lat 40, lon -90). */
class ForecastTest {
    private fun res(n: String) = javaClass.getResource("/$n")!!.readText()

    @Test fun parsesOpenMeteo() {
        val (rows, zone) = Forecasts.parseOpenMeteo(res("openmeteo_sample.json"))
        assertEquals("America/Chicago", zone.id)
        assertEquals(72, rows.size)
        assertEquals(Instant.parse("2026-12-13T06:00:00Z"), rows[0].time) // 00:00 local, UTC-6
        assertTrue(rows.all { it.cloudTotal != null && it.low != null && it.mid != null && it.high != null })
    }

    @Test fun parsesSevenTimer() {
        val pts = Forecasts.parseSevenTimer(res("7timer_sample.json"))
        assertEquals(24, pts.size)
        assertEquals(Instant.parse("2026-12-13T15:00:00Z"), pts[0].time) // init 2026121312 + 3h
        assertTrue(pts.all { (it.seeing ?: 0) in 1..8 && (it.transparency ?: 0) in 1..8 })
    }

    @Test fun mergeAttachesSevenTimerWithin90Min() {
        val b = Forecasts.build(res("openmeteo_sample.json"), res("7timer_sample.json"), null, Observer(40.0, -90.0), Instant.now())
        val withSt = b.hours.filter { it.seeing != null }
        assertTrue("expected most hours inside 7Timer's 72h range to merge", withSt.size >= 50)
        assertTrue(b.hours.first().seeing == null) // 06Z is 9h before 7Timer's first point
    }

    @Test fun sevenTimerFailureIsTolerated() {
        val b = Forecasts.build(res("openmeteo_sample.json"), null, "timeout", Observer(40.0, -90.0), Instant.now())
        assertEquals(72, b.hours.size)
        assertNotNull(b.sevenTimerError)
    }

    private fun hour(cloud: Int, sunAlt: Double, moonAlt: Double = -10.0, illum: Double = 0.0) = HourForecast(
        Instant.EPOCH, cloud, 0, 0, 0, 5.0, 0.0, 70, 5.0, 10.0, 0, 2, 2, 1, sunAlt, moonAlt, illum)

    @Test fun scoreOrdering() {
        val clearDark = Scoring.score(hour(0, -30.0))
        assertTrue(clearDark >= 80)
        assertTrue(Scoring.score(hour(50, -30.0)) < clearDark / 2)
        assertEquals(0, Scoring.score(hour(0, 5.0)))
        assertTrue(Scoring.score(hour(0, -30.0, moonAlt = 60.0, illum = 1.0)) < clearDark * 0.6)
    }

    @Test fun catalogHas219Objects() {
        val cat = Catalog.parse(File("src/main/assets/catalog.json").readText())
        assertEquals(110, cat.count { it.cat == "M" })
        assertEquals(109, cat.count { it.cat == "C" })
        val m31 = cat.first { it.id == "M31" }
        assertEquals(10.685, m31.raDeg, 0.01); assertEquals(41.269, m31.decDeg, 0.01)
    }
}
