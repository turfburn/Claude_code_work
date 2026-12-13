package dev.skyplanner.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import dev.skyplanner.data.Kind
import dev.skyplanner.data.Thumbs
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.skyplanner.astro.NightEvents
import dev.skyplanner.data.Difficulty
import dev.skyplanner.data.Framing
import dev.skyplanner.data.HourForecast
import dev.skyplanner.data.Mode
import dev.skyplanner.data.OCTANTS
import dev.skyplanner.data.PlanSettings
import dev.skyplanner.data.TargetPlan
import dev.skyplanner.data.octantOf
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal val normalScheme = darkColorScheme(
    primary = Color(0xFF8AB4F8), secondary = Color(0xFF80CBC4), background = Color.Black, surface = Color(0xFF101418),
    onBackground = Color(0xFFE6E6E6), onSurface = Color(0xFFE6E6E6), surfaceVariant = Color(0xFF1C2228),
)
/** Night-vision mode: everything in dim reds. */
internal val redScheme = darkColorScheme(
    primary = Color(0xFFB71C1C), secondary = Color(0xFF8E0000), background = Color.Black, surface = Color(0xFF120000),
    onBackground = Color(0xFFB00000), onSurface = Color(0xFFB00000), onPrimary = Color.Black, surfaceVariant = Color(0xFF1A0000),
    onSurfaceVariant = Color(0xFF900000), outline = Color(0xFF600000), primaryContainer = Color(0xFF300000),
    onPrimaryContainer = Color(0xFFB00000), secondaryContainer = Color(0xFF300000), onSecondaryContainer = Color(0xFFB00000),
)

private var redModeGlobal = false

/** Score colour: green good -> red poor (or brightness ramp in red mode). */
private fun scoreColor(score: Int?): Color {
    if (score == null) return Color(0xFF333333)
    if (redModeGlobal) return Color(0.08f + 0.55f * score.coerceIn(0, 100) / 100f, 0f, 0f)
    return when {
        score >= 70 -> Color(0xFF2E7D32); score >= 50 -> Color(0xFF7CB342); score >= 30 -> Color(0xFFF9A825)
        score >= 10 -> Color(0xFFE65100); else -> Color(0xFF424242)
    }
}

private fun cloudColor(pct: Int?): Color {
    if (pct == null) return Color(0xFF222222)
    val v = (pct / 100f).coerceIn(0f, 1f)
    return if (redModeGlobal) Color(0.1f + 0.4f * v, 0f, 0f) else Color(0.05f + 0.75f * v, 0.1f + 0.7f * v, 0.35f + 0.5f * v)
}

@Composable
fun App(vm: MainViewModel, locationPermissions: Array<String>) {
    val s by vm.state.collectAsStateWithLifecycle()
    val red = s.red
    redModeGlobal = red
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) vm.locateWithGps()
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    MaterialTheme(colorScheme = if (red) redScheme else normalScheme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding()) {
                Header(s, onSettings = { showSettings = true }, onRefresh = vm::refresh, onRed = { vm.setRedMode(!(s.settings?.redMode ?: false)) }, red = red)
                if (s.loading || s.planning) LinearProgressIndicator(Modifier.fillMaxWidth())
                s.message?.let { Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary) }
                if (s.settings?.location == null) {
                    FirstRun(onGps = { permLauncher.launch(locationPermissions) }, onManual = { lat, lon, l -> vm.setManualLocation(lat, lon, l) })
                    return@Column
                }
                PrimaryTabRow(selectedTabIndex = tab) {
                    listOf("Tonight", "Forecast", "Targets").forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                    }
                }
                when (tab) {
                    0 -> TonightTab(s)
                    1 -> ForecastTab(s)
                    else -> TargetsTab(s, vm)
                }
            }
            if (showSettings && s.settings != null) {
                SettingsDialog(s, vm, onDismiss = { showSettings = false }, onSave = { p, lat, lon, label ->
                    vm.setPlan(p)
                    if (lat != null && lon != null) vm.setManualLocation(lat, lon, label)
                    showSettings = false
                }, onGps = { permLauncher.launch(locationPermissions); showSettings = false })
            }
        }
    }
}

@Composable
private fun Header(s: UiState, onSettings: () -> Unit, onRefresh: () -> Unit, onRed: () -> Unit, red: Boolean) {
    val loc = s.settings?.location
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Sky Planner", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (loc != null) Text(
                "${loc.label}  %.3f, %.3f".format(Locale.US, loc.lat, loc.lon) +
                    (s.forecast?.fetchedAt?.let { "  ·  updated ${ago(it)}" } ?: ""),
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
        }
        TextButton(onClick = onRed) { Text(if (red) "Normal" else "Red") }
        TextButton(onClick = onRefresh) { Text("Refresh") }
        TextButton(onClick = onSettings) { Text("Setup") }
    }
}

@Composable
private fun FirstRun(onGps: () -> Unit, onManual: (Double, Double, String) -> Unit) {
    var lat by remember { mutableStateOf("") }
    var lon by remember { mutableStateOf("") }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Set your observing location", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Button(onClick = onGps, modifier = Modifier.fillMaxWidth()) { Text("Use my location (GPS)") }
        Text("or enter coordinates (west longitude negative):", fontSize = 13.sp)
        CoordFields(lat, lon, { lat = it }, { lon = it })
        OutlinedButton(onClick = {
            val a = lat.toDoubleOrNull(); val o = lon.toDoubleOrNull()
            if (a != null && o != null && a in -90.0..90.0 && o in -180.0..180.0) onManual(a, o, "")
        }, modifier = Modifier.fillMaxWidth()) { Text("Save coordinates") }
    }
}

@Composable
private fun CoordFields(lat: String, lon: String, onLat: (String) -> Unit, onLon: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(lat, onLat, label = { Text("Latitude") }, singleLine = true, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(lon, onLon, label = { Text("Longitude") }, singleLine = true, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
    }
}

// ---------------- Tonight ----------------

@Composable
internal fun TonightTab(s: UiState) {
    val hours = s.forecast?.hours ?: emptyList()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        s.nights.forEachIndexed { i, n -> NightCard(if (i == 0) "Tonight" else "Tomorrow night", n, hours, s.zone) }
        if (hours.isNotEmpty()) {
            Text("Next 48 h observing score", fontWeight = FontWeight.Bold)
            ScoreStrip(hours.filter { it.time.isAfter(Instant.now().minus(Duration.ofHours(1))) }.take(48), s.zone)
        }
        s.forecast?.let {
            Text(
                "Sources: Open-Meteo (clouds by layer, dew point, wind) · 7Timer ASTRO (seeing, transparency, 3-hourly)" +
                    (it.sevenTimerError?.let { e -> "\n$e" } ?: ""),
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun NightCard(title: String, n: NightEvents, hours: List<HourForecast>, zone: ZoneId) {
    val dark = hours.filter { n.darkStart != null && n.darkEnd != null && !it.time.isBefore(n.darkStart) && !it.time.isAfter(n.darkEnd) }
    val best = bestRun(dark)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Sunset ${t(n.sunset, zone)}   Sunrise ${t(n.sunrise, zone)}", fontSize = 13.sp)
            Text("Dark (${n.darkness}) ${t(n.darkStart, zone)} – ${t(n.darkEnd, zone)}", fontSize = 13.sp)
            Text("Moon ${(n.moonIllumination * 100).roundToInt()}% ${if (n.moonWaxing) "waxing" else "waning"}  ·  rise ${t(n.moonrise, zone)}  set ${t(n.moonset, zone)}", fontSize = 13.sp)
            if (dark.isEmpty()) Text("No forecast hours for this night yet.", fontSize = 13.sp)
            else {
                val avgCloud = dark.mapNotNull { it.cloudTotal }.average().roundToInt()
                Text("Forecast in dark hours: avg cloud $avgCloud%, best score ${dark.maxOf { it.score }}", fontSize = 13.sp)
                if (best != null) Text("Best window ${t(best.first, zone)} – ${t(best.second.plus(Duration.ofHours(1)), zone)} (score ≥ 50)",
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                else Text("No hour scores ≥ 50.", fontSize = 13.sp)
                if (dark.any { it.dewRisk }) Text("Dew risk: temp within 2.5 °C of dew point for part of the night.", fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
}

/** Longest consecutive run of hours with score >= 50. */
private fun bestRun(h: List<HourForecast>): Pair<Instant, Instant>? {
    var best: Pair<Instant, Instant>? = null; var bestLen = 0; var start = -1
    for (i in 0..h.size) {
        val ok = i < h.size && h[i].score >= 50
        if (ok && start < 0) start = i
        if (!ok && start >= 0) { if (i - start > bestLen) { bestLen = i - start; best = h[start].time to h[i - 1].time }; start = -1 }
    }
    return best
}

@Composable
private fun ScoreStrip(hours: List<HourForecast>, zone: ZoneId) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        hours.forEach { h ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(22.dp)) {
                Box(Modifier.size(18.dp, 40.dp).background(scoreColor(h.score)))
                Text(h.time.atZone(zone).hour.toString(), fontSize = 9.sp)
            }
        }
    }
}

// ---------------- Forecast ----------------

@Composable
internal fun ForecastTab(s: UiState) {
    val hours = s.forecast?.hours?.filter { it.time.isAfter(Instant.now().minus(Duration.ofHours(1))) }?.take(48)
    if (hours.isNullOrEmpty()) { Text("No forecast yet. Tap Refresh.", Modifier.padding(16.dp)); return }
    val day = DateTimeFormatter.ofPattern("EEE d", Locale.getDefault())
    val imp = s.settings?.imperial ?: true
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                listOf("Time" to 52, "Score" to 40, "Cloud" to 40, "L" to 26, "M" to 26, "H" to 26, "See" to 30, "Trn" to 30, "Moon" to 40, "Temp" to 36, "Dew" to 34, "Wind" to 36)
                    .forEach { (l, w) -> Text(l, Modifier.width(w.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
            HorizontalDivider()
        }
        items(hours) { h ->
            val z = h.time.atZone(s.zone)
            val isDark = h.sunAlt < -12
            Row(Modifier.padding(horizontal = 8.dp, vertical = 1.dp).background(if (isDark) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant),
                verticalAlignment = Alignment.CenterVertically) {
                Text((if (z.hour == 0) day.format(z) + " " else "") + "%02d".format(z.hour), Modifier.width(52.dp), fontSize = 11.sp)
                Cell("${h.score}", 40, scoreColor(h.score))
                Cell(pct(h.cloudTotal), 40, cloudColor(h.cloudTotal))
                Cell(pct(h.cloudLow), 26, cloudColor(h.cloudLow)); Cell(pct(h.cloudMid), 26, cloudColor(h.cloudMid)); Cell(pct(h.cloudHigh), 26, cloudColor(h.cloudHigh))
                Cell(h.seeing?.toString() ?: "–", 30, idxColor(h.seeing)); Cell(h.transparency?.toString() ?: "–", 30, idxColor(h.transparency))
                Cell(if (h.moonAlt > 0) "${(h.moonIllum * 100).roundToInt()}%" else "–", 40, Color.Transparent)
                Cell(h.tempC?.let { "%.0f°".format(if (imp) it * 9 / 5 + 32 else it) } ?: "–", 36, Color.Transparent)
                Cell(h.dewSpread?.let { "%.0f°".format(if (imp) it * 9 / 5 else it) } ?: "–", 34, if (h.dewRisk) Color(0xFF6A1B9A).let { if (redModeGlobal) Color(0xFF400000) else it } else Color.Transparent)
                Cell(h.windKmh?.let { (if (imp) it / 1.609 else it).roundToInt().toString() } ?: "–", 36, Color.Transparent)
            }
        }
        item {
            Text("Rows shaded = sun above −12°. See/Trn = 7Timer 1 (best) … 8 (worst). Dew = temp − dew point (dew likely under ~4 °F / 2.5 °C). Wind ${if (imp) "mph" else "km/h"}. Cloud % from Open-Meteo.",
                Modifier.padding(8.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
    }
}

private fun idxColor(i: Int?): Color = if (i == null) Color.Transparent else scoreColor(((8 - i) * 100) / 7)

@Composable
private fun Cell(text: String, w: Int, bg: Color) {
    Box(Modifier.width(w.dp).padding(1.dp).background(bg), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 11.sp, color = if (redModeGlobal) Color(0xFFB00000) else Color.White)
    }
}

// ---------------- Targets ----------------

@Composable
internal fun TargetsTab(s: UiState, vm: MainViewModel) {
    val f = s.filters
    val list = remember(s.plans, f, s.settings?.observed) { vm.visible(s) }
    val observed = s.settings?.observed ?: emptyMap()
    var expanded by remember { mutableStateOf<String?>(null) }
    val plan = s.settings?.plan ?: PlanSettings()
    Column {
        Column(Modifier.padding(horizontal = 8.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                s.nights.forEachIndexed { i, _ -> FilterChip(s.nightIndex == i, { vm.selectNight(i) }, { Text(if (i == 0) "Tonight" else "Tomorrow") }) }
                FilterChip(plan.mode == Mode.EAA, { vm.setPlan(plan.copy(mode = if (plan.mode == Mode.EAA) Mode.VISUAL else Mode.EAA)) },
                    { Text(if (plan.mode == Mode.EAA) "EAA" else "Visual") })
                listOf("M" to "Messier", "C" to "Caldwell", "P" to "Planets").forEach { (g, l) ->
                    FilterChip(g in f.groups, { vm.setFilters(f.copy(groups = if (g in f.groups) f.groups - g else f.groups + g)) }, { Text(l) })
                }
                FilterChip(f.hideObserved, { vm.setFilters(f.copy(hideObserved = !f.hideObserved)) }, { Text("Hide logged") })
                FilterChip(f.upNow, { vm.setFilters(f.copy(upNow = !f.upNow)) }, { Text("Up now") })
                FilterChip(!f.hideVeryHard, { vm.setFilters(f.copy(hideVeryHard = !f.hideVeryHard)) }, { Text("Show very hard") })
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Type:", fontSize = 12.sp)
                Kind.entries.forEach { k ->
                    FilterChip(k in f.kinds, { vm.setFilters(f.copy(kinds = if (k in f.kinds) f.kinds - k else f.kinds + k)) }, { Text(k.label, fontSize = 11.sp) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Peak toward:", fontSize = 12.sp)
                OCTANTS.forEachIndexed { i, o ->
                    FilterChip(i in f.octants, { vm.setFilters(f.copy(octants = if (i in f.octants) f.octants - i else f.octants + i)) }, { Text(o, fontSize = 11.sp) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Peak ≥ ${f.minPeakAlt.roundToInt()}°", fontSize = 12.sp, modifier = Modifier.width(80.dp))
                Slider(f.minPeakAlt, { vm.setFilters(f.copy(minPeakAlt = it)) }, valueRange = 0f..80f, steps = 15, modifier = Modifier.weight(1f))
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SortBy.entries.forEach { o -> FilterChip(f.sort == o, { vm.setFilters(f.copy(sort = o)) }, { Text(o.label, fontSize = 11.sp) }) }
            }
            OutlinedTextField(f.query, { vm.setFilters(f.copy(query = it)) }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search (M57, galaxy, Lyra…)") })
            val m = observed.keys.count { it.startsWith("M") }; val c = observed.keys.count { it.startsWith("C") }
            Text("${list.size} targets  ·  logged Messier $m/110, Caldwell $c/109", fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
        }
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.target.id }) { p ->
                TargetRow(p, p.target.id in observed, expanded == p.target.id, s.zone, plan, s.now,
                    s.thumbs[p.target.id]?.asImageBitmap(), onShow = { vm.loadThumb(p.target) },
                    onClick = { expanded = if (expanded == p.target.id) null else p.target.id },
                    onLog = { vm.toggleObserved(p.target.id) })
            }
        }
    }
}

/** Index into the plan's samples for "now", or the first sample (dusk) if the night hasn't started. */
private fun nowIndex(p: TargetPlan, now: Instant): Pair<Int, String>? {
    val ts = p.sampleTimes
    if (ts.isEmpty()) return null
    if (now.isBefore(ts.first())) return 0 to "At dusk"
    if (now.isAfter(ts.last().plus(Duration.ofMinutes(10)))) return null
    return ts.indices.minBy { abs(Duration.between(ts[it], now).toMinutes()) } to "Now"
}

@Composable
private fun TargetRow(
    p: TargetPlan, logged: Boolean, expanded: Boolean, zone: ZoneId, plan: PlanSettings, now: Instant,
    thumb: ImageBitmap?, onShow: () -> Unit, onClick: () -> Unit, onLog: () -> Unit,
) {
    LaunchedEffect(p.target.id) { onShow() }
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    val ni = nowIndex(p, now)
    Card(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                    if (thumb != null) Image(thumb, p.target.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                        colorFilter = if (redModeGlobal) ColorFilter.tint(Color(0xFF900000), BlendMode.Modulate) else null)
                    else Text(if (p.target.group == "P") "●" else "…", color = dim)
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.target.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                    Text(p.target.subtitle + (p.target.mag?.let { "  ·  mag %.1f".format(it) } ?: ""), fontSize = 11.sp, color = dim, maxLines = 1)
                    Text(buildString {
                        append(p.difficulty.label)
                        if (p.target.id != "MOON") append(" · Moon ${p.moonSepDeg.roundToInt()}°")
                        if (plan.mode == Mode.EAA && p.framing != Framing.NA) append(" · ${p.framing.label}")
                    }, fontSize = 11.sp, color = when (p.difficulty) { Difficulty.HARD, Difficulty.VERY_HARD -> MaterialTheme.colorScheme.secondary; else -> dim })
                }
                Box(Modifier.size(34.dp).background(scoreColor(p.bestHourScore)), contentAlignment = Alignment.Center) {
                    Text(p.bestHourScore?.toString() ?: "–", fontSize = 12.sp, color = if (redModeGlobal) Color(0xFFB00000) else Color.White)
                }
                Checkbox(logged, { onLog() })
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ni != null) {
                    val alt = p.altitudes[ni.first]; val az = p.azimuths[ni.first]
                    Compass(az, Modifier.size(44.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.width(92.dp)) {
                        Text("${ni.second} · ${OCTANTS[octantOf(az)]} ${az.roundToInt()}°", fontSize = 10.sp, color = dim)
                        Text("${alt.roundToInt()}°", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            color = if (alt >= plan.minAltAt(az)) MaterialTheme.colorScheme.onSurface else dim)
                    }
                } else {
                    Text("Night over", fontSize = 12.sp, color = dim, modifier = Modifier.width(144.dp))
                }
                Column(Modifier.weight(1f)) {
                    AltitudeCurve(p, plan, ni?.first, Modifier.fillMaxWidth().height(44.dp))
                    Text("Up ${t(p.firstUp, zone)}–${t(p.lastUp, zone)} · peak ${p.maxAlt.roundToInt()}° ${OCTANTS[octantOf(p.azAtMax)]} ${t(p.maxAltAt, zone)}",
                        fontSize = 10.sp, color = dim, maxLines = 1)
                }
            }
            if (expanded) {
                Spacer(Modifier.height(4.dp))
                Text(buildString {
                    append("Score box = forecast score at peak time. ")
                    p.contrast?.let { append("Surface-brightness contrast vs sky %.1f mag/arcsec² (higher is easier). ".format(it)) }
                    p.target.majArcmin?.let { append("Size %.0f′. ".format(it)) }
                    if (plan.mode == Mode.EAA) {
                        val (w, h) = plan.fovArcmin
                        append("Camera FOV %.0f′×%.0f′ at %d mm. ".format(w, h, plan.focalMm))
                    }
                    if (thumb != null) append(Thumbs.ATTRIBUTION + ".")
                }, fontSize = 11.sp, color = dim)
            }
        }
    }
}

/** Small compass dial with a needle pointing at azimuth (N up). */
@Composable
private fun Compass(azDeg: Double, modifier: Modifier) {
    val ring = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    val needle = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val r = size.minDimension / 2
        val c = Offset(size.width / 2, size.height / 2)
        drawCircle(ring, r - 1f, c, style = Stroke(2f))
        drawLine(ring, Offset(c.x, c.y - r), Offset(c.x, c.y - r + 6f), strokeWidth = 3f)
        val a = Math.toRadians(azDeg)
        val tip = Offset(c.x + (r - 4f) * sin(a).toFloat(), c.y - (r - 4f) * cos(a).toFloat())
        drawLine(needle, c, tip, strokeWidth = 4f)
        drawCircle(needle, 4f, tip)
    }
}

/** Altitude through the dark window: object (primary), horizon profile (secondary), optional "now" marker. */
@Composable
private fun AltitudeCurve(p: TargetPlan, plan: PlanSettings, nowIdx: Int?, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val horizon = MaterialTheme.colorScheme.secondary
    Canvas(modifier.background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f))) {
        val n = p.altitudes.size
        if (n < 2) return@Canvas
        fun x(i: Int) = size.width * i / (n - 1)
        fun y(a: Double) = size.height * (1f - (a.coerceIn(0.0, 90.0) / 90.0).toFloat())
        val hp = Path(); val ap = Path()
        for (i in 0 until n) {
            val hy = y(plan.minAltAt(p.azimuths[i])); val ay = y(p.altitudes[i])
            if (i == 0) { hp.moveTo(x(i), hy); ap.moveTo(x(i), ay) } else { hp.lineTo(x(i), hy); ap.lineTo(x(i), ay) }
        }
        drawPath(hp, horizon, style = Stroke(width = 2f))
        drawPath(ap, line, style = Stroke(width = 4f))
        if (nowIdx != null) {
            drawLine(line.copy(alpha = 0.4f), Offset(x(nowIdx), 0f), Offset(x(nowIdx), size.height))
            drawCircle(line, 6f, Offset(x(nowIdx), y(p.altitudes[nowIdx])))
        }
    }
}

// ---------------- Settings ----------------

@Composable
private fun SettingsDialog(s: UiState, vm: MainViewModel, onDismiss: () -> Unit, onSave: (PlanSettings, Double?, Double?, String) -> Unit, onGps: () -> Unit) {
    val cur = s.settings!!.plan
    val loc = s.settings.location
    var lat by remember { mutableStateOf(loc?.lat?.toString() ?: "") }
    var lon by remember { mutableStateOf(loc?.lon?.toString() ?: "") }
    var label by remember { mutableStateOf(loc?.label ?: "") }
    var bortle by remember { mutableStateOf(cur.bortle.toFloat()) }
    var horizon by remember { mutableStateOf(cur.horizon) }
    var aperture by remember { mutableStateOf(cur.apertureMm.toString()) }
    var focal by remember { mutableStateOf(cur.focalMm.toString()) }
    var sw by remember { mutableStateOf(cur.sensorWmm.toString()) }
    var sh by remember { mutableStateOf(cur.sensorHmm.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val p = cur.copy(
                    bortle = bortle.roundToInt(), horizon = horizon,
                    apertureMm = aperture.toIntOrNull() ?: cur.apertureMm, focalMm = focal.toIntOrNull() ?: cur.focalMm,
                    sensorWmm = sw.toDoubleOrNull() ?: cur.sensorWmm, sensorHmm = sh.toDoubleOrNull() ?: cur.sensorHmm,
                )
                val a = lat.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                val o = lon.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                val changed = a != loc?.lat || o != loc?.lon || label != loc?.label
                onSave(p, if (changed) a else null, if (changed) o else null, label)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Setup") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Location", fontWeight = FontWeight.Bold)
                CoordFields(lat, lon, { lat = it }, { lon = it })
                OutlinedTextField(label, { label = it }, label = { Text("Site name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = onGps, modifier = Modifier.fillMaxWidth()) { Text("Use GPS") }
                HorizontalDivider()
                Text("Sky: Bortle ${bortle.roundToInt()}", fontWeight = FontWeight.Bold)
                Slider(bortle, { bortle = it }, valueRange = 1f..9f, steps = 7)
                Text("Look up your site's Bortle class on a light-pollution map (e.g. lightpollutionmap.info).", fontSize = 11.sp)
                HorizontalDivider()
                Text("Horizon: minimum altitude by direction", fontWeight = FontWeight.Bold)
                OCTANTS.forEachIndexed { i, o ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$o ${horizon[i].roundToInt()}°", Modifier.width(64.dp), fontSize = 12.sp)
                        Slider(horizon[i].toFloat(), { v -> horizon = horizon.toMutableList().also { it[i] = v.roundToInt().toDouble() } },
                            valueRange = 0f..60f, modifier = Modifier.weight(1f))
                    }
                }
                HorizontalDivider()
                Text("Scope / camera", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Aperture mm", aperture, Modifier.weight(1f)) { aperture = it }
                    NumField("Focal mm", focal, Modifier.weight(1f)) { focal = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Sensor W mm", sw, Modifier.weight(1f)) { sw = it }
                    NumField("Sensor H mm", sh, Modifier.weight(1f)) { sh = it }
                }
                Text("Sensor size is used in EAA mode to say whether a target fits the frame.", fontSize = 11.sp)
                HorizontalDivider()
                Text("Display", fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("°F · mph", Modifier.weight(1f)); Switch(s.settings.imperial, { vm.setImperial(it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto red mode (astronomical dark)", Modifier.weight(1f)); Switch(s.settings.autoRed, { vm.setAutoRed(it) })
                }
                HorizontalDivider()
                Text("Offline previews", fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { vm.prefetchThumbs() }, modifier = Modifier.fillMaxWidth()) { Text("Download all previews (~2–3 MB)") }
                s.prefetch?.let { Text(it, fontSize = 11.sp) }
                Text(Thumbs.ATTRIBUTION, fontSize = 11.sp)
            }
        },
    )
}

@Composable
private fun NumField(label: String, v: String, modifier: Modifier, onChange: (String) -> Unit) =
    OutlinedTextField(v, onChange, label = { Text(label, fontSize = 11.sp) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))

// ---------------- helpers ----------------

private val HM = DateTimeFormatter.ofPattern("HH:mm")
private fun t(i: Instant?, zone: ZoneId): String = i?.atZone(zone)?.format(HM) ?: "—"
private fun pct(v: Int?) = v?.toString() ?: "–"
private fun ago(i: Instant): String {
    val m = Duration.between(i, Instant.now()).toMinutes()
    return when { m < 1 -> "just now"; m < 60 -> "${m}m ago"; m < 48 * 60 -> "${m / 60}h ago"; else -> "${m / 1440}d ago" }
}
