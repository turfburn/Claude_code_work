package dev.skyplanner.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import dev.skyplanner.data.Agreement
import dev.skyplanner.data.Bortle
import dev.skyplanner.data.HorizonPresets
import dev.skyplanner.data.DewLevel
import dev.skyplanner.data.Forecasts
import dev.skyplanner.data.NightSummary
import dev.skyplanner.data.Summary
import dev.skyplanner.data.Verdict
import dev.skyplanner.data.seeingArcsec
import dev.skyplanner.data.seeingWord
import dev.skyplanner.data.transparencyWord
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import dev.skyplanner.data.Kind
import dev.skyplanner.data.Thumbs
import dev.skyplanner.data.Wiki
import dev.skyplanner.data.Target
import androidx.compose.ui.platform.LocalUriHandler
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
import androidx.compose.material3.CircularProgressIndicator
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

internal val normalScheme = luxScheme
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
    if (score == null) return Lux.slate
    if (redModeGlobal) return Color(0.08f + 0.55f * score.coerceIn(0, 100) / 100f, 0f, 0f)
    return when {
        score >= 70 -> Lux.sage; score >= 50 -> Lux.moss; score >= 30 -> Lux.amber
        score >= 10 -> Lux.clay; else -> Lux.slate
    }
}

/** Text colour that reads on a [scoreColor] fill. */
private fun scoreText(score: Int?): Color = when {
    redModeGlobal -> Color(0xFFB00000)
    score != null && score >= 30 -> Lux.ink
    else -> Lux.ivory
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

    MaterialTheme(colorScheme = if (red) redScheme else normalScheme, typography = luxTypography) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding()) {
                Header(s, onSettings = { showSettings = true }, onRefresh = vm::refresh, onRed = { vm.setRedMode(!(s.settings?.redMode ?: false)) }, red = red)
                if (s.loading || s.planning) LinearProgressIndicator(Modifier.fillMaxWidth())
                s.message?.let { Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary) }
                if (s.settings?.location == null) {
                    FirstRun(onGps = { permLauncher.launch(locationPermissions) }, onManual = { lat, lon, l -> vm.setManualLocation(lat, lon, l) })
                    return@Column
                }
                PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent,
                    divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline) }) {
                    listOf("Tonight", "Forecast", "Targets").forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, letterSpacing = 0.5.sp) },
                            selectedContentColor = MaterialTheme.colorScheme.primary,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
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
    Row(Modifier.fillMaxWidth().background(if (red) androidx.compose.ui.graphics.SolidColor(Color.Black) else headerBrush)
        .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (loc != null) Eyebrow(loc.label + (s.forecast?.fetchedAt?.let { " · ${ago(it)}" } ?: ""), red = red)
            Text("Sky Planner", style = SerifTitle, fontSize = 24.sp, maxLines = 1)
        }
        val pad = PaddingValues(horizontal = 8.dp)
        TextButton(onClick = onRed, contentPadding = pad) { Text(if (red) "Normal" else "Red", fontSize = 14.sp) }
        TextButton(onClick = onRefresh, contentPadding = pad) { Text("Refresh", fontSize = 14.sp) }
        TextButton(onClick = onSettings, contentPadding = pad) { Text("Setup", fontSize = 14.sp) }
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

private fun verdictColor(v: Verdict): Color = if (redModeGlobal) when (v) {
    Verdict.GO -> Color(0xFF7F0000); Verdict.MAYBE -> Color(0xFF4A0000); else -> Color(0xFF200000)
} else when (v) {
    Verdict.GO -> Lux.sage; Verdict.MAYBE -> Lux.amber; Verdict.POOR -> Lux.slate; Verdict.NO_DATA -> Lux.slate
}

@Composable
internal fun TonightTab(s: UiState) {
    val hours = s.forecast?.hours ?: emptyList()
    val imp = s.settings?.imperial ?: true
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        s.nights.forEachIndexed { i, n ->
            NightCard(if (i == 0) "Tonight" else "Tomorrow night", n, Summary.build(n, hours, s.zone, imp), s.zone)
        }
        if (hours.isNotEmpty()) {
            Text("Next 48 hours", fontWeight = FontWeight.Bold)
            ScoreStrip(hours.filter { it.time.isAfter(s.now.minus(Duration.ofHours(1))) }.take(48), s.zone)
            Text("Each bar is one hour's observing score: green worth going out, grey not. Details on the Forecast tab.",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
        s.forecast?.let {
            Text(
                "Sources: Open-Meteo (clouds from GFS, ECMWF, ICON and GEM models; temperature, dew, wind) · " +
                    "7Timer ASTRO (seeing, transparency)" +
                    listOfNotNull(it.sevenTimerError, it.modelsError).joinToString("") { e -> "\n$e" },
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun NightCard(title: String, n: NightEvents, sum: NightSummary, zone: ZoneId) {
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    LuxCard(Modifier.fillMaxWidth(), red = redModeGlobal, accent = sum.verdict == Verdict.GO) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow(title, Modifier.weight(1f), red = redModeGlobal)
                Box(Modifier.clip(RoundedCornerShape(50)).background(verdictColor(sum.verdict)).padding(horizontal = 12.dp, vertical = 3.dp)) {
                    Text(sum.verdict.label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
                        color = if (redModeGlobal) Color(0xFFB00000) else if (sum.verdict == Verdict.POOR || sum.verdict == Verdict.NO_DATA) Lux.ivory else Lux.ink)
                }
            }
            Text(sum.headline, style = SerifTitle, fontSize = 20.sp, lineHeight = 26.sp)
            sum.lines.forEach { line ->
                Row { Text("·  ", fontSize = 14.sp, color = MaterialTheme.colorScheme.primary); Text(line, fontSize = 14.sp, lineHeight = 20.sp) }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
            Text("Dark (${n.darkness}) ${t(n.darkStart, zone)}–${t(n.darkEnd, zone)}  ·  sunset ${t(n.sunset, zone)}, sunrise ${t(n.sunrise, zone)}",
                fontSize = 12.sp, color = dim)
            Text("Moon ${(n.moonIllumination * 100).roundToInt()}% ${if (n.moonWaxing) "waxing" else "waning"}  ·  rises ${t(n.moonrise, zone)}, sets ${t(n.moonset, zone)}",
                fontSize = 12.sp, color = dim)
        }
    }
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

private fun wordColor(word: String): Color = when (word) {
    "Excellent", "Good" -> if (redModeGlobal) Color(0xFFB00000) else Lux.sage
    "OK" -> if (redModeGlobal) Color(0xFF800000) else Lux.amber
    "Poor" -> if (redModeGlobal) Color(0xFF500000) else Lux.clay
    else -> Color.Gray
}

private val COLS = listOf("Time" to 0.9f, "Score" to 0.85f, "Clouds" to 1.9f, "Seeing" to 1.05f, "Air" to 0.85f, "Moon" to 0.8f, "Dew" to 0.8f, "Wind" to 0.75f)

@Composable
internal fun ForecastTab(s: UiState) {
    val hours = s.forecast?.hours?.filter { it.time.isAfter(s.now.minus(Duration.ofHours(1))) }?.take(48)
    if (hours.isNullOrEmpty()) { Text("No forecast yet. Tap Refresh.", Modifier.padding(16.dp)); return }
    val dayFmt = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.getDefault())
    val imp = s.settings?.imperial ?: true
    var open by remember { mutableStateOf<Instant?>(null) }
    var help by rememberSaveable { mutableStateOf(false) }
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    val bg = MaterialTheme.colorScheme.background
    Column(Modifier.fillMaxSize()) {
    // Fixed: guide toggle + column headers stay put while the hours scroll underneath.
    Row(Modifier.fillMaxWidth().clickable { help = !help }.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(if (help) "Hide guide ▲" else "How to read this ▼", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.weight(1f))
        Text("Tap an hour for details", fontSize = 11.sp, color = dim)
    }
    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        COLS.forEach { (l, w) -> Text(l, Modifier.weight(w), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    }
    HorizontalDivider()
    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        if (help) item {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf(
                    "Score: 0–100, how worthwhile the hour is. Mostly cloud, then darkness and Moon, then seeing, air and wind. Twilight/daylight hours are near 0 (shaded rows).",
                    "Clouds: average of 4 weather models. ✓ models agree · ≈ differ · ! disagree (treat as uncertain). Tap for each model and low/mid/high layers. High cloud alone is thin cirrus: OK for bright targets, bad for galaxies.",
                    "Seeing: how steady the air is (7Timer). Matters for planets, Moon and doubles at high power; much less for deep sky.",
                    "Air: transparency, how clear/haze-free the air is. Matters most for faint galaxies and nebulae.",
                    "Moon: % lit when it's above the horizon; – means it's down.",
                    "Dew: chance of dew on your optics (air temperature close to dew point).",
                    "Wind: sustained, ${if (imp) "mph" else "km/h"}.",
                ).forEach { Text(it, fontSize = 12.sp) }
            }
            HorizontalDivider()
        }
        var lastDay: java.time.LocalDate? = null
        hours.forEach { h ->
            val z = h.time.atZone(s.zone)
            if (z.toLocalDate() != lastDay) {
                lastDay = z.toLocalDate()
                stickyHeader(key = "d" + lastDay) {
                    Text(dayFmt.format(z), Modifier.fillMaxWidth().background(bg).padding(start = 8.dp, top = 10.dp, bottom = 4.dp), style = SerifTitle, fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            item(key = h.time.toEpochMilli()) {
                HourRow(h, s.zone, imp, open == h.time) { open = if (open == h.time) null else h.time }
            }
        }
        item {
            Text("Clouds: Open-Meteo (GFS, ECMWF, ICON, GEM). Seeing/air: 7Timer ASTRO, 3-hourly.",
                Modifier.padding(8.dp), fontSize = 11.sp, color = dim)
        }
    }
    }
}

@Composable
private fun HourRow(h: HourForecast, zone: ZoneId, imp: Boolean, expanded: Boolean, onClick: () -> Unit) {
    val z = h.time.atZone(zone)
    val isDark = h.sunAlt < -12
    val fg = if (redModeGlobal) Color(0xFFB00000) else Color.White
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)
        .background(if (isDark) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant)
        .padding(horizontal = 8.dp, vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(DateTimeFormatter.ofPattern("h a", Locale.US).format(z).lowercase(), Modifier.weight(COLS[0].second), fontSize = 12.sp, maxLines = 1)
            Box(Modifier.weight(COLS[1].second).padding(end = 6.dp).clip(RoundedCornerShape(6.dp)).background(scoreColor(h.score)), contentAlignment = Alignment.Center) {
                Text("${h.score}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = scoreText(h.score))
            }
            Row(Modifier.weight(COLS[2].second), verticalAlignment = Alignment.CenterVertically) {
                CloudBar(h.cloud, Modifier.weight(1f).height(12.dp))
                Text(" ${h.cloud ?: "–"}%", fontSize = 11.sp, modifier = Modifier.width(36.dp), maxLines = 1)
                val (sym, col) = when (h.agreement) {
                    Agreement.AGREE -> "✓" to Lux.sage; Agreement.MIXED -> "≈" to Lux.amber
                    Agreement.DISAGREE -> "!" to Lux.clay; Agreement.UNKNOWN -> "" to Lux.mist
                }
                Text(sym, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (redModeGlobal) fg else col, modifier = Modifier.width(12.dp))
            }
            val sw = seeingWord(h.seeing); val tw = transparencyWord(h.transparency)
            Text(sw, Modifier.weight(COLS[3].second), fontSize = 11.sp, color = wordColor(sw), maxLines = 1)
            Text(tw, Modifier.weight(COLS[4].second), fontSize = 11.sp, color = wordColor(tw), maxLines = 1)
            Text(if (h.moonAlt > 0) "${(h.moonIllum * 100).roundToInt()}%" else "–", Modifier.weight(COLS[5].second), fontSize = 11.sp)
            Text(when (h.dewLevel) { DewLevel.LIKELY -> "Likely"; DewLevel.POSSIBLE -> "Maybe"; DewLevel.NONE -> "–"; DewLevel.UNKNOWN -> "?" },
                Modifier.weight(COLS[6].second), fontSize = 11.sp, maxLines = 1,
                color = when (h.dewLevel) { DewLevel.LIKELY -> wordColor("Poor"); DewLevel.POSSIBLE -> wordColor("OK"); else -> MaterialTheme.colorScheme.onSurface })
            Text(h.windKmh?.let { (if (imp) it / 1.609 else it).roundToInt().toString() } ?: "–", Modifier.weight(COLS[7].second), fontSize = 11.sp)
        }
        if (expanded) {
            val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            Column(Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (h.modelClouds.isNotEmpty()) Text(
                    "Cloud by model: " + Forecasts.MODELS.mapIndexed { i, m -> "${m.second} ${h.modelClouds.getOrNull(i)?.let { "$it%" } ?: "–"}" }.joinToString(" · ") +
                        (if (h.agreement != Agreement.UNKNOWN) "  (${h.agreement.label})" else ""), fontSize = 12.sp, color = dim)
                Text("Cloud layers (default model): low ${pct(h.cloudLow)}% · mid ${pct(h.cloudMid)}% · high ${pct(h.cloudHigh)}%", fontSize = 12.sp, color = dim)
                Text("Seeing ${seeingArcsec(h.seeing)} (7Timer ${h.seeing ?: "–"}/8) · transparency ${h.transparency ?: "–"}/8 (1 = clearest)", fontSize = 12.sp, color = dim)
                Text(buildString {
                    h.tempC?.let { append("Temp ${deg(it, imp)}") }
                    h.dewPointC?.let { append(" · dew point ${deg(it, imp)}") }
                    h.humidity?.let { append(" · humidity $it%") }
                    h.gustKmh?.let { append(" · gusts ${(if (imp) it / 1.609 else it).roundToInt()} ${if (imp) "mph" else "km/h"}") }
                    h.precipProb?.let { append(" · rain/snow $it%") }
                }, fontSize = 12.sp, color = dim)
                Text("Sun ${h.sunAlt.roundToInt()}° · Moon ${h.moonAlt.roundToInt()}°", fontSize = 12.sp, color = dim)
            }
        }
    }
}

private fun deg(c: Double, imp: Boolean) = if (imp) "${(c * 9 / 5 + 32).roundToInt()} °F" else "${c.roundToInt()} °C"

@Composable
private fun CloudBar(pctVal: Int?, modifier: Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.clip(RoundedCornerShape(6.dp)).background(if (redModeGlobal) Color(0xFF100000) else Lux.skyTrack)) {
        val f = ((pctVal ?: 0) / 100f).coerceIn(0f, 1f)
        drawRect(if (redModeGlobal) Color(0xFF600000) else Lux.cloud, size = size.copy(width = size.width * f))
        if (pctVal == null) drawRect(track)
    }
}

// ---------------- Targets ----------------

@Composable
internal fun TargetsTab(s: UiState, vm: MainViewModel) {
    val f = s.filters
    val list = remember(s.plans, f, s.settings?.observed) { vm.visible(s) }
    val observed = s.settings?.observed ?: emptyMap()
    var expanded by remember { mutableStateOf<String?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val plan = s.settings?.plan ?: PlanSettings()
    val defaults = TargetFilters()
    val active = listOf(
        f.groups != defaults.groups, f.kinds.isNotEmpty(), f.hideObserved, f.upNow, !f.hideVeryHard,
        f.octants.isNotEmpty(), f.minPeakAlt > 0f, f.sort != defaults.sort,
    ).count { it }
    Column {
        Column(Modifier.padding(horizontal = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                s.nights.forEachIndexed { i, _ -> FilterChip(s.nightIndex == i, { vm.selectNight(i) }, { Text(if (i == 0) "Tonight" else "Tomorrow") }) }
                FilterChip(plan.mode == Mode.EAA, { vm.setPlan(plan.copy(mode = if (plan.mode == Mode.EAA) Mode.VISUAL else Mode.EAA)) },
                    { Text(if (plan.mode == Mode.EAA) "EAA" else "Visual") })
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { showFilters = !showFilters }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text(if (active > 0) "Filters ($active)" else "Filters", fontSize = 13.sp)
                }
            }
            if (showFilters) FilterPanel(f, vm, onReset = { vm.setFilters(defaults.copy(query = f.query)) })
            OutlinedTextField(f.query, { vm.setFilters(f.copy(query = it)) }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search (M57, galaxy, Lyra…)") })
            val m = observed.keys.count { it.startsWith("M") }; val c = observed.keys.count { it.startsWith("C") }
            Text("${list.size} targets · ${f.sort.label.lowercase()}  ·  logged Messier $m/110, Caldwell $c/109",
                fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.target.id }) { p ->
                TargetRow(p, p.target.id in observed, expanded == p.target.id, s.zone, plan, s.now,
                    s.thumbs[p.target.id]?.asImageBitmap(), s.wiki[p.target.id], onAbout = { vm.loadWiki(p.target.id) },
                    onShow = { vm.loadThumb(p.target) },
                    onClick = { expanded = if (expanded == p.target.id) null else p.target.id },
                    onLog = { vm.toggleObserved(p.target.id) })
            }
        }
    }
}


@Composable
private fun FilterPanel(f: TargetFilters, vm: MainViewModel, onReset: () -> Unit) {
    @Composable
    fun Label(t: String) = Eyebrow(t, Modifier.padding(top = 10.dp, bottom = 2.dp), red = redModeGlobal)
    LuxCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), red = redModeGlobal) {
        Column(Modifier.padding(12.dp)) {
            Label("Sort")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SortBy.entries.forEach { o -> FilterChip(f.sort == o, { vm.setFilters(f.copy(sort = o)) }, { Text(o.label, fontSize = 12.sp) }) }
            }
            Label("Catalogs")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("M" to "Messier", "C" to "Caldwell", "P" to "Planets & Moon").forEach { (g, l) ->
                    FilterChip(g in f.groups, { vm.setFilters(f.copy(groups = if (g in f.groups) f.groups - g else f.groups + g)) }, { Text(l, fontSize = 12.sp) })
                }
            }
            Label("Type (none selected = all)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Kind.entries.filter { it != Kind.SOLAR }.forEach { k ->
                    FilterChip(k in f.kinds, { vm.setFilters(f.copy(kinds = if (k in f.kinds) f.kinds - k else f.kinds + k)) }, { Text(k.label, fontSize = 12.sp) })
                }
            }
            Label("Show")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(f.hideObserved, { vm.setFilters(f.copy(hideObserved = !f.hideObserved)) }, { Text("Only not yet logged", fontSize = 12.sp) })
                FilterChip(f.upNow, { vm.setFilters(f.copy(upNow = !f.upNow)) }, { Text("Up right now", fontSize = 12.sp) })
                FilterChip(!f.hideVeryHard, { vm.setFilters(f.copy(hideVeryHard = !f.hideVeryHard)) }, { Text("Include very hard", fontSize = 12.sp) })
            }
            Label("Highest point is toward (none = any)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OCTANTS.forEachIndexed { i, o ->
                    FilterChip(i in f.octants, { vm.setFilters(f.copy(octants = if (i in f.octants) f.octants - i else f.octants + i)) }, { Text(o, fontSize = 12.sp) })
                }
            }
            Label("Gets at least ${f.minPeakAlt.roundToInt()}° high")
            Slider(f.minPeakAlt, { vm.setFilters(f.copy(minPeakAlt = it)) }, valueRange = 0f..80f, steps = 7)
            TextButton(onClick = onReset) { Text("Reset filters") }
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
    thumb: ImageBitmap?, about: Result<Wiki.Article>?, onAbout: () -> Unit,
    onShow: () -> Unit, onClick: () -> Unit, onLog: () -> Unit,
) {
    LaunchedEffect(p.target.id) { onShow() }
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    val ni = nowIndex(p, now)
    LuxCard(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp).clickable(onClick = onClick), red = redModeGlobal) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                    if (thumb != null) Image(thumb, p.target.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                        colorFilter = if (redModeGlobal) ColorFilter.tint(Color(0xFF900000), BlendMode.Modulate) else null)
                    else Text(if (p.target.group == "P") "●" else "…", color = dim)
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f).padding(end = 6.dp)) {
                    Text(p.target.title, style = SerifTitle, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(p.target.subtitle, fontSize = 11.sp, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(buildString {
                        append(p.difficulty.label)
                        p.target.mag?.let { if (p.target.id != "MOON") append(" · mag %.1f".format(it)) }
                        if (p.target.id != "MOON") append(" · Moon ${p.moonSepDeg.roundToInt()}°")
                        if (plan.mode == Mode.EAA && p.framing != Framing.NA) append(" · ${p.framing.label}")
                    }, fontSize = 11.sp, color = when (p.difficulty) { Difficulty.HARD, Difficulty.VERY_HARD -> MaterialTheme.colorScheme.secondary; else -> dim })
                }
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(scoreColor(p.bestHourScore)), contentAlignment = Alignment.Center) {
                    Text(p.bestHourScore?.toString() ?: "–", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scoreText(p.bestHourScore))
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
                    p.target.majArcmin?.let { append("Size ${sizeText(it)}. ") }
                    if (plan.mode == Mode.EAA) {
                        val (w, h) = plan.fovArcmin
                        append("Camera FOV %.0f′×%.0f′ at %d mm. ".format(w, h, plan.focalMm))
                    }
                    if (thumb != null) append(Thumbs.ATTRIBUTION + ".")
                }, fontSize = 11.sp, color = dim)
                AboutFold(p.target, about, onAbout)
            }
        }
    }
}

/**
 * Second fold inside an expanded target: background, history and story from the object's
 * Wikipedia article. Each section shows its first paragraph; tap to read the rest.
 */
@Composable
private fun AboutFold(target: Target, about: Result<Wiki.Article>?, onLoad: () -> Unit) {
    var open by rememberSaveable(target.id) { mutableStateOf(false) }
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    val accent = MaterialTheme.colorScheme.primary
    LaunchedEffect(open) { if (open) onLoad() }
    Spacer(Modifier.height(6.dp))
    HorizontalDivider(color = accent.copy(alpha = 0.25f))
    Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("History & story", style = SerifTitle, fontSize = 15.sp, color = accent)
        Spacer(Modifier.weight(1f))
        Text(if (open) "▲" else "▼", fontSize = 12.sp, color = accent)
    }
    if (!open) return
    when {
        about == null -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Text("  Loading from Wikipedia…", fontSize = 12.sp, color = dim)
        }
        about.isFailure -> Column {
            Text("Couldn't load: ${about.exceptionOrNull()?.message ?: "network error"}", fontSize = 12.sp, color = dim)
            TextButton(onClick = onLoad) { Text("Try again") }
        }
        else -> ArticleBody(about.getOrThrow())
    }
}

@Composable
internal fun ArticleBody(a: Wiki.Article) {
    val dim = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    val body = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
    var leadAll by remember(a.title) { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val lead = if (leadAll) a.lead else a.lead.take(2)
        lead.forEach { Text(it, fontSize = 13.sp, lineHeight = 19.sp, color = body) }
        if (a.lead.size > 2) Text(if (leadAll) "Less" else "More…", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { leadAll = !leadAll }.padding(vertical = 2.dp))
        Wiki.Group.entries.forEach { g ->
            val secs = a.group(g)
            if (secs.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Eyebrow(g.label)
                secs.forEach { sec -> ArticleSection(sec, body, dim) }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text("From Wikipedia, “${a.title}” (${Wiki.LICENSE}) · Open full article ↗", fontSize = 11.sp, color = dim,
            modifier = Modifier.clickable { runCatching { uri.openUri(a.url) } }.padding(vertical = 4.dp))
    }
}

@Composable
private fun ArticleSection(sec: Wiki.Section, body: Color, dim: Color) {
    var all by remember(sec.title) { mutableStateOf(false) }
    val first = sec.paras.indexOfFirst { !it.subheading }
    val shown = if (all) sec.paras else listOf(sec.paras[first])
    val more = sec.paras.size > first + 1 || sec.paras[first].text.length > 220
    Column(Modifier.fillMaxWidth().then(if (more) Modifier.clickable { all = !all } else Modifier)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(sec.title, style = SerifTitle, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (more) Text(if (all) "▲" else "▼", fontSize = 11.sp, color = dim)
        }
        shown.forEach { p ->
            if (p.subheading) Text(p.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = dim, modifier = Modifier.padding(top = 4.dp))
            else Text(p.text, fontSize = 13.sp, lineHeight = 19.sp, color = body, modifier = Modifier.padding(top = 2.dp),
                maxLines = if (all) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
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
internal fun SettingsDialog(s: UiState, vm: MainViewModel, onDismiss: () -> Unit, onSave: (PlanSettings, Double?, Double?, String) -> Unit, onGps: () -> Unit) {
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
        title = { Text("Your setup", style = SerifTitle, fontSize = 24.sp) },
        containerColor = if (redModeGlobal) Color(0xFF0C0000) else Lux.night,
        shape = RoundedCornerShape(24.dp),
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow("Location", red = redModeGlobal)
                CoordFields(lat, lon, { lat = it }, { lon = it })
                OutlinedTextField(label, { label = it }, label = { Text("Site name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = onGps, modifier = Modifier.fillMaxWidth()) { Text("Use GPS") }
                HorizontalDivider()
                Eyebrow("Sky darkness", red = redModeGlobal)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Bortle.quick.forEach { (name, cls) ->
                        FilterChip(bortle.roundToInt() == cls, { bortle = cls.toFloat() }, { Text(name, fontSize = 12.sp) })
                    }
                }
                Text(Bortle.describe(bortle.roundToInt()), fontSize = 13.sp)
                Slider(bortle, { bortle = it }, valueRange = 1f..9f, steps = 7)
                Text("Fine-tune with the slider. Exact class for your site: a light-pollution map such as lightpollutionmap.info.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Eyebrow("Horizon", red = redModeGlobal)
                val detected = HorizonPresets.detect(horizon)
                Text("What can you see down to?", fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizonPresets.bases.forEach { (name, alt) ->
                        FilterChip(detected?.first == alt, {
                            horizon = HorizonPresets.build(alt, detected?.second ?: emptySet())
                        }, { Text("$name ${alt.roundToInt()}°", fontSize = 12.sp) })
                    }
                }
                Text("Trees or buildings (raises that side to ${HorizonPresets.BLOCKED_ALT.roundToInt()}°):", fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizonPresets.quadrants.forEach { (q, _) ->
                        val on = detected?.second?.contains(q) == true
                        FilterChip(on, {
                            val base = detected?.first ?: (horizon.minOrNull() ?: 25.0)
                            val blocked = (detected?.second ?: emptySet()).let { if (on) it - q else it + q }
                            horizon = HorizonPresets.build(base, blocked)
                        }, { Text(when (q) { "N" -> "North"; "E" -> "East"; "S" -> "South"; else -> "West" }, fontSize = 12.sp) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HorizonDiagram(horizon, Modifier.size(132.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(if (detected == null) "Custom profile" else "Shaded = sky hidden from you. Centre is straight up.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                var fine by remember { mutableStateOf(false) }
                TextButton(onClick = { fine = !fine }) { Text(if (fine) "Hide fine-tuning ▲" else "Fine-tune each direction ▼", fontSize = 13.sp) }
                if (fine) OCTANTS.forEachIndexed { i, o ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$o ${horizon[i].roundToInt()}°", Modifier.width(64.dp), fontSize = 12.sp)
                        Slider(horizon[i].toFloat(), { v -> horizon = horizon.toMutableList().also { it[i] = v.roundToInt().toDouble() } },
                            valueRange = 0f..60f, modifier = Modifier.weight(1f))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Eyebrow("Scope / camera", red = redModeGlobal)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Aperture mm", aperture, Modifier.weight(1f)) { aperture = it }
                    NumField("Focal mm", focal, Modifier.weight(1f)) { focal = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Sensor W mm", sw, Modifier.weight(1f)) { sw = it }
                    NumField("Sensor H mm", sh, Modifier.weight(1f)) { sh = it }
                }
                Text("Sensor size is used in EAA mode to say whether a target fits the frame.", fontSize = 11.sp)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Eyebrow("Display", red = redModeGlobal)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("°F · mph", Modifier.weight(1f)); Switch(s.settings.imperial, { vm.setImperial(it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto red mode (astronomical dark)", Modifier.weight(1f)); Switch(s.settings.autoRed, { vm.setAutoRed(it) })
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Eyebrow("Offline previews", red = redModeGlobal)
                OutlinedButton(onClick = { vm.prefetchThumbs() }, modifier = Modifier.fillMaxWidth()) { Text("Download previews + articles for offline") }
                s.prefetch?.let { Text(it, fontSize = 11.sp) }
                Text(Thumbs.ATTRIBUTION, fontSize = 11.sp)
            }
        },
    )
}

/**
 * Polar view of the horizon profile: rim = horizon, centre = zenith, north up, east right
 * (as on a map). The shaded band in each 45° sector is sky below that direction's minimum altitude.
 */
@Composable
internal fun HorizonDiagram(profile: List<Double>, modifier: Modifier) {
    val blocked = if (redModeGlobal) Color(0xFF300000) else Lux.slate
    val sky = if (redModeGlobal) Color(0xFF0C0000) else Lux.skyTrack
    val ring = if (redModeGlobal) Color(0xFF600000) else Lux.goldDim
    val label = if (redModeGlobal) Color(0xFFB00000) else Lux.gold
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val r = size.minDimension / 2
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(blocked, r, c)
            val path = Path()
            for (i in 0 until 8) {
                val rr = r * (1f - (profile[i] / 90.0).toFloat().coerceIn(0f, 1f))
                val start = i * 45f - 22.5f - 90f
                path.arcTo(androidx.compose.ui.geometry.Rect(c, rr), start, 45f, forceMoveTo = i == 0)
            }
            path.close()
            drawPath(path, sky)
            listOf(30.0, 60.0).forEach { alt -> drawCircle(ring.copy(alpha = 0.35f), r * (1f - (alt / 90.0).toFloat()), c, style = Stroke(1f)) }
            drawCircle(ring, r, c, style = Stroke(1.5f))
        }
        Text("N", Modifier.align(Alignment.TopCenter), fontSize = 10.sp, color = label)
        Text("S", Modifier.align(Alignment.BottomCenter), fontSize = 10.sp, color = label)
        Text("E", Modifier.align(Alignment.CenterEnd), fontSize = 10.sp, color = label)
        Text("W", Modifier.align(Alignment.CenterStart), fontSize = 10.sp, color = label)
    }
}

@Composable
private fun NumField(label: String, v: String, modifier: Modifier, onChange: (String) -> Unit) =
    OutlinedTextField(v, onChange, label = { Text(label, fontSize = 11.sp) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))

// ---------------- helpers ----------------

private val HM = DateTimeFormatter.ofPattern("h:mma", Locale.US)
/** Compact 12-hour time, e.g. "6:12pm", matching the summary text. */
private fun t(i: Instant?, zone: ZoneId): String = i?.atZone(zone)?.format(HM)?.lowercase() ?: "—"
private fun pct(v: Int?) = v?.toString() ?: "–"
/** Arcminutes, keeping a decimal (or arcseconds) for small objects so 0.3′ doesn't print as 0′. */
internal fun sizeText(arcmin: Double): String = when {
    arcmin < 1.0 -> "${(arcmin * 60).roundToInt()}″"
    arcmin < 10.0 -> "%.1f′".format(Locale.US, arcmin)
    else -> "${arcmin.roundToInt()}′"
}
private fun ago(i: Instant): String {
    val m = Duration.between(i, Instant.now()).toMinutes()
    return when { m < 1 -> "just now"; m < 60 -> "${m}m ago"; m < 48 * 60 -> "${m / 60}h ago"; else -> "${m / 1440}d ago" }
}
