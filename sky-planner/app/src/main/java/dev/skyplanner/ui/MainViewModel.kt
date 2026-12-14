package dev.skyplanner.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.skyplanner.astro.NightEvents
import dev.skyplanner.astro.Night
import dev.skyplanner.astro.Observer
import dev.skyplanner.data.AppSettings
import dev.skyplanner.data.Catalog
import dev.skyplanner.data.ForecastBundle
import dev.skyplanner.data.Forecasts
import dev.skyplanner.data.LocationHelper
import dev.skyplanner.data.PlanSettings
import dev.skyplanner.data.Planner
import dev.skyplanner.data.Prefs
import dev.skyplanner.data.SavedLocation
import dev.skyplanner.data.Target
import dev.skyplanner.data.TargetPlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

enum class SortBy(val label: String) { BEST("Best tonight"), SETS_FIRST("Sets first"), TRANSIT("Peak time"), CATALOG("Catalog #") }

data class TargetFilters(
    val groups: Set<String> = setOf("M", "C", "P"),
    val kinds: Set<dev.skyplanner.data.Kind> = emptySet(),   // empty = all types
    val hideObserved: Boolean = false,
    val octants: Set<Int> = emptySet(),   // empty = any direction; matched at the object's peak time
    val minPeakAlt: Float = 0f,           // extra filter on top of the horizon profile
    val upNow: Boolean = false,
    val hideVeryHard: Boolean = true,
    val sort: SortBy = SortBy.BEST,
    val query: String = "",
)

data class UiState(
    val settings: AppSettings? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
    val nights: List<NightEvents> = emptyList(),   // [tonight, tomorrow]
    val forecast: ForecastBundle? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val nightIndex: Int = 0,
    val plans: List<TargetPlan> = emptyList(),
    val planning: Boolean = false,
    val filters: TargetFilters = TargetFilters(),
    val now: Instant = Instant.now(),
    val thumbs: Map<String, android.graphics.Bitmap> = emptyMap(),
    val prefetch: String? = null,
    /** Wikipedia background per target id: loaded article, or failure message. Absent = not requested. */
    val wiki: Map<String, Result<dev.skyplanner.data.Wiki.Article>> = emptyMap(),
) {
    /** Manual red mode, or automatic between astronomical dusk and dawn. */
    val red: Boolean get() = settings?.redMode == true || (settings?.autoRed == true && nights.any {
        it.astroDusk != null && it.astroDawn != null && !now.isBefore(it.astroDusk) && now.isBefore(it.astroDawn)
    })
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val targets: List<Target> by lazy {
        Planner.targets(Catalog.parse(app.assets.open("catalog.json").bufferedReader().use { it.readText() }))
    }
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var lastPlanKey: Any? = null

    init {
        viewModelScope.launch {
            while (true) { kotlinx.coroutines.delay(60_000); _state.update { it.copy(now = Instant.now()) } }
        }
        viewModelScope.launch {
            prefs.settings.collect { s ->
                val prev = _state.value.settings
                _state.update { it.copy(settings = s) }
                val loc = s.location
                if (loc != null && (prev?.location != loc)) onLocationChanged(loc)
                else replan()
            }
        }
    }

    private suspend fun onLocationChanged(loc: SavedLocation) {
        val cached = withContext(Dispatchers.IO) { prefs.loadForecastCache() }
        if (cached != null && cached.lat == loc.lat && cached.lon == loc.lon) {
            runCatching {
                Forecasts.build(cached.om, cached.st, null, Observer(loc.lat, loc.lon), Instant.ofEpochMilli(cached.fetchedAtMs), cached.models)
            }.onSuccess { b -> _state.update { it.copy(forecast = b, zone = b.zone) } }
        } else {
            _state.update { it.copy(forecast = null) }
        }
        recomputeNights()
        val age = _state.value.forecast?.fetchedAt?.let { Duration.between(it, Instant.now()) }
        if (age == null || age > Duration.ofHours(1)) refresh() else replan()
    }

    fun refresh() {
        val loc = _state.value.settings?.location ?: return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null) }
            try {
                val b = withContext(Dispatchers.IO) {
                    Forecasts.fetch(Observer(loc.lat, loc.lon)).also {
                        prefs.saveForecastCache(loc.lat, loc.lon, it.fetchedAt.toEpochMilli(), it.openMeteoRaw, it.sevenTimerRaw, it.modelsRaw)
                    }
                }
                _state.update { it.copy(forecast = b, zone = b.zone, loading = false, message = listOfNotNull(b.sevenTimerError, b.modelsError).joinToString("\n").ifBlank { null }) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, message = "Forecast update failed: ${e.message}. Showing the last saved forecast" + (_state.value.forecast?.fetchedAt?.let { t -> " from ${java.time.Duration.between(t, Instant.now()).toHours()} h ago." } ?: " (none saved yet).")) }
            }
            recomputeNights()
            replan(force = true)
        }
    }

    private suspend fun recomputeNights() {
        val loc = _state.value.settings?.location ?: return
        val zone = _state.value.zone
        val now = Instant.now().atZone(zone)
        val first = if (now.toLocalTime().isBefore(LocalTime.NOON)) now.toLocalDate().minusDays(1) else now.toLocalDate()
        val nights = withContext(Dispatchers.Default) {
            listOf(first, first.plusDays(1)).map { Night.events(Observer(loc.lat, loc.lon), it, zone) }
        }
        _state.update { it.copy(nights = nights) }
    }

    private fun replan(force: Boolean = false) {
        val s = _state.value
        val loc = s.settings?.location ?: return
        val night = s.nights.getOrNull(s.nightIndex) ?: return
        val key = listOf(loc, night.windowStart, s.settings.plan, s.forecast?.fetchedAt)
        if (!force && key == lastPlanKey) return
        lastPlanKey = key
        viewModelScope.launch {
            _state.update { it.copy(planning = true) }
            val plans = withContext(Dispatchers.Default) {
                Planner.plan(targets, Observer(loc.lat, loc.lon), night, s.settings.plan, s.forecast?.hours)
            }
            _state.update { it.copy(plans = plans, planning = false) }
        }
    }

    fun selectNight(i: Int) { _state.update { it.copy(nightIndex = i) }; replan() }
    fun setFilters(f: TargetFilters) = _state.update { it.copy(filters = f) }

    fun setManualLocation(lat: Double, lon: Double, label: String) = viewModelScope.launch {
        prefs.setLocation(SavedLocation(lat, lon, label.ifBlank { "%.3f, %.3f".format(Locale.US, lat, lon) }))
    }

    fun locateWithGps() = viewModelScope.launch {
        _state.update { it.copy(message = "Getting location…") }
        val l = LocationHelper.current(getApplication())
        if (l == null) {
            _state.update { it.copy(message = "No location fix. Check that location is on, or enter coordinates.") }
        } else {
            _state.update { it.copy(message = null) }
            // Round to ~100 m: plenty for astronomy and keeps the exact spot out of API requests.
            prefs.setLocation(SavedLocation(Math.round(l.latitude * 1000) / 1000.0, Math.round(l.longitude * 1000) / 1000.0, "GPS"))
        }
    }

    fun setPlan(p: PlanSettings) = viewModelScope.launch { prefs.setPlan(p) }
    fun setRedMode(on: Boolean) = viewModelScope.launch { prefs.setRedMode(on) }
    fun setAutoRed(on: Boolean) = viewModelScope.launch { prefs.setAutoRed(on) }
    fun setImperial(on: Boolean) = viewModelScope.launch { prefs.setImperial(on) }

    private val thumbJobs = mutableSetOf<String>()

    /** Loads a preview from disk cache or the network; no-op for planets/Moon or if already loading. */
    fun loadThumb(t: Target) {
        val eq = t.eqJ2000 ?: return
        if (t.id in _state.value.thumbs || !thumbJobs.add(t.id)) return
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                dev.skyplanner.data.Thumbs.load(getApplication(), t.id, eq.raDeg, eq.decDeg, t.majArcmin)
            }
            if (bmp != null) _state.update { it.copy(thumbs = it.thumbs + (t.id to bmp)) } else thumbJobs.remove(t.id)
        }
    }

    private val wikiJobs = mutableSetOf<String>()

    /** Loads the target's Wikipedia background (disk cache, then network). Retries after a failure. */
    fun loadWiki(id: String) {
        val have = _state.value.wiki[id]
        if (have?.isSuccess == true || !wikiJobs.add(id)) return
        if (have != null) _state.update { it.copy(wiki = it.wiki - id) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { dev.skyplanner.data.Wiki.load(getApplication(), id) }
            wikiJobs.remove(id)
            _state.update { it.copy(wiki = it.wiki + (id to r)) }
        }
    }

    /** Downloads every preview (~2-3 MB total) so the list has images at a site with no signal. */
    fun prefetchThumbs() = viewModelScope.launch {
        val app = getApplication<Application>()
        val todo = targets.filter { it.eqJ2000 != null && !dev.skyplanner.data.Thumbs.isCached(app, it.id) }
        var ok = 0
        todo.forEachIndexed { i, t ->
            _state.update { it.copy(prefetch = "Downloading previews ${i + 1}/${todo.size}") }
            val eq = t.eqJ2000!!
            if (withContext(Dispatchers.IO) { dev.skyplanner.data.Thumbs.load(app, t.id, eq.raDeg, eq.decDeg, t.majArcmin) } != null) ok++
        }
        val wikiTodo = targets.map { it.id }.filter { !dev.skyplanner.data.Wiki.isCached(app, it) }
        var wOk = 0
        wikiTodo.forEachIndexed { i, id ->
            _state.update { it.copy(prefetch = "Downloading articles ${i + 1}/${wikiTodo.size}") }
            if (withContext(Dispatchers.IO) { dev.skyplanner.data.Wiki.load(app, id) }.isSuccess) wOk++
            kotlinx.coroutines.delay(300) // stay well inside Wikipedia's rate limits
        }
        _state.update { it.copy(prefetch = buildString {
            append(if (todo.isEmpty()) "All previews already saved" else "Saved $ok/${todo.size} previews")
            append(if (wikiTodo.isEmpty()) " · all articles already saved" else " · $wOk/${wikiTodo.size} articles")
        }) }
    }
    fun toggleObserved(id: String) = viewModelScope.launch {
        prefs.toggleObserved(id, LocalDate.now(_state.value.zone).toString())
    }

    /** Filtered + sorted view for the Targets tab. */
    fun visible(s: UiState): List<TargetPlan> {
        val f = s.filters
        val observed = s.settings?.observed ?: emptyMap()
        val now = Instant.now()
        val q = f.query.trim().lowercase()
        val list = s.plans.filter { p ->
            p.minutesUp > 0 &&
                p.target.group in f.groups &&
                (f.kinds.isEmpty() || p.target.kind in f.kinds) &&
                !(f.hideObserved && p.target.id in observed) &&
                p.maxAlt >= f.minPeakAlt &&
                !(f.hideVeryHard && p.difficulty == dev.skyplanner.data.Difficulty.VERY_HARD) &&
                (f.octants.isEmpty() || dev.skyplanner.data.octantOf(p.azAtMax) in f.octants) &&
                (!f.upNow || isUpNow(p, now, s.settings?.plan)) &&
                (q.isEmpty() || p.target.title.lowercase().contains(q) || p.target.subtitle.lowercase().contains(q))
        }
        return when (f.sort) {
            SortBy.BEST -> list.sortedByDescending { rank(it) }
            SortBy.SETS_FIRST -> list.sortedBy { it.lastUp }
            SortBy.TRANSIT -> list.sortedBy { it.maxAltAt }
            SortBy.CATALOG -> list.sortedBy { it.target.sortKey }
        }
    }

    private fun isUpNow(p: TargetPlan, now: Instant, plan: PlanSettings?): Boolean {
        val i = p.sampleTimes.indexOfLast { !it.isAfter(now) }
        if (i < 0 || i >= p.altitudes.size || plan == null) return false
        if (Duration.between(p.sampleTimes[i], now) > Duration.ofMinutes(15)) return false
        return p.altitudes[i] >= plan.minAltAt(p.azimuths[i])
    }

    private fun rank(p: TargetPlan): Double {
        val ease = when (p.difficulty) {
            dev.skyplanner.data.Difficulty.EASY -> 1.0; dev.skyplanner.data.Difficulty.MODERATE -> 0.8
            dev.skyplanner.data.Difficulty.HARD -> 0.5; dev.skyplanner.data.Difficulty.VERY_HARD -> 0.2
            dev.skyplanner.data.Difficulty.UNKNOWN -> 0.6
        }
        val clear = (p.bestHourScore ?: 60) / 100.0
        val moon = if (p.moonSepDeg < 15) 0.6 else 1.0
        return (p.minutesUp / 60.0).coerceAtMost(4.0) * ease * (0.3 + 0.7 * clear) * moon * (p.maxAlt / 90.0 + 0.5)
    }
}
