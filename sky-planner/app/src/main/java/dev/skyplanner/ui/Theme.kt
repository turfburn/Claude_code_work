package dev.skyplanner.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * "Observatory" palette: midnight navy, warm ivory text, champagne-gold accent,
 * muted jewel tones for ratings. Red mode keeps its own scheme.
 */
object Lux {
    val ink = Color(0xFF060A13)          // page background
    val night = Color(0xFF0B1220)        // header / sheet
    val card = Color(0xFF111A2C)         // card top
    val cardLow = Color(0xFF0D1524)      // card bottom (gradient)
    val line = Color(0xFF26314A)         // hairline borders
    val ivory = Color(0xFFEDE6D6)        // primary text
    val mist = Color(0xFF9AA3B5)         // secondary text
    val gold = Color(0xFFD4B072)         // accent
    val goldDim = Color(0xFF8C7448)
    val sage = Color(0xFF6FB38A)         // excellent
    val moss = Color(0xFF9DBB7E)         // good
    val amber = Color(0xFFD9A85B)        // fair
    val clay = Color(0xFFC27A5A)         // poor
    val slate = Color(0xFF2A3246)        // none / n.a.
    val skyTrack = Color(0xFF0A1A33)     // empty part of the cloud bar (clear sky)
    val cloud = Color(0xFFB9C0CE)        // filled part of the cloud bar
}

internal val luxScheme = darkColorScheme(
    primary = Lux.gold, onPrimary = Color(0xFF1A1407), primaryContainer = Color(0xFF2A2214), onPrimaryContainer = Lux.gold,
    secondary = Lux.sage, onSecondary = Color(0xFF07140D), secondaryContainer = Color(0xFF1B2A30), onSecondaryContainer = Lux.ivory,
    background = Lux.ink, onBackground = Lux.ivory, surface = Lux.night, onSurface = Lux.ivory,
    surfaceVariant = Lux.card, onSurfaceVariant = Lux.mist, outline = Lux.line, outlineVariant = Lux.line,
    surfaceContainer = Lux.night, surfaceContainerHigh = Lux.card, surfaceContainerHighest = Color(0xFF16213A),
    surfaceContainerLow = Lux.night, surfaceContainerLowest = Lux.ink,
)

/** Serif for display/titles (Noto Serif on Android), system sans for data. */
internal val luxTypography = Typography().let { t ->
    val serif = FontFamily.Serif
    t.copy(
        headlineSmall = t.headlineSmall.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
    )
}

internal val SerifTitle = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)

/** Gold, letter-spaced small caps label, e.g. "TONIGHT". */
@Composable
internal fun Eyebrow(text: String, modifier: Modifier = Modifier, red: Boolean = false) =
    Text(text.uppercase(), modifier, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium,
        color = if (red) MaterialTheme.colorScheme.primary else Lux.gold)

/** Rounded card with a subtle vertical gradient and a hairline border. */
@Composable
internal fun LuxCard(modifier: Modifier = Modifier, red: Boolean = false, accent: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val bg = if (red) Brush.verticalGradient(listOf(Color(0xFF160000), Color(0xFF0C0000)))
        else Brush.verticalGradient(listOf(Lux.card, Lux.cardLow))
    val border = if (red) Color(0xFF400000) else if (accent) Lux.goldDim else Lux.line
    Column(modifier.clip(shape).background(bg).border(BorderStroke(1.dp, border), shape), content = content)
}

/** Header background: night sky fading into the page. */
internal val headerBrush = Brush.verticalGradient(listOf(Color(0xFF101C36), Lux.ink))
