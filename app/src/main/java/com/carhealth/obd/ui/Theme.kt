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

private val Light = lightColorScheme(
    primary = Color(0xFF0F4C5C), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE6EC), onPrimaryContainer = Color(0xFF06303B),
    secondaryContainer = Color(0xFFCFE6EC), onSecondaryContainer = Color(0xFF06303B),
    background = Color(0xFFF1F5F5), onBackground = Color(0xFF152024),
    surface = Color(0xFFF1F5F5), onSurface = Color(0xFF152024),
    surfaceContainer = Color(0xFFE6EDEE), surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainerHigh = Color(0xFFE6EDEE), surfaceContainerHighest = Color(0xFFDDE6E7),
    onSurfaceVariant = Color(0xFF4A595E), outline = Color(0xFF75868B), outlineVariant = Color(0xFFCAD5D7),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8ED1E2), onPrimary = Color(0xFF00343F),
    primaryContainer = Color(0xFF134653), onPrimaryContainer = Color(0xFFCDEBF3),
    secondaryContainer = Color(0xFF134653), onSecondaryContainer = Color(0xFFCDEBF3),
    background = Color(0xFF0D1518), onBackground = Color(0xFFE2EAEC),
    surface = Color(0xFF0D1518), onSurface = Color(0xFFE2EAEC),
    surfaceContainer = Color(0xFF172226), surfaceContainerLowest = Color(0xFF162024), surfaceContainerLow = Color(0xFF162024),
    surfaceContainerHigh = Color(0xFF1E2A2F), surfaceContainerHighest = Color(0xFF273439),
    onSurfaceVariant = Color(0xFFB3C1C6), outline = Color(0xFF82939A), outlineVariant = Color(0xFF36454B),
)

private val Type = Typography().run {
    copy(
        headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
        titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 25.sp),
        bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
        labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    )
}

/** Large figures that keep their width while they change. */
val Figure = TextStyle(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")

@Composable
fun CarHealthTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTones provides if (dark) DarkTones else LightTones) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = Type,
            shapes = Shapes(medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp)),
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
