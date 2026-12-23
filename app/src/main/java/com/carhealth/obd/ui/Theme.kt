package com.carhealth.obd.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.carhealth.obd.R
import com.carhealth.obd.codes.Severity
import com.carhealth.obd.health.Band
import com.carhealth.obd.health.Verdict

/** A state colour: [strong] for marks and text, [soft] behind it, [ink] for text on [soft]. */
data class Tone(val strong: Color, val soft: Color, val ink: Color)

data class Tones(val stop: Tone, val soon: Tone, val plan: Tone, val good: Tone, val quiet: Tone)

private val LightTones = Tones(
    stop = Tone(Color(0xFFB3261E), Color(0xFFFBE3E0), Color(0xFF5C120D)),
    soon = Tone(Color(0xFF9A5B00), Color(0xFFFDEBCB), Color(0xFF4A2C00)),
    plan = Tone(Color(0xFF1F5FA8), Color(0xFFDFEBFA), Color(0xFF0E305A)),
    good = Tone(Color(0xFF1E7145), Color(0xFFDDF1E4), Color(0xFF0C3A22)),
    quiet = Tone(Color(0xFF566469), Color(0xFFE6ECED), Color(0xFF263236)),
)

private val DarkTones = Tones(
    stop = Tone(Color(0xFFFFB4AB), Color(0xFF5A1712), Color(0xFFFFDAD5)),
    soon = Tone(Color(0xFFFFC266), Color(0xFF4A3000), Color(0xFFFFE3B8)),
    plan = Tone(Color(0xFFA5C8FF), Color(0xFF17375F), Color(0xFFD6E5FF)),
    good = Tone(Color(0xFF86D9A8), Color(0xFF123D27), Color(0xFFC9F2D8)),
    quiet = Tone(Color(0xFFAEBDC2), Color(0xFF253136), Color(0xFFDCE5E8)),
)

val LocalTones = staticCompositionLocalOf { LightTones }

/**
 * The dark stage the car stands on. It looks the same in light and dark themes, so its colours live here.
 * [lamp] is the warm white of the headlights, and is also the colour of the main action.
 */
object Stage {
    val top = Color(0xFF081318)
    val floor = Color(0xFF14313B)
    val text = Color(0xFFF2F6F6)
    val muted = Color(0xFFA9BCC2)
    val line = Color(0xFF2B4650)
    val lamp = Color(0xFFF7E6BC)
    val onLamp = Color(0xFF14272E)
}

/** The light that a verdict throws on the stage floor. */
fun Verdict.glow(): Color = when (this) {
    Verdict.STOP -> Color(0xFFFF5B4D)
    Verdict.SOON, Verdict.INCOMPLETE -> Color(0xFFFFAB3D)
    Verdict.PLAN -> Color(0xFF69ABFF)
    Verdict.CLEAR -> Color(0xFF4CD08B)
    Verdict.LOOK, Verdict.NOT_CHECKED -> Color(0xFF6E919C)
}

fun Severity.glow(): Color = when (this) {
    Severity.STOP -> Verdict.STOP.glow()
    Severity.SOON -> Verdict.SOON.glow()
    Severity.PLAN -> Verdict.PLAN.glow()
    Severity.UNKNOWN -> Color(0xFFB9CDD4)
}

fun Band.glow(): Color = when (this) {
    Band.BAD -> Verdict.STOP.glow()
    Band.WATCH -> Verdict.SOON.glow()
    Band.NORMAL -> Verdict.CLEAR.glow()
    Band.INFO -> Stage.muted
}

private val Light = lightColorScheme(
    primary = Color(0xFF0E3B47), onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E5EA), onPrimaryContainer = Color(0xFF062A34),
    secondaryContainer = Color(0xFFD3E5EA), onSecondaryContainer = Color(0xFF062A34),
    background = Color(0xFFEFF3F4), onBackground = Color(0xFF101C20),
    surface = Color(0xFFEFF3F4), onSurface = Color(0xFF101C20),
    surfaceContainer = Color(0xFFF8FAFA), surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color(0xFFE4EBEC), surfaceContainerHighest = Color(0xFFDAE3E5),
    onSurfaceVariant = Color(0xFF4B5B61), outline = Color(0xFF74868C), outlineVariant = Color(0xFFDCE4E6),
)

private val Dark = darkColorScheme(
    primary = Stage.lamp, onPrimary = Stage.onLamp,
    primaryContainer = Color(0xFF23414B), onPrimaryContainer = Color(0xFFDCECF0),
    secondaryContainer = Color(0xFF23414B), onSecondaryContainer = Color(0xFFDCECF0),
    background = Color(0xFF0A1216), onBackground = Color(0xFFE6EDEE),
    surface = Color(0xFF0A1216), onSurface = Color(0xFFE6EDEE),
    surfaceContainer = Color(0xFF0F1A1F), surfaceContainerLowest = Color(0xFF131F25), surfaceContainerLow = Color(0xFF131F25),
    surfaceContainerHigh = Color(0xFF1C2A31), surfaceContainerHighest = Color(0xFF25353D),
    onSurfaceVariant = Color(0xFFABBBC1), outline = Color(0xFF7C8F96), outlineVariant = Color(0xFF24343B),
)

/** Barlow takes its shapes from California's number plates and highway signs. */
private val Barlow = FontFamily(
    Font(R.font.barlow_400, FontWeight.Normal),
    Font(R.font.barlow_500, FontWeight.Medium),
    Font(R.font.barlow_600, FontWeight.SemiBold),
    Font(R.font.barlow_700, FontWeight.Bold),
)
private val BarlowCondensed = FontFamily(Font(R.font.barlow_semi_condensed_600, FontWeight.SemiBold))

private fun style(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) =
    TextStyle(fontFamily = Barlow, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

private val Type = Typography(
    headlineLarge = style(38, 41, FontWeight.SemiBold, -0.6),
    headlineMedium = style(30, 34, FontWeight.SemiBold, -0.4),
    headlineSmall = style(24, 29, FontWeight.SemiBold, -0.2),
    titleLarge = style(21, 27, FontWeight.SemiBold),
    titleMedium = style(18, 24, FontWeight.SemiBold),
    titleSmall = style(16, 21, FontWeight.SemiBold),
    bodyLarge = style(18, 26, FontWeight.Normal),
    bodyMedium = style(16, 23, FontWeight.Normal),
    bodySmall = style(14, 20, FontWeight.Normal),
    labelLarge = style(17, 22, FontWeight.SemiBold),
    labelMedium = style(14, 19, FontWeight.Medium),
    labelSmall = style(13, 17, FontWeight.Medium),
)

/** Figures that keep their width while they change. */
val Figure = TextStyle(fontFamily = BarlowCondensed, fontSize = 30.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")

@Composable
fun CarHealthTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTones provides if (dark) DarkTones else LightTones) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = Type,
            shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
            content = content,
        )
    }
}

@Composable
fun Severity.tone(): Tone = LocalTones.current.let {
    when (this) { Severity.STOP -> it.stop; Severity.SOON -> it.soon; Severity.PLAN -> it.plan; Severity.UNKNOWN -> it.quiet }
}

fun Severity.icon(): Int = when (this) {
    Severity.STOP -> R.drawable.ic_stop
    Severity.SOON -> R.drawable.ic_warning
    Severity.PLAN -> R.drawable.ic_wrench
    Severity.UNKNOWN -> R.drawable.ic_info
}

@Composable
fun Band.tone(): Tone = LocalTones.current.let {
    when (this) { Band.BAD -> it.stop; Band.WATCH -> it.soon; Band.NORMAL -> it.good; Band.INFO -> it.quiet }
}

fun Band.icon(): Int = when (this) {
    Band.BAD -> R.drawable.ic_stop
    Band.WATCH -> R.drawable.ic_warning
    Band.NORMAL -> R.drawable.ic_check
    Band.INFO -> R.drawable.ic_info
}

@Composable
fun Verdict.tone(): Tone = LocalTones.current.let {
    when (this) {
        Verdict.STOP -> it.stop
        Verdict.SOON, Verdict.INCOMPLETE -> it.soon
        Verdict.PLAN -> it.plan
        Verdict.CLEAR -> it.good
        Verdict.LOOK, Verdict.NOT_CHECKED -> it.quiet
    }
}

fun Verdict.icon(): Int = when (this) {
    Verdict.STOP -> R.drawable.ic_stop
    Verdict.SOON, Verdict.INCOMPLETE -> R.drawable.ic_warning
    Verdict.PLAN -> R.drawable.ic_wrench
    Verdict.CLEAR -> R.drawable.ic_check
    Verdict.LOOK, Verdict.NOT_CHECKED -> R.drawable.ic_info
}
