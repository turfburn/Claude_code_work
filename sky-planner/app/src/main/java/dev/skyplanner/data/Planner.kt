package dev.skyplanner.data

import dev.skyplanner.astro.Astro
import dev.skyplanner.astro.Equatorial
import dev.skyplanner.astro.NightEvents
import dev.skyplanner.astro.Observer
import dev.skyplanner.astro.Planet
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10

enum class Kind(val label: String) { GALAXY("Galaxies"), NEBULA("Nebulae"), OPEN("Open clusters"), GLOBULAR("Globulars"), STARS("Stars/other"), SOLAR("Planets/Moon") }

fun kindOf(openNgcType: String): Kind = when (openNgcType) {
    "G", "GPair", "GTrpl", "GGroup" -> Kind.GALAXY
    "PN", "HII", "EmN", "Neb", "RfN", "SNR", "DrkN", "Cl+N" -> Kind.NEBULA
    "OCl" -> Kind.OPEN
    "GCl" -> Kind.GLOBULAR
    else -> Kind.STARS
}

/** Anything that can go on tonight's list: catalog object, planet or the Moon. */
data class Target(
    val id: String, val group: String, val title: String, val subtitle: String,
    val mag: Double?, val surfaceBrightness: Double?, val majArcmin: Double?,
    val eqJ2000: Equatorial?,                 // fixed objects
    val movingPos: ((Double) -> Equatorial)?, // planets/Moon: jd -> position of date
    val sortKey: Int,
    val kind: Kind = Kind.SOLAR,
)

enum class Difficulty(val label: String) { EASY("Easy"), MODERATE("Moderate"), HARD("Hard"), VERY_HARD("Very hard"), UNKNOWN("?") }

data class TargetPlan(
    val target: Target,
    val minutesUp: Int,               // minutes above the horizon profile within the dark window
    val firstUp: Instant?, val lastUp: Instant?,
    val maxAlt: Double, val maxAltAt: Instant?, val azAtMax: Double,
    val moonSepDeg: Double,
    val difficulty: Difficulty,
    val contrast: Double?,            // sky SB minus object SB, mag/arcsec^2 (positive = brighter than sky)
    val bestHourScore: Int?,          // forecast score at maxAltAt (null when beyond forecast range)
    val altitudes: List<Double>,      // per sample, for the mini altitude curve
    val azimuths: List<Double>,
    val sampleTimes: List<Instant>,
    val framing: Framing,
)

enum class Mode { VISUAL, EAA }

/**
 * horizon: minimum usable altitude per compass octant N, NE, E, SE, S, SW, W, NW (trees, houses).
 * Scope defaults are a 150 mm f/5 Newtonian; camera defaults are a 11.2 x 6.3 mm sensor (IMX585-class).
 */
data class PlanSettings(
    val horizon: List<Double> = List(8) { 25.0 },
    val bortle: Int = 5,
    val mode: Mode = Mode.VISUAL,
    val apertureMm: Int = 150,
    val focalMm: Int = 750,
    val sensorWmm: Double = 11.2,
    val sensorHmm: Double = 6.3,
) {
    fun minAltAt(azDeg: Double): Double = horizon[(((azDeg + 22.5) % 360) / 45).toInt().coerceIn(0, 7)]
    /** Camera field of view in arcmin (width, height). */
    val fovArcmin: Pair<Double, Double> get() =
        Pair(Math.toDegrees(2 * kotlin.math.atan(sensorWmm / (2.0 * focalMm))) * 60, Math.toDegrees(2 * kotlin.math.atan(sensorHmm / (2.0 * focalMm))) * 60)
}

enum class Framing(val label: String) { TINY("Small in frame"), GOOD("Fits frame"), LARGE("Larger than frame"), NA("") }

val OCTANTS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
fun octantOf(azDeg: Double): Int = (((azDeg + 22.5) % 360) / 45).toInt().coerceIn(0, 7)

object Planner {
    private const val STEP_MIN = 10L

    /** Approximate zenith SQM (mag/arcsec^2) for each Bortle class. Rough midpoints; varies by source. */
    private val BORTLE_SQM = doubleArrayOf(0.0, 21.9, 21.6, 21.3, 20.8, 20.1, 19.4, 18.9, 18.4, 17.8)

    fun targets(catalog: List<DeepSkyObject>): List<Target> {
        val dso = catalog.map { o ->
            Target(
                id = o.id, group = o.cat, title = "${o.id}${if (o.name.isNotBlank()) " · ${o.name}" else ""}",
                subtitle = listOfNotNull(o.typeLabel, o.constellation, o.designation.takeIf { it.isNotBlank() }).joinToString(" · "),
                mag = o.mag, surfaceBrightness = o.surfaceBrightness ?: estimateSb(o.mag, o.majArcmin, o.minArcmin),
                majArcmin = o.majArcmin, eqJ2000 = Equatorial(o.raDeg, o.decDeg), movingPos = null,
                sortKey = (if (o.cat == "M") 1000 else 2000) + o.num, kind = kindOf(o.type),
            )
        }
        val planets = Planet.entries.mapIndexed { i, p ->
            Target(p.name, "P", p.label, "Planet", null, null, null, null, { jd -> Planet.position(p, jd).eq }, i)
        }
        val moon = Target("MOON", "P", "Moon", "Moon", -10.0, null, 31.0, null, { jd -> Astro.moon(jd) }, -1)
        return listOf(moon) + planets + dso
    }

    /** mag/arcsec^2 from integrated magnitude spread over an ellipse of maj x min arcmin. */
    fun estimateSb(mag: Double?, maj: Double?, min: Double?): Double? {
        if (mag == null || maj == null || maj <= 0) return null
        val b = if (min != null && min > 0) min else maj
        val areaArcsec2 = PI / 4 * maj * b * 3600.0
        return mag + 2.5 * log10(areaArcsec2)
    }

    fun sqmFor(bortle: Int): Double = BORTLE_SQM[bortle.coerceIn(1, 9)]

    fun skySqm(bortle: Int, moonUpIllum: Double): Double {
        val base = BORTLE_SQM[bortle.coerceIn(1, 9)]
        // A bright Moon above the horizon pushes even dark sites toward ~18-19 mag/arcsec^2.
        val moonSky = 21.9 - 4.0 * moonUpIllum
        return if (moonUpIllum > 0.02) minOf(base, moonSky) else base
    }

    /**
     * Visual: naked-eye-through-eyepiece heuristic (limiting mag ~2.7+5log D, contrast vs sky SB).
     * EAA: live-stacked camera; we assume ~4 mag deeper reach and ~3 mag/arcsec^2 more tolerance
     * to sky glow. Both are heuristics meant for ranking, not predictions.
     */
    fun difficulty(t: Target, sky: Double, apertureMm: Int, mode: Mode = Mode.VISUAL): Pair<Difficulty, Double?> {
        if (t.group == "P") return Difficulty.EASY to null
        val eaa = mode == Mode.EAA
        val limitingMag = 2.7 + 5 * log10(apertureMm.toDouble()) - (21.5 - sky).coerceAtLeast(0.0) * (if (eaa) 0.3 else 0.8) + (if (eaa) 4.0 else 0.0)
        val mag = t.mag
        if (mag != null && mag > limitingMag) return Difficulty.VERY_HARD to null
        val sb = t.surfaceBrightness ?: return (if (mag == null) Difficulty.UNKNOWN else if (mag < limitingMag - 3) Difficulty.EASY else Difficulty.MODERATE) to null
        val c = sky - sb + (if (eaa) 3.0 else 0.0)
        val d = when {
            c > 1.0 -> Difficulty.EASY
            c > -1.0 -> Difficulty.MODERATE
            c > -2.5 -> Difficulty.HARD
            else -> Difficulty.VERY_HARD
        }
        return d to c
    }

    fun plan(
        targets: List<Target>, obs: Observer, night: NightEvents, settings: PlanSettings,
        forecast: List<HourForecast>?,
    ): List<TargetPlan> {
        val start = night.darkStart ?: return emptyList()
        val end = night.darkEnd ?: return emptyList()
        val samples = generateSequence(start) { it.plus(Duration.ofMinutes(STEP_MIN)) }.takeWhile { !it.isAfter(end) }.toList()
        if (samples.isEmpty()) return emptyList()
        val jds = samples.map { Astro.julianDay(it) }
        val midJd = jds[jds.size / 2]
        val moonMid = Astro.moon(midJd)
        val moonAlts = jds.map { Astro.moonAltDeg(obs, it) }
        val moonUpFrac = moonAlts.count { it > 0 }.toDouble() / moonAlts.size
        // EAA (esp. with a light-pollution filter) is far less hurt by moonlight than the eye at the eyepiece.
        val moonWeight = if (settings.mode == Mode.EAA) 0.4 else 1.0
        val sky = skySqm(settings.bortle, night.moonIllumination * moonUpFrac * moonWeight)
        val (fovW, fovH) = settings.fovArcmin

        return targets.map { t ->
            val fixed = t.eqJ2000?.let { Astro.precessFromJ2000(it, midJd) }
            val alts = DoubleArray(jds.size)
            val azs = DoubleArray(jds.size)
            for (i in jds.indices) {
                val eq = fixed ?: t.movingPos!!(jds[i])
                val h = Astro.toHorizontal(eq, obs, jds[i])
                alts[i] = if (t.id == "MOON") Astro.parallaxCorrectedAlt(h.altDeg, eq.distKm) else h.altDeg
                azs[i] = h.azDeg
            }
            val upIdx = alts.indices.filter { alts[it] >= settings.minAltAt(azs[it]) }
            val iMax = alts.indices.maxBy { alts[it] }
            val maxAt = samples[iMax]
            val posMid = fixed ?: t.movingPos!!(midJd)
            val (diff, contrast) = difficulty(t, sky, settings.apertureMm, settings.mode)
            val size = t.majArcmin
            val framing = when {
                t.group == "P" && t.id != "MOON" -> Framing.TINY
                size == null -> Framing.NA
                size > fovW -> Framing.LARGE
                size < fovH * 0.1 -> Framing.TINY
                else -> Framing.GOOD
            }
            val best = forecast?.minByOrNull { abs(Duration.between(it.time, maxAt).toMinutes()) }
                ?.takeIf { abs(Duration.between(it.time, maxAt).toMinutes()) <= 45 }
            TargetPlan(
                target = t,
                minutesUp = upIdx.size * STEP_MIN.toInt(),
                firstUp = upIdx.firstOrNull()?.let { samples[it] },
                lastUp = upIdx.lastOrNull()?.let { samples[it] },
                maxAlt = alts[iMax], maxAltAt = maxAt, azAtMax = azs[iMax],
                moonSepDeg = if (t.id == "MOON") 0.0 else Astro.separationDeg(posMid, moonMid),
                difficulty = diff, contrast = contrast,
                bestHourScore = best?.score,
                altitudes = alts.toList(),
                azimuths = azs.toList(),
                sampleTimes = samples,
                framing = framing,
            )
        }
    }
}
