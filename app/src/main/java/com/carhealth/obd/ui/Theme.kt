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

internal val LightTones = Tones(
    stop = Tone(Color(0xFFBA2318), Color(0xFFFAECEA), Color(0xFF4F0F0A)),
    soon = Tone(Color(0xFFA35200), Color(0xFFFBF0E2), Color(0xFF452300)),
    plan = Tone(Color(0xFF2A5C9A), Color(0xFFEAF0F8), Color(0xFF10294A)),
    good = Tone(Color(0xFF1F7048), Color(0xFFE8F3EC), Color(0xFF0D3421)),
    quiet = Tone(Color(0xFF5F6266), Color(0xFFF1F1F2), Color(0xFF2A2C2E)),
)

internal val DarkTones = Tones(
    stop = Tone(Color(0xFFFF8F82), Color(0xFF3A1B18), Color(0xFFFFDDD8)),
    soon = Tone(Color(0xFFF5B266), Color(0xFF362716), Color(0xFFFBE5CB)),
    plan = Tone(Color(0xFF9DC0EE), Color(0xFF1C2836), Color(0xFFDCE8F8)),
    good = Tone(Color(0xFF7FCB9E), Color(0xFF192C22), Color(0xFFD2EEDD)),
    quiet = Tone(Color(0xFFA6A9AD), Color(0xFF26282A), Color(0xFFE2E3E5)),
)

val LocalTones = staticCompositionLocalOf { LightTones }

/** The plain studio the car stands in: one flat grey, lighter than the car by day and darker by night. */
data class StageColors(val floor: Color, val text: Color, val muted: Color, val line: Color)

private val LightStage = StageColors(Color(0xFFECEDEE), Color(0xFF17181A), Color(0xFF595C60), Color(0xFFD3D5D8))
internal val DarkStage = StageColors(Color(0xFF222427), Color(0xFFF1F1F2), Color(0xFFB0B3B8), Color(0xFF3D4044))

private val LocalStage = staticCompositionLocalOf { LightStage }

val Stage: StageColors @Composable get() = LocalStage.current

private val Light = lightColorScheme(
    primary = Color(0xFF17181A), onPrimary = Color.White,
    primaryContainer = Color(0xFFECEDEE), onPrimaryContainer = Color(0xFF17181A),
    secondaryContainer = Color(0xFFECEDEE), onSecondaryContainer = Color(0xFF17181A),
    background = Color.White, onBackground = Color(0xFF17181A),
    surface = Color.White, onSurface = Color(0xFF17181A),
    surfaceContainer = Color(0xFFF5F5F6), surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F5F6),
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFE3E4E6),
    onSurfaceVariant = Color(0xFF595C60), outline = Color(0xFF85888D), outlineVariant = Color(0xFFE1E2E4),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF1F1F2), onPrimary = Color(0xFF17181A),
    primaryContainer = Color(0xFF2C2E31), onPrimaryContainer = Color(0xFFF1F1F2),
    secondaryContainer = Color(0xFF2C2E31), onSecondaryContainer = Color(0xFFF1F1F2),
    background = Color(0xFF141517), onBackground = Color(0xFFF1F1F2),
    surface = Color(0xFF141517), onSurface = Color(0xFFF1F1F2),
    surfaceContainer = Color(0xFF1E2022), surfaceContainerLowest = Color(0xFF141517), surfaceContainerLow = Color(0xFF1E2022),
    surfaceContainerHigh = Color(0xFF1E2022), surfaceContainerHighest = Color(0xFF383B3F),
    onSurfaceVariant = Color(0xFFB0B3B8), outline = Color(0xFF85888D), outlineVariant = Color(0xFF303236),
)

private val Instrument = FontFamily(
    Font(R.font.instrument_sans_400, FontWeight.Normal),
    Font(R.font.instrument_sans_500, FontWeight.Medium),
    Font(R.font.instrument_sans_600, FontWeight.SemiBold),
)

private fun style(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) =
    TextStyle(fontFamily = Instrument, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

private val Type = Typography(
    headlineLarge = style(34, 39, FontWeight.Medium, -0.9),
    headlineMedium = style(28, 33, FontWeight.Medium, -0.6),
    headlineSmall = style(21, 27, FontWeight.Medium, -0.3),
    titleLarge = style(20, 26, FontWeight.Medium, -0.2),
    titleMedium = style(17, 23, FontWeight.Medium, -0.1),
    titleSmall = style(15, 20, FontWeight.Medium),
    bodyLarge = style(17, 25, FontWeight.Normal),
    bodyMedium = style(15, 22, FontWeight.Normal),
    bodySmall = style(14, 20, FontWeight.Normal),
    labelLarge = style(16, 21, FontWeight.Medium),
    labelMedium = style(13, 18, FontWeight.Medium),
    labelSmall = style(13, 17, FontWeight.Medium),
)

/** Large figures for readings. */
val Figure = TextStyle(fontFamily = Instrument, fontSize = 27.sp, lineHeight = 31.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.6).sp, fontFeatureSettings = "tnum")

@Composable
fun CarHealthTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTones provides if (dark) DarkTones else LightTones, LocalStage provides if (dark) DarkStage else LightStage) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = Type,
            shapes = Shapes(medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp)),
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
