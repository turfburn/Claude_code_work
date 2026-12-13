package dev.skyplanner

import dev.skyplanner.astro.Night
import dev.skyplanner.astro.Observer
import dev.skyplanner.data.Catalog
import dev.skyplanner.data.Forecasts
import dev.skyplanner.data.Mode
import dev.skyplanner.data.PlanSettings
import dev.skyplanner.data.Planner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant

class PlannerTest {
    private val obs = Observer(40.0, -90.0)
    private val zone = ZoneId.of("America/Chicago")
    private val night = Night.events(obs, LocalDate.of(2026, 12, 13), zone)
    private val targets = Planner.targets(Catalog.parse(File("src/main/assets/catalog.json").readText()))

    @Test fun decemberEveningAt40N() {
        val plans = Planner.plan(targets, obs, night, PlanSettings(), null).associateBy { it.target.id }
        // M42 transits near local midnight in mid-December; M31 is high early evening;
        // M13 only clears 25 deg in the NE just before dawn (astropy: 26.8 deg at 11:36Z).
        val m42 = plans["M42"]!!.maxAltAt!!.atZone(zone).hour
        assertTrue("M42 peak hour $m42", m42 in 23..24 || m42 in 0..1)
        assertTrue(plans["M31"]!!.maxAlt > 75)
        val m13 = plans["M13"]!!
        assertTrue(m13.minutesUp in 1..30)
        assertTrue(m13.firstUp!!.atZone(zone).hour == 5)
        assertTrue(plans["M45"]!!.minutesUp > 8 * 60)
    }

    @Test fun horizonProfileBlocksSouth() {
        val blockedSouth = PlanSettings(horizon = listOf(25.0, 25.0, 25.0, 60.0, 60.0, 60.0, 25.0, 25.0))
        val open = Planner.plan(targets, obs, night, PlanSettings(), null).associateBy { it.target.id }
        val blocked = Planner.plan(targets, obs, night, blockedSouth, null).associateBy { it.target.id }
        assertTrue(open["M42"]!!.minutesUp > 0)
        assertEquals(0, blocked["M42"]!!.minutesUp) // M42 never exceeds ~45 deg at 40N
        assertTrue(open["M31"]!!.minutesUp - blocked["M31"]!!.minutesUp <= 120) // mostly north/overhead
    }

    @Test fun eaaMakesFaintGalaxiesEasier() {
        val visual = Planner.plan(targets, obs, night, PlanSettings(bortle = 7), null).associateBy { it.target.id }
        val eaa = Planner.plan(targets, obs, night, PlanSettings(bortle = 7, mode = Mode.EAA), null).associateBy { it.target.id }
        val m74v = visual["M74"]!!.difficulty.ordinal; val m74e = eaa["M74"]!!.difficulty.ordinal
        assertTrue("M74 visual=$m74v eaa=$m74e", m74e < m74v)
    }

    /** Prints tonight's top list for eyeballing (not an assertion). */
    @Test fun printTopTargets() {
        val f = Forecasts.build(javaClass.getResource("/openmeteo_sample.json")!!.readText(),
            javaClass.getResource("/7timer_sample.json")!!.readText(), null, obs, Instant.now())
        val plans = Planner.plan(targets, obs, night, PlanSettings(), f.hours).filter { it.minutesUp > 0 }
        println("dark ${night.darkStart} .. ${night.darkEnd}, moon ${(night.moonIllumination * 100).toInt()}%, ${plans.size} targets up")
        plans.sortedByDescending { it.minutesUp }.take(12).forEach {
            println("%-30s up %3d min peak %2.0f° %s score %s".format(it.target.title.take(30), it.minutesUp, it.maxAlt, it.difficulty, it.bestHourScore))
        }
    }
}
