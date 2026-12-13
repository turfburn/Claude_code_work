package dev.skyplanner

import dev.skyplanner.astro.Astro
import dev.skyplanner.astro.Equatorial
import dev.skyplanner.astro.Night
import dev.skyplanner.astro.Observer
import dev.skyplanner.astro.Planet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.cos

class AstroTest {
    private fun angDiff(a: Double, b: Double) = abs(((a - b + 540) % 360) - 180)

    // --- Meeus worked examples ---
    @Test fun gmstMeeus12a() = assertEquals(197.693195, Astro.gmstDeg(2446895.5), 1e-4)

    @Test fun sunMeeus25a() {
        val s = Astro.sun(2448908.5)
        assertEquals(198.38083, s.raDeg, 0.01)
        assertEquals(-7.78507, s.decDeg, 0.01)
    }

    @Test fun moonMeeus47a() {
        val m = Astro.moon(2448724.5)
        assertEquals(134.688470, m.raDeg, 0.05)
        assertEquals(13.768368, m.decDeg, 0.05)
        assertEquals(368409.7, m.distKm, 300.0)
    }

    @Test fun precessionMeeus21b() {
        // theta Persei, J2000 -> 2028 Nov 13.19 TD; Meeus result includes ~0.004 deg of proper motion.
        val p = Astro.precessFromJ2000(Equatorial(41.054063, 49.227750), 2462088.69)
        assertEquals(41.547214, p.raDeg, 0.01)
        assertEquals(49.348483, p.decDeg, 0.01)
    }

    @Test fun moonIlluminationMeeus48a() = assertEquals(0.6786, Astro.moonIllumination(2448724.5), 0.01)

    // --- Independent cross-check against astropy (tools/reference_values.py) ---
    private val ref = Json.parseToJsonElement(javaClass.getResource("/reference.json")!!.readText()).jsonObject

    @Test fun altAzMatchesAstropy() {
        var worst = 0.0
        var worstWhat = ""
        for (e in ref["positions"]!!.jsonArray) {
            val o = e.jsonObject
            val obs = Observer(o["lat"]!!.jsonPrimitive.double, o["lon"]!!.jsonPrimitive.double)
            val jd = Astro.julianDay(Instant.parse(o["utc"]!!.jsonPrimitive.content))
            val body = o["body"]!!.jsonPrimitive.content
            val eq = when (body) {
                "sun" -> Astro.sun(jd)
                "moon" -> Astro.moon(jd)
                in listOf("mercury", "venus", "mars", "jupiter", "saturn", "uranus", "neptune") ->
                    Planet.position(Planet.valueOf(body.uppercase()), jd).eq
                else -> Astro.precessFromJ2000(Equatorial(o["ra"]!!.jsonPrimitive.double, o["dec"]!!.jsonPrimitive.double), jd)
            }
            val h = Astro.toHorizontal(eq, obs, jd)
            val alt = if (body == "moon") Astro.parallaxCorrectedAlt(h.altDeg, eq.distKm) else h.altDeg
            val expAlt = o["alt"]!!.jsonPrimitive.double
            val dAlt = abs(alt - expAlt)
            val dAz = angDiff(h.azDeg, o["az"]!!.jsonPrimitive.double) * cos(Math.toRadians(expAlt))
            val tol = when (body) { "moon" -> 0.12; "sun" -> 0.03; in listOf("M31", "M13", "M42", "M57") -> 0.03; else -> 0.08 }
            val err = maxOf(dAlt, dAz)
            if (err > worst) { worst = err; worstWhat = "$body ${o["site"]} ${o["utc"]}" }
            assertTrue("$body at ${o["site"]} ${o["utc"]}: dAlt=$dAlt dAz*cos=$dAz tol=$tol", err <= tol)
        }
        println("worst alt/az error vs astropy: %.4f deg (%s)".format(worst, worstWhat))
    }

    @Test fun twilightMatchesAstropy() {
        var worst = 0L
        for (e in ref["twilight"]!!.jsonArray) {
            val o = e.jsonObject
            val lon = o["lon"]!!.jsonPrimitive.double
            val obs = Observer(o["lat"]!!.jsonPrimitive.double, lon)
            val zone = ZoneOffset.ofTotalSeconds((lon / 15 * 3600).toInt())
            val ev = Night.events(obs, LocalDate.parse(o["localNoonDate"]!!.jsonPrimitive.content), zone)
            val got = when (o["event"]!!.jsonPrimitive.content) { "sunset" -> ev.sunset; else -> ev.astroDusk }!!
            val exp = Instant.parse(o["utc"]!!.jsonPrimitive.content.replace("ZZ", "Z"))
            val d = abs(Duration.between(got, exp).seconds)
            worst = maxOf(worst, d)
            assertTrue("${o["event"]} ${o["site"]} ${o["localNoonDate"]}: off by ${d}s", d <= 90)
        }
        println("worst twilight error vs astropy: ${worst}s")
    }

    @Test fun noAstronomicalDarknessAtFairbanksMidsummer() {
        val ev = Night.events(Observer(64.84, -147.72), LocalDate.of(2027, 6, 21), ZoneOffset.ofHours(-8))
        assertEquals(null, ev.astroDusk)
        assertEquals("none", ev.darkness)
    }
}
