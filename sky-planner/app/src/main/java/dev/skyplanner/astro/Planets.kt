package dev.skyplanner.astro

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Planet positions from JPL "Keplerian Elements for Approximate Positions of the Major Planets"
 * (Standish), Table 1, valid 1800-2050. Geocentric, J2000 then precessed to date. No light-time.
 */
enum class Planet(
    val label: String,
    val el: DoubleArray, val rate: DoubleArray, // a, e, I, L, varpi, Omega  (+ per century)
    val h: Double, val phaseCoef: Double,        // crude V = h + 5 log(r*delta) + phaseCoef * phaseAngle
) {
    MERCURY("Mercury", doubleArrayOf(0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593),
        doubleArrayOf(0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081), -0.42, 0.038),
    VENUS("Venus", doubleArrayOf(0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255),
        doubleArrayOf(0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418), -4.40, 0.009),
    MARS("Mars", doubleArrayOf(1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891),
        doubleArrayOf(0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343), -1.52, 0.016),
    JUPITER("Jupiter", doubleArrayOf(5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909),
        doubleArrayOf(-0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106), -9.40, 0.005),
    SATURN("Saturn", doubleArrayOf(9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448),
        doubleArrayOf(-0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794), -8.88, 0.044),
    URANUS("Uranus", doubleArrayOf(19.18916464, 0.04725744, 0.77263783, 313.23810451, 170.95427630, 74.01692503),
        doubleArrayOf(-0.00196176, -0.00004397, -0.00242939, 428.48202785, 0.40805281, 0.04240589), -7.19, 0.0),
    NEPTUNE("Neptune", doubleArrayOf(30.06992276, 0.00859048, 1.77004347, -55.12002969, 44.96476227, 131.78422574),
        doubleArrayOf(0.00026291, 0.00005105, 0.00035372, 218.45945325, -0.32241464, -0.00508664), -6.87, 0.0);

    companion object {
        private val EMB_EL = doubleArrayOf(1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0)
        private val EMB_RATE = doubleArrayOf(0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0)
        private const val AU_KM = 149_597_870.7
        private const val EPS_J2000 = 23.43928

        /** Heliocentric ecliptic J2000 rectangular coordinates, AU. */
        fun helio(el: DoubleArray, rate: DoubleArray, t: Double): DoubleArray {
            val a = el[0] + rate[0] * t
            val e = el[1] + rate[1] * t
            val inc = (el[2] + rate[2] * t) * DEG
            val l = el[3] + rate[3] * t
            val varpi = el[4] + rate[4] * t
            val node = (el[5] + rate[5] * t)
            val w = (varpi - node) * DEG
            val om = node * DEG
            var mDeg = norm360(l - varpi)
            if (mDeg > 180) mDeg -= 360
            val m = mDeg * DEG
            var ecc = m + e * sin(m)
            repeat(10) { ecc -= (ecc - e * sin(ecc) - m) / (1 - e * cos(ecc)) }
            val xp = a * (cos(ecc) - e)
            val yp = a * sqrt(1 - e * e) * sin(ecc)
            val x = (cos(w) * cos(om) - sin(w) * sin(om) * cos(inc)) * xp + (-sin(w) * cos(om) - cos(w) * sin(om) * cos(inc)) * yp
            val y = (cos(w) * sin(om) + sin(w) * cos(om) * cos(inc)) * xp + (-sin(w) * sin(om) + cos(w) * cos(om) * cos(inc)) * yp
            val z = (sin(w) * sin(inc)) * xp + (cos(w) * sin(inc)) * yp
            return doubleArrayOf(x, y, z)
        }

        data class PlanetPos(val eq: Equatorial, val mag: Double, val elongationDeg: Double)

        fun position(p: Planet, jd: Double): PlanetPos {
            val t = Astro.centuries(jd)
            val ph = helio(p.el, p.rate, t)
            val eh = helio(EMB_EL, EMB_RATE, t)
            val gx = ph[0] - eh[0]
            val gy = ph[1] - eh[1]
            val gz = ph[2] - eh[2]
            val eps = EPS_J2000 * DEG
            val xq = gx
            val yq = gy * cos(eps) - gz * sin(eps)
            val zq = gy * sin(eps) + gz * cos(eps)
            val delta = sqrt(xq * xq + yq * yq + zq * zq)
            val ra = norm360(atan2(yq, xq) / DEG)
            val dec = asin(zq / delta) / DEG
            val eq = Astro.precessFromJ2000(Equatorial(ra, dec, delta * AU_KM), jd)

            val r = sqrt(ph[0] * ph[0] + ph[1] * ph[1] + ph[2] * ph[2])
            val rEarth = sqrt(eh[0] * eh[0] + eh[1] * eh[1] + eh[2] * eh[2])
            val phase = acos(((r * r + delta * delta - rEarth * rEarth) / (2 * r * delta)).coerceIn(-1.0, 1.0)) / DEG
            val mag = p.h + 5 * log10(r * delta) + p.phaseCoef * abs(phase)
            val elong = acos(((rEarth * rEarth + delta * delta - r * r) / (2 * rEarth * delta)).coerceIn(-1.0, 1.0)) / DEG
            return PlanetPos(eq, mag, elong)
        }
    }
}
