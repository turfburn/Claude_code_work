package dev.skyplanner

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.skyplanner.astro.Night
import dev.skyplanner.astro.Observer
import dev.skyplanner.data.AppSettings
import dev.skyplanner.data.Catalog
import dev.skyplanner.data.Forecasts
import dev.skyplanner.data.PlanSettings
import dev.skyplanner.data.Planner
import dev.skyplanner.data.SavedLocation
import dev.skyplanner.ui.ForecastTab
import dev.skyplanner.ui.MainViewModel
import dev.skyplanner.ui.TargetsTab
import dev.skyplanner.ui.TonightTab
import dev.skyplanner.ui.UiState
import dev.skyplanner.ui.normalScheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** Renders each tab with real sample data as PNGs under build/screens for visual review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1400dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun state(): UiState {
        val obs = Observer(40.0, -90.0)
        // Use "now" so the 48 h views are populated; the sample forecast is from 2026-12-13.
        val f = Forecasts.build(res("openmeteo_sample.json"), res("7timer_sample.json"), null, obs, Instant.now())
        val night0 = Night.events(obs, LocalDate.of(2026, 12, 13), f.zone)
        val night1 = Night.events(obs, LocalDate.of(2026, 12, 14), f.zone)
        val targets = Planner.targets(Catalog.parse(File("src/main/assets/catalog.json").readText()))
        val settings = AppSettings(SavedLocation(40.0, -90.0, "Test site"), PlanSettings(), mapOf("M45" to "2026-12-01", "M31" to "2026-12-01"), false)
        return UiState(settings = settings, zone = f.zone, nights = listOf(night0, night1), forecast = f,
            plans = Planner.plan(targets, obs, night0, settings.plan, f.hours))
    }

    private fun res(n: String) = javaClass.getResource("/$n")!!.readText()

    private fun shot(name: String, h: Int = 1400, before: () -> Unit = {}, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            MaterialTheme(colorScheme = normalScheme, typography = dev.skyplanner.ui.luxTypography) {
                Surface(Modifier.width(411.dp).height(h.dp), color = MaterialTheme.colorScheme.background) { Column { content() } }
            }
        }
        before()
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val out = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("wrote ${out.absolutePath}")
    }

    @Test fun horizonDiagram() {
        shot("horizon") {
            androidx.compose.foundation.layout.Row {
                dev.skyplanner.ui.HorizonDiagram(dev.skyplanner.data.HorizonPresets.build(25.0, setOf("S")), Modifier.size(160.dp))
                dev.skyplanner.ui.HorizonDiagram(dev.skyplanner.data.HorizonPresets.build(15.0, setOf("N", "E")), Modifier.size(160.dp))
            }
        }
    }

    /** Forecast scrolled down: column headers and the day header must stay pinned. */
    @Test fun forecastScrolled() {
        val s = state()
        shot("forecast_scrolled", h = 600, before = {
            rule.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToIndex(20)
        }) { ForecastTab(s) }
    }

    @Test fun icon() {
        shot("icon", h = 220) {
            androidx.compose.foundation.layout.Row {
                listOf(androidx.compose.foundation.shape.CircleShape,
                    androidx.compose.foundation.shape.RoundedCornerShape(28)).forEach { shape ->
                    androidx.compose.foundation.layout.Box(Modifier.padding(8.dp).size(192.dp)
                        .clip(shape)) {
                        // adaptive icon: 108dp canvas, outer 18dp on each side is masked off
                        androidx.compose.foundation.layout.Box(Modifier.requiredSize(288.dp).align(androidx.compose.ui.Alignment.Center)) {
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }

    @Test fun about() {
        val (t, e) = dev.skyplanner.data.Wiki.extractFrom(res("wiki_pleiades.json"))!!
        val a = dev.skyplanner.data.Wiki.parse(t, e)
        shot("about") { Column(Modifier.padding(12.dp)) { dev.skyplanner.ui.ArticleBody(a) } }
    }

    @Test fun tonight() { val s = state(); shot("tonight") { TonightTab(s) } }
    @Test fun forecast() { val s = state(); shot("forecast") { ForecastTab(s) } }
    @Test fun targets() {
        val s = state()
        val vm = MainViewModel(ApplicationProvider.getApplicationContext())
        shot("targets") { TargetsTab(s, vm) }
    }
}
