package dev.skyplanner.astro

import java.time.Instant
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Low-precision positional astronomy (Meeus, "Astronomical Algorithms", 2nd ed.).
 * Accuracy targets, checked in AstroTest against Meeus worked examples and astropy:
 *   Sun ~0.01 deg, Moon ~0.05 deg (truncated ELP series), planets ~0.05 deg (JPL approx elements).
 * Good enough for planning; not for pointing a mount. TT-UT (~69 s) and nutation are ignored.
 */
const val DEG = PI / 180.0

fun norm360(x: Double): Double = ((x % 360.0) + 360.0) % 360.0

data class Equatorial(val raDeg: Double, val decDeg: Double, val distKm: Double = Double.NaN)
data class Horizontal(val altDeg: Double, val azDeg: Double)
/** Longitude east-positive (west of Greenwich is negative). */
data class Observer(val latDeg: Double, val lonDeg: Double)

object Astro {
    const val EARTH_RADIUS_KM = 6378.14

    fun julianDay(t: Instant): Double = t.toEpochMilli() / 86_400_000.0 + 2440587.5
    fun instantOf(jd: Double): Instant = Instant.ofEpochMilli(((jd - 2440587.5) * 86_400_000.0).toLong())
    fun centuries(jd: Double): Double = (jd - 2451545.0) / 36525.0

    /** Greenwich mean sidereal time, degrees (Meeus 12.4). */
    fun gmstDeg(jd: Double): Double {
        val t = centuries(jd)
        return norm360(280.46061837 + 360.98564736629 * (jd - 2451545.0) + 0.000387933 * t * t - t * t * t / 38710000.0)
    }

    fun lstDeg(jd: Double, lonDeg: Double): Double = norm360(gmstDeg(jd) + lonDeg)

    /** Azimuth measured from north through east. No refraction. */
    fun toHorizontal(eq: Equatorial, obs: Observer, jd: Double): Horizontal {
        val h = (lstDeg(jd, obs.lonDeg) - eq.raDeg) * DEG
        val phi = obs.latDeg * DEG
        val dec = eq.decDeg * DEG
        val alt = asin(sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(h))
        val az = atan2(sin(h), cos(h) * sin(phi) - tan(dec) * cos(phi))
        return Horizontal(alt / DEG, norm360(az / DEG + 180.0))
    }

    /** Rigorous precession J2000.0 -> mean equinox of date (Meeus 21.2-21.4). */
    fun precessFromJ2000(eq: Equatorial, jd: Double): Equatorial {
        val t = centuries(jd)
        val zeta = (2306.2181 * t + 0.30188 * t * t + 0.017998 * t * t * t) / 3600.0 * DEG
        val z = (2306.2181 * t + 1.09468 * t * t + 0.018203 * t * t * t) / 3600.0 * DEG
        val theta = (2004.3109 * t - 0.42665 * t * t - 0.041833 * t * t * t) / 3600.0 * DEG
        val a0 = eq.raDeg * DEG
        val d0 = eq.decDeg * DEG
        val a = cos(d0) * sin(a0 + zeta)
        val b = cos(theta) * cos(d0) * cos(a0 + zeta) - sin(theta) * sin(d0)
        val c = sin(theta) * cos(d0) * cos(a0 + zeta) + cos(theta) * sin(d0)
        return Equatorial(norm360((atan2(a, b) + z) / DEG), asin(c.coerceIn(-1.0, 1.0)) / DEG, eq.distKm)
    }

    fun obliquityDeg(t: Double): Double {
        val omega = (125.04 - 1934.136 * t) * DEG
        val eps0 = 23.0 + 26.0 / 60 + (21.448 - 46.8150 * t - 0.00059 * t * t + 0.001813 * t * t * t) / 3600.0
        return eps0 + 0.00256 * cos(omega)
    }

    fun eclipticToEquatorial(lonDeg: Double, latDeg: Double, epsDeg: Double, distKm: Double = Double.NaN): Equatorial {
        val l = lonDeg * DEG
        val b = latDeg * DEG
        val e = epsDeg * DEG
        val ra = atan2(sin(l) * cos(e) - tan(b) * sin(e), cos(l))
        val dec = asin(sin(b) * cos(e) + cos(b) * sin(e) * sin(l))
        return Equatorial(norm360(ra / DEG), dec / DEG, distKm)
    }

    /** Apparent geocentric Sun, equinox of date (Meeus ch. 25, low accuracy). */
    fun sun(jd: Double): Equatorial {
        val t = centuries(jd)
        val l0 = 280.46646 + 36000.76983 * t + 0.0003032 * t * t
        val m = (357.52911 + 35999.05029 * t - 0.0001537 * t * t) * DEG
        val e = 0.016708634 - 0.000042037 * t
        val c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(m) +
            (0.019993 - 0.000101 * t) * sin(2 * m) + 0.000289 * sin(3 * m)
        val trueLong = l0 + c
        val nu = m + c * DEG
        val rAu = 1.000001018 * (1 - e * e) / (1 + e * cos(nu))
        val omega = (125.04 - 1934.136 * t) * DEG
        val lambda = trueLong - 0.00569 - 0.00478 * sin(omega)
        return eclipticToEquatorial(norm360(lambda), 0.0, obliquityDeg(t), rAu * 149_597_870.7)
    }

    // Meeus table 47.A (first 32 terms): D, M, M', F, sigma-l (1e-6 deg), sigma-r (1e-3 km)
    private val moonLR = arrayOf(
        intArrayOf(0, 0, 1, 0, 6288774, -20905355), intArrayOf(2, 0, -1, 0, 1274027, -3699111),
        intArrayOf(2, 0, 0, 0, 658314, -2955968), intArrayOf(0, 0, 2, 0, 213618, -569925),
        intArrayOf(0, 1, 0, 0, -185116, 48888), intArrayOf(0, 0, 0, 2, -114332, -3149),
        intArrayOf(2, 0, -2, 0, 58793, 246158), intArrayOf(2, -1, -1, 0, 57066, -152138),
        intArrayOf(2, 0, 1, 0, 53322, -170733), intArrayOf(2, -1, 0, 0, 45758, -204586),
        intArrayOf(0, 1, -1, 0, -40923, -129620), intArrayOf(1, 0, 0, 0, -34720, 108743),
        intArrayOf(0, 1, 1, 0, -30383, 104755), intArrayOf(2, 0, 0, -2, 15327, 10321),
        intArrayOf(0, 0, 1, 2, -12528, 0), intArrayOf(0, 0, 1, -2, 10980, 79661),
        intArrayOf(4, 0, -1, 0, 10675, -34782), intArrayOf(0, 0, 3, 0, 10034, -23210),
        intArrayOf(4, 0, -2, 0, 8548, -21636), intArrayOf(2, 1, -1, 0, -7888, 24208),
        intArrayOf(2, 1, 0, 0, -6766, 30824), intArrayOf(1, 0, -1, 0, -5163, -8379),
        intArrayOf(1, 1, 0, 0, 4987, -16675), intArrayOf(2, -1, 1, 0, 4036, -12831),
        intArrayOf(2, 0, 2, 0, 3994, -10445), intArrayOf(4, 0, 0, 0, 3861, -11650),
        intArrayOf(2, 0, -3, 0, 3665, 14403), intArrayOf(0, 1, -2, 0, -2689, -7003),
        intArrayOf(2, 0, -1, 2, -2602, 0), intArrayOf(2, -1, -2, 0, 2390, 10056),
        intArrayOf(1, 0, 1, 0, -2348, 6322), intArrayOf(2, -2, 0, 0, 2236, -9884),
    )

    // Meeus table 47.B (first 20 terms): D, M, M', F, sigma-b (1e-6 deg)
    private val moonB = arrayOf(
        intArrayOf(0, 0, 0, 1, 5128122), intArrayOf(0, 0, 1, 1, 280602), intArrayOf(0, 0, 1, -1, 277693),
        intArrayOf(2, 0, 0, -1, 173237), intArrayOf(2, 0, -1, 1, 55413), intArrayOf(2, 0, -1, -1, 46271),
        intArrayOf(2, 0, 0, 1, 32573), intArrayOf(0, 0, 2, 1, 17198), intArrayOf(2, 0, 1, -1, 9266),
        intArrayOf(0, 0, 2, -1, 8822), intArrayOf(2, -1, 0, -1, 8216), intArrayOf(2, 0, -2, -1, 4324),
        intArrayOf(2, 0, 1, 1, 4200), intArrayOf(2, 1, 0, -1, -3359), intArrayOf(2, -1, -1, 1, 2463),
        intArrayOf(2, -1, 0, 1, 2211), intArrayOf(2, -1, -1, -1, 2065), intArrayOf(0, 1, -1, -1, -1870),
        intArrayOf(4, 0, -1, -1, 1828), intArrayOf(0, 1, 0, 1, -1794),
    )

    /** Geocentric Moon, equinox of date (Meeus ch. 47, truncated). distKm is Earth-Moon centre distance. */
    fun moon(jd: Double): Equatorial {
        val t = centuries(jd)
        val lp = norm360(218.3164477 + 481267.88123421 * t - 0.0015786 * t * t + t * t * t / 538841.0)
        val d = norm360(297.8501921 + 445267.1114034 * t - 0.0018819 * t * t + t * t * t / 545868.0)
        val m = norm360(357.5291092 + 35999.0502909 * t - 0.0001536 * t * t)
        val mp = norm360(134.9633964 + 477198.8675055 * t + 0.0087414 * t * t + t * t * t / 69699.0)
        val f = norm360(93.2720950 + 483202.0175233 * t - 0.0036539 * t * t)
        val e = 1 - 0.002516 * t - 0.0000074 * t * t
        val a1 = (119.75 + 131.849 * t) * DEG
        val a2 = (53.09 + 479264.290 * t) * DEG
        val a3 = (313.45 + 481266.484 * t) * DEG

        var sl = 0.0
        var sr = 0.0
        for (r in moonLR) {
            val arg = (r[0] * d + r[1] * m + r[2] * mp + r[3] * f) * DEG
            val ef = if (abs(r[1]) == 1) e else if (abs(r[1]) == 2) e * e else 1.0
            sl += r[4] * ef * sin(arg)
            sr += r[5] * ef * cos(arg)
        }
        var sb = 0.0
        for (r in moonB) {
            val arg = (r[0] * d + r[1] * m + r[2] * mp + r[3] * f) * DEG
            val ef = if (abs(r[1]) == 1) e else if (abs(r[1]) == 2) e * e else 1.0
            sb += r[4] * ef * sin(arg)
        }
        sl += 3958 * sin(a1) + 1962 * sin((lp - f) * DEG) + 318 * sin(a2)
        sb += -2235 * sin(lp * DEG) + 382 * sin(a3) + 175 * sin(a1 - f * DEG) + 175 * sin(a1 + f * DEG) +
            127 * sin((lp - mp) * DEG) - 115 * sin((lp + mp) * DEG)

        // nutation in longitude, dominant terms only (Meeus 22)
        val omega = (125.04452 - 1934.136261 * t) * DEG
        val ls = (280.4665 + 36000.7698 * t) * DEG
        val dPsi = (-17.20 * sin(omega) - 1.32 * sin(2 * ls) - 0.23 * sin(2 * lp * DEG) + 0.21 * sin(2 * omega)) / 3600.0

        val lambda = lp + sl / 1e6 + dPsi
        val beta = sb / 1e6
        val dist = 385000.56 + sr / 1000.0
        return eclipticToEquatorial(norm360(lambda), beta, obliquityDeg(t), dist)
    }

    /** Topocentric altitude correction for a body at distKm (spherical Earth). */
    fun parallaxCorrectedAlt(geoAltDeg: Double, distKm: Double): Double {
        if (distKm.isNaN()) return geoAltDeg
        val p = asin(EARTH_RADIUS_KM / distKm)
        return geoAltDeg - asin(sin(p) * cos(geoAltDeg * DEG)) / DEG
    }

    /** Atmospheric refraction to add to a true altitude, degrees (Saemundsson). */
    fun refractionDeg(trueAltDeg: Double): Double {
        if (trueAltDeg < -1.0) return 0.0
        val r = 1.02 / tan((trueAltDeg + 10.3 / (trueAltDeg + 5.11)) * DEG) // arcmin
        return r / 60.0
    }

    fun separationDeg(a: Equatorial, b: Equatorial): Double {
        val c = sin(a.decDeg * DEG) * sin(b.decDeg * DEG) +
            cos(a.decDeg * DEG) * cos(b.decDeg * DEG) * cos((a.raDeg - b.raDeg) * DEG)
        return acos(c.coerceIn(-1.0, 1.0)) / DEG
    }

    /** Illuminated fraction of the Moon's disc, 0..1 (Meeus 48.1/48.3 using geocentric elongation). */
    fun moonIllumination(jd: Double): Double {
        val s = sun(jd)
        val m = moon(jd)
        val psi = separationDeg(s, m) * DEG
        val i = atan2(s.distKm * sin(psi), m.distKm - s.distKm * cos(psi))
        return (1 + cos(i)) / 2
    }

    /** True if the Moon is waxing (east of the Sun). */
    fun moonWaxing(jd: Double): Boolean = norm360(moon(jd).raDeg - sun(jd).raDeg) < 180.0

    fun sunAltDeg(obs: Observer, jd: Double): Double = toHorizontal(sun(jd), obs, jd).altDeg

    /** Topocentric (parallax-corrected) Moon altitude, no refraction. */
    fun moonAltDeg(obs: Observer, jd: Double): Double {
        val m = moon(jd)
        return parallaxCorrectedAlt(toHorizontal(m, obs, jd).altDeg, m.distKm)
    }
}
