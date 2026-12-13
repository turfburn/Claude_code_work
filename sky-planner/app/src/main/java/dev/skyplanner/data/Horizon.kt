package dev.skyplanner.data

/** Bortle classes with plain names and the zenith sky brightness the planner assumes. */
object Bortle {
    val names = listOf("", "Excellent dark site", "Typical dark site", "Rural", "Rural/suburban", "Suburban",
        "Bright suburban", "Suburban/urban", "City", "Inner city")
    /** Quick picks shown as buttons: label to class. */
    val quick = listOf("Dark sky" to 2, "Rural" to 3, "Rural edge" to 4, "Suburban" to 5, "Bright suburb" to 6, "City" to 8)
    fun describe(c: Int): String = "Bortle $c · ${names[c.coerceIn(1, 9)]} · ~%.1f mag/arcsec²".format(java.util.Locale.US, Planner.sqmFor(c))
}

/**
 * Horizon profile presets. A preset is a base altitude for open directions plus optional
 * blocked quadrants (each covers three octants, e.g. S = SE, S, SW) raised to [BLOCKED_ALT].
 */
object HorizonPresets {
    const val BLOCKED_ALT = 40.0
    val bases = listOf("Open field" to 15.0, "Backyard" to 25.0, "Enclosed" to 35.0)
    /** Quadrant label to the octant indices (N=0, NE=1 … NW=7) it covers. */
    val quadrants = listOf("N" to setOf(7, 0, 1), "E" to setOf(1, 2, 3), "S" to setOf(3, 4, 5), "W" to setOf(5, 6, 7))

    fun build(base: Double, blocked: Set<String>): List<Double> {
        val octs = quadrants.filter { it.first in blocked }.flatMap { it.second }.toSet()
        return List(8) { i -> if (i in octs) maxOf(base, BLOCKED_ALT) else base }
    }

    /** Best-effort reverse: recover (base, blocked quadrants) if the profile was made by [build]; null if custom. */
    fun detect(profile: List<Double>): Pair<Double, Set<String>>? {
        for ((_, base) in bases) for (mask in 0 until 16) {
            val blocked = quadrants.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.map { it.first }.toSet()
            if (build(base, blocked) == profile) return base to blocked
        }
        return null
    }
}
