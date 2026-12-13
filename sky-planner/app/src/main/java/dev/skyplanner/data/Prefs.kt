package dev.skyplanner.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

data class SavedLocation(val lat: Double, val lon: Double, val label: String)

data class AppSettings(
    val location: SavedLocation?,
    val plan: PlanSettings,
    /** object id -> ISO date first logged */
    val observed: Map<String, String>,
    val redMode: Boolean,
    val autoRed: Boolean = true,
    val imperial: Boolean = true,
)

private val Context.store by preferencesDataStore("settings")

class Prefs(private val context: Context) {
    private object K {
        val lat = doublePreferencesKey("lat"); val lon = doublePreferencesKey("lon"); val label = stringPreferencesKey("label")
        val bortle = intPreferencesKey("bortle"); val mode = stringPreferencesKey("mode")
        val aperture = intPreferencesKey("aperture"); val focal = intPreferencesKey("focal")
        val sensorW = doublePreferencesKey("sensorW"); val sensorH = doublePreferencesKey("sensorH")
        val horizon = stringPreferencesKey("horizon"); val observed = stringSetPreferencesKey("observed")
        val red = booleanPreferencesKey("red"); val autoRed = booleanPreferencesKey("autoRed")
        val imperial = booleanPreferencesKey("imperial")
    }

    val settings: Flow<AppSettings> = context.store.data.map { p -> fromPrefs(p) }

    private fun fromPrefs(p: Preferences): AppSettings {
        val d = PlanSettings()
        val loc = if (p[K.lat] != null && p[K.lon] != null) SavedLocation(p[K.lat]!!, p[K.lon]!!, p[K.label] ?: "") else null
        val horizon = p[K.horizon]?.split(",")?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 8 } ?: d.horizon
        return AppSettings(
            location = loc,
            plan = PlanSettings(
                horizon = horizon, bortle = p[K.bortle] ?: d.bortle,
                mode = runCatching { Mode.valueOf(p[K.mode]!!) }.getOrDefault(d.mode),
                apertureMm = p[K.aperture] ?: d.apertureMm, focalMm = p[K.focal] ?: d.focalMm,
                sensorWmm = p[K.sensorW] ?: d.sensorWmm, sensorHmm = p[K.sensorH] ?: d.sensorHmm,
            ),
            observed = (p[K.observed] ?: emptySet()).mapNotNull { s -> s.split("|").takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap(),
            redMode = p[K.red] ?: false,
            autoRed = p[K.autoRed] ?: true,
            imperial = p[K.imperial] ?: true,
        )
    }

    suspend fun setLocation(l: SavedLocation) = context.store.edit { it[K.lat] = l.lat; it[K.lon] = l.lon; it[K.label] = l.label }
    suspend fun setRedMode(on: Boolean) = context.store.edit { it[K.red] = on }
    suspend fun setAutoRed(on: Boolean) = context.store.edit { it[K.autoRed] = on }
    suspend fun setImperial(on: Boolean) = context.store.edit { it[K.imperial] = on }

    suspend fun setPlan(s: PlanSettings) = context.store.edit {
        it[K.bortle] = s.bortle; it[K.mode] = s.mode.name; it[K.aperture] = s.apertureMm; it[K.focal] = s.focalMm
        it[K.sensorW] = s.sensorWmm; it[K.sensorH] = s.sensorHmm; it[K.horizon] = s.horizon.joinToString(",")
    }

    suspend fun toggleObserved(id: String, isoDate: String) = context.store.edit { p ->
        val cur = p[K.observed] ?: emptySet()
        val existing = cur.firstOrNull { it.startsWith("$id|") }
        p[K.observed] = if (existing != null) cur - existing else cur + "$id|$isoDate"
    }

    // Raw API responses are cached on disk so the app still works at a dark site with no signal.
    private val cacheDir get() = File(context.filesDir, "forecast").apply { mkdirs() }
    fun saveForecastCache(lat: Double, lon: Double, fetchedAtMs: Long, om: String, st: String?, models: String?) {
        File(cacheDir, "meta.txt").writeText("$lat,$lon,$fetchedAtMs")
        File(cacheDir, "om.json").writeText(om)
        if (st != null) File(cacheDir, "st.json").writeText(st) else File(cacheDir, "st.json").delete()
        if (models != null) File(cacheDir, "models.json").writeText(models) else File(cacheDir, "models.json").delete()
    }

    data class Cached(val lat: Double, val lon: Double, val fetchedAtMs: Long, val om: String, val st: String?, val models: String?)
    fun loadForecastCache(): Cached? = runCatching {
        val m = File(cacheDir, "meta.txt").readText().split(",")
        val st = File(cacheDir, "st.json").takeIf { it.exists() }?.readText()
        val models = File(cacheDir, "models.json").takeIf { it.exists() }?.readText()
        Cached(m[0].toDouble(), m[1].toDouble(), m[2].toLong(), File(cacheDir, "om.json").readText(), st, models)
    }.getOrNull()
}
