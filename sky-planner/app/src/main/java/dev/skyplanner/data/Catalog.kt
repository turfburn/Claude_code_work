package dev.skyplanner.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A fixed (deep-sky) catalog object. Coordinates J2000 degrees; sizes arcmin; sb mag/arcsec^2 if OpenNGC has it. */
data class DeepSkyObject(
    val id: String, val cat: String, val num: Int, val designation: String, val type: String,
    val raDeg: Double, val decDeg: Double, val constellation: String?, val mag: Double?,
    val majArcmin: Double?, val minArcmin: Double?, val surfaceBrightness: Double?, val name: String,
) {
    val typeLabel: String get() = TYPE_LABELS[type] ?: type
    val catalogLabel: String get() = when (cat) { "M" -> "Messier"; "C" -> "Caldwell"; else -> cat }
}

private val TYPE_LABELS = mapOf(
    "*" to "Star", "**" to "Double star", "*Ass" to "Star cloud", "OCl" to "Open cluster", "GCl" to "Globular",
    "Cl+N" to "Cluster + nebula", "G" to "Galaxy", "GPair" to "Galaxy pair", "GTrpl" to "Galaxy triplet",
    "GGroup" to "Galaxy group", "PN" to "Planetary nebula", "HII" to "HII region", "DrkN" to "Dark nebula",
    "EmN" to "Emission nebula", "Neb" to "Nebula", "RfN" to "Reflection nebula", "SNR" to "Supernova remnant",
    "Other" to "Asterism",
)

object Catalog {
    /** Parses assets/catalog.json (built by tools/extract_catalog.py from OpenNGC). */
    fun parse(json: String): List<DeepSkyObject> =
        Json.parseToJsonElement(json).jsonArray.map { e ->
            val o = e.jsonObject
            DeepSkyObject(
                id = o.str("id")!!, cat = o.str("cat")!!, num = o["num"]!!.jsonPrimitive.intOrNull!!,
                designation = o.str("ngc") ?: "", type = o.str("type") ?: "",
                raDeg = o.dbl("ra")!!, decDeg = o.dbl("dec")!!, constellation = o.str("con"),
                mag = o.dbl("mag"), majArcmin = o.dbl("maj"), minArcmin = o.dbl("min"),
                surfaceBrightness = o.dbl("sb"), name = o.str("name") ?: "",
            )
        }

    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.dbl(k: String) = this[k]?.jsonPrimitive?.doubleOrNull
}
