package com.carhealth.obd.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.carhealth.obd.R
import com.carhealth.obd.codes.Area
import com.carhealth.obd.health.Band
import com.carhealth.obd.health.Issue
import com.carhealth.obd.health.TyreCheck
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.health.Wheel
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The car on the stage, seen from the front. Headlights come on when connected, a band of light sweeps the
 * car while it is scanned, and each problem glows where it is.
 */
@Composable
fun CarHero(issues: List<Issue>, lightsOn: Boolean, sweeping: Boolean) {
    val spots = issues.filter { it.area != Area.TYRES }.groupBy { it.area }
        .mapValues { (_, list) -> list.minBy { it.severity.ordinal }.severity.glow() }
    val dark = ImageBitmap.imageResource(R.drawable.car_hero_dark)
    val lit = ImageBitmap.imageResource(R.drawable.car_hero_lit)
    val lights = headlights(lightsOn)
    val sweep = if (sweeping) {
        rememberInfiniteTransition(label = "scan").animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sweep").value
    } else null
    BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.Center) {
        // The picture runs to the edges of the screen, past the page's margins.
        Canvas(Modifier.requiredWidth(maxWidth + 40.dp).aspectRatio(dark.width / dark.height.toFloat()).clearAndSetSemantics {}) {
            drawCar(dark, lit, lights) {
                spots.forEach { (area, color) -> SPOTS[area]?.let { (at, radius) -> glow(color, at.on(size), size.width * radius) } }
                if (sweep != null) {
                    val x = size.width * (sweep * 1.1f - 0.05f)
                    val half = size.width * 0.13f
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Stage.lamp.copy(alpha = 0.5f), Color.Transparent), x - half, x + half), blendMode = BlendMode.SrcAtop)
                }
            }
            if (lights > 0f) LAMPS.forEach { (at, strength) ->
                val radius = size.width * 0.15f * strength
                drawCircle(Brush.radialGradient(listOf(Stage.lamp.copy(alpha = 0.75f * lights * strength), Stage.lamp.copy(alpha = 0.16f * lights), Color.Transparent), at.on(size), radius), radius, at.on(size))
            }
            spots.forEach { (area, color) ->
                val at = SPOTS[area]?.first?.on(size) ?: return@forEach
                drawCircle(Color.White, 7.dp.toPx(), at)
                drawCircle(color, 5.dp.toPx(), at)
            }
        }
    }
}

/** Pressure at each wheel in one row, for the Health page. */
@Composable
fun TyreStrip(tyres: Map<Wheel, TyreReading>, targets: TyreTargets, now: Long) {
    val large = LocalDensity.current.fontScale > 1.1f
    Row(Modifier.fillMaxWidth()) {
        Wheel.entries.forEach { wheel ->
            val tyre = tyres[wheel]
            val fresh = tyre?.isFresh(now) == true
            val check = tyre?.let { TyreCheck.explain(it, targets.of(wheel)) }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (large) wheel.short else wheel.label, Modifier.semantics { contentDescription = wheel.label }, style = MaterialTheme.typography.labelMedium, color = Stage.muted)
                Text(tyre?.let { String.format(Locale.ROOT, "%.0f", it.psi) } ?: "–", style = Figure)
                Text(when {
                    check == null -> ""
                    !fresh -> "Old"
                    check.band == Band.INFO -> "psi"
                    else -> check.text.substringBefore('.')
                }, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = if (fresh && check != null) check.band.glow() else Stage.muted)
            }
        }
    }
}

/** The car from above, with the pressure beside each wheel. Tapping a wheel calls [onWheel]. */
@Composable
fun CarFromAbove(
    tyres: Map<Wheel, TyreReading>, targets: TyreTargets, now: Long, lightsOn: Boolean,
    height: Dp = 360.dp, onWheel: ((Wheel) -> Unit)? = null,
) {
    val wheelColors = Wheel.entries.associateWith { w ->
        tyres[w]?.takeIf { it.isFresh(now) }?.let { TyreCheck.explain(it, targets.of(w)).band.glow() }
    }
    val dark = ImageBitmap.imageResource(R.drawable.car_top_dark)
    val lit = ImageBitmap.imageResource(R.drawable.car_top_lit)
    val lights = headlights(lightsOn)
    // Large text needs room: a tyre pressure must never be cut off.
    val tall = height * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    Row(Modifier.fillMaxWidth().height(tall), Arrangement.Center, Alignment.CenterVertically) {
        WheelLabels(listOf(Wheel.FRONT_LEFT, Wheel.REAR_LEFT), tyres, targets, now, TextAlign.End, true, onWheel, Modifier.weight(1f))
        Canvas(Modifier.height(height).aspectRatio(dark.width / dark.height.toFloat()).clearAndSetSemantics {}) {
            wheelColors.forEach { (wheel, color) ->
                if (color != null && color != Band.NORMAL.glow()) glow(color, WHEELS.getValue(wheel).on(size), size.width * 0.24f, BlendMode.SrcOver)
            }
            drawCar(dark, lit, lights) {}
            wheelColors.forEach { (wheel, color) ->
                val at = WHEELS.getValue(wheel).on(size)
                if (color != null) drawRoundRect(color, Offset(at.x - 2.5.dp.toPx(), at.y - 20.dp.toPx()), Size(5.dp.toPx(), 40.dp.toPx()), CornerRadius(2.5.dp.toPx()))
            }
        }
        WheelLabels(listOf(Wheel.FRONT_RIGHT, Wheel.REAR_RIGHT), tyres, targets, now, TextAlign.Start, true, onWheel, Modifier.weight(1f))
    }
}

@Composable
private fun headlights(on: Boolean): Float = animateFloatAsState(if (on) 1f else 0f, tween(1100), label = "headlights").value

/** Fades from the picture with lamps off to the one with lamps on. [onCar] draws light that lands only on the car. */
private fun DrawScope.drawCar(dark: ImageBitmap, lit: ImageBitmap, lights: Float, onCar: DrawScope.() -> Unit) {
    val area = IntSize(size.width.roundToInt(), size.height.roundToInt())
    drawIntoCanvas { it.saveLayer(size.toRect(), Paint()) }
    drawImage(dark, dstSize = area, filterQuality = FilterQuality.High)
    if (lights > 0f) drawImage(lit, dstSize = area, alpha = lights, blendMode = BlendMode.SrcAtop, filterQuality = FilterQuality.High)
    onCar()
    drawIntoCanvas { it.restore() }
}

private fun DrawScope.glow(color: Color, at: Offset, radius: Float, mode: BlendMode = BlendMode.SrcAtop) =
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.95f), color.copy(alpha = 0.5f), Color.Transparent), at, radius), radius, at, blendMode = mode)

private fun Offset.on(size: Size) = Offset(x * size.width, y * size.height)

@Composable
private fun WheelLabels(
    wheels: List<Wheel>, tyres: Map<Wheel, TyreReading>, targets: TyreTargets, now: Long, align: TextAlign,
    showEmpty: Boolean, onWheel: ((Wheel) -> Unit)?, modifier: Modifier,
) {
    val large = LocalDensity.current.fontScale > 1.25f
    Column(modifier.fillMaxHeight(if (large) 1f else 0.82f), Arrangement.SpaceBetween) {
        wheels.forEach { wheel ->
            val tyre = tyres[wheel]
            Column((if (onWheel != null) Modifier.clickable { onWheel(wheel) } else Modifier).fillMaxWidth()) {
                if (tyre == null && !showEmpty) return@Column
                Text(if (large) wheel.short else wheel.label, Modifier.fillMaxWidth().semantics { contentDescription = wheel.label },
                    textAlign = align, style = MaterialTheme.typography.labelMedium, color = Stage.muted)
                if (tyre == null) {
                    Text(if (onWheel != null) "Add sensor" else "No sensor", Modifier.fillMaxWidth(), textAlign = align, style = MaterialTheme.typography.titleSmall)
                } else {
                    val fresh = tyre.isFresh(now)
                    val check = TyreCheck.explain(tyre, targets.of(wheel))
                    Text(String.format(Locale.ROOT, "%.0f psi", tyre.psi), Modifier.fillMaxWidth(), textAlign = align, style = Figure)
                    Text(if (!fresh) "Old reading" else if (check.band == Band.INFO) "" else check.text.substringBefore('.'), Modifier.fillMaxWidth(), textAlign = align,
                        style = MaterialTheme.typography.labelMedium, color = if (fresh) check.band.glow() else Stage.muted)
                }
            }
        }
    }
}

// Places in the pictures as fractions of their size. art/pack.py prints them after a new render.
private val SPOTS = mapOf(
    Area.COOLING to (Offset(0.224f, 0.538f) to 0.085f),
    Area.ENGINE to (Offset(0.347f, 0.459f) to 0.105f),
    Area.FUEL_AIR to (Offset(0.249f, 0.428f) to 0.085f),
    Area.ELECTRICAL to (Offset(0.250f, 0.395f) to 0.075f),
    Area.GEARBOX to (Offset(0.451f, 0.267f) to 0.09f),
    Area.BRAKES to (Offset(0.535f, 0.621f) to 0.075f),
    Area.BODY to (Offset(0.613f, 0.125f) to 0.13f),
    Area.EXHAUST to (Offset(0.922f, 0.468f) to 0.08f),
)
private val LAMPS = listOf(Offset(0.355f, 0.622f) to 1f, Offset(0.072f, 0.552f) to 0.7f)
private val WHEELS = mapOf(
    Wheel.FRONT_LEFT to Offset(0.160f, 0.244f), Wheel.FRONT_RIGHT to Offset(0.840f, 0.244f),
    Wheel.REAR_LEFT to Offset(0.160f, 0.743f), Wheel.REAR_RIGHT to Offset(0.840f, 0.743f),
)
