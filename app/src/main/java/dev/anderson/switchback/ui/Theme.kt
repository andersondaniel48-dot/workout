package dev.anderson.switchback.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.anderson.switchback.R

/**
 * Switchback palette: a glacier survey map.
 * Snow paper, glacier-blue contours, ink for text, hi-vis beacon orange for the
 * one thing you should do next. Piste colors grade difficulty.
 */
object Sb {
    val Snow = Color(0xFFEEF3F4)
    val Ice = Color(0xFFD5E2E8)
    val Glacier = Color(0xFF4F84B0)
    val GlacierFaint = Color(0xFFAAC4D6)
    val Ink = Color(0xFF14283A)
    val InkSoft = Color(0xFF4A5D6E)
    val Night = Color(0xFF0E1E2C)
    val Beacon = Color(0xFFFF5B1F)
    val PisteGreen = Color(0xFF1E9E5A)
    val PisteBlue = Color(0xFF1F63D6)
}

val Display = FontFamily(
    Font(R.font.bigshoulders_extrabold, FontWeight.ExtraBold),
    Font(R.font.bigshoulders_semibold, FontWeight.SemiBold),
)

val Body = FontFamily(
    Font(R.font.atkinson_regular, FontWeight.Normal),
    Font(R.font.atkinson_bold, FontWeight.Bold),
)

/** Scale: 14 / 18 / 24 / 36 / 48 / 72 / 144. */
object Type {
    val giant = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 144.sp, lineHeight = 132.sp, letterSpacing = (-0.02).em)
    val hero = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 72.sp, lineHeight = 64.sp, letterSpacing = (-0.01).em)
    val title = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 48.sp, lineHeight = 46.sp)
    val heading = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 36.sp)
    val numeral = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 36.sp, letterSpacing = 0.01.em)
    val lead = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 24.sp, lineHeight = 31.sp)
    val body = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 18.sp, lineHeight = 26.sp)
    val bodyBold = body.copy(fontWeight = FontWeight.Bold)
    val small = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val smallBold = small.copy(fontWeight = FontWeight.Bold)
}

@Composable
fun SwitchbackTheme(content: @Composable () -> Unit) {
    val scheme = lightColorScheme(
        primary = Sb.Ink,
        onPrimary = Sb.Snow,
        secondary = Sb.Glacier,
        onSecondary = Sb.Snow,
        tertiary = Sb.Beacon,
        background = Sb.Snow,
        onBackground = Sb.Ink,
        surface = Sb.Snow,
        onSurface = Sb.Ink,
        surfaceVariant = Sb.Ice,
        onSurfaceVariant = Sb.InkSoft,
        surfaceContainerHigh = Sb.Snow,
        surfaceContainerHighest = Sb.Ice,
        surfaceContainerLow = Sb.Snow,
        surfaceContainer = Sb.Snow,
        outline = Sb.GlacierFaint,
    )
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = Display),
        headlineLarge = base.headlineLarge.copy(fontFamily = Display, fontWeight = FontWeight.ExtraBold),
        headlineMedium = base.headlineMedium.copy(fontFamily = Display, fontWeight = FontWeight.ExtraBold),
        headlineSmall = base.headlineSmall.copy(fontFamily = Display, fontWeight = FontWeight.ExtraBold),
        titleLarge = base.titleLarge.copy(fontFamily = Body, fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontFamily = Body, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontFamily = Body),
        bodyLarge = base.bodyLarge.copy(fontFamily = Body),
        bodyMedium = base.bodyMedium.copy(fontFamily = Body),
        bodySmall = base.bodySmall.copy(fontFamily = Body),
        labelLarge = base.labelLarge.copy(fontFamily = Body, fontWeight = FontWeight.Bold),
        labelMedium = base.labelMedium.copy(fontFamily = Body),
        labelSmall = base.labelSmall.copy(fontFamily = Body),
    )
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
