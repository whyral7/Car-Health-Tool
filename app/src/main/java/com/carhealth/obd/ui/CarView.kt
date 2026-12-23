package com.carhealth.obd.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.carhealth.obd.codes.Area
import com.carhealth.obd.health.Band
import com.carhealth.obd.health.Issue
import com.carhealth.obd.health.TyreCheck
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.health.Wheel
import java.util.Locale

/**
 * The car from above, standing on the stage. Headlights come on when connected, a beam sweeps the car
 * while it is scanned, and each problem glows where it is. Labels beside the wheels show tyre pressure.
 */
@Composable
fun CarView(
    issues: List<Issue>,
    tyres: Map<Wheel, TyreReading>,
    targets: TyreTargets,
    now: Long,
    lightsOn: Boolean,
    sweeping: Boolean,
    height: Dp = 300.dp,
    showEmptyWheels: Boolean = false,
    onWheel: ((Wheel) -> Unit)? = null,
) {
    val spots = issues.filter { it.area != Area.TYRES }.groupBy { it.area }
        .mapValues { (_, list) -> list.minBy { it.severity.ordinal }.severity.glow() }
    val wheelColors = Wheel.entries.associateWith { w ->
        tyres[w]?.takeIf { it.isFresh(now) }?.let { TyreCheck.explain(it, targets.of(w)).band.glow() }
    }
    val lights by animateFloatAsState(if (lightsOn) 1f else 0f, tween(1100), label = "headlights")
    val sweep = if (sweeping) {
        rememberInfiniteTransition(label = "scan").animateFloat(0f, 1f, infiniteRepeatable(tween(1900, easing = LinearEasing), RepeatMode.Reverse), label = "sweep").value
    } else null
    // Large text needs room: a tyre pressure must never be cut off.
    val tall = height * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)

    Row(Modifier.fillMaxWidth().height(tall), Arrangement.Center, Alignment.CenterVertically) {
        WheelLabels(listOf(Wheel.FRONT_LEFT, Wheel.REAR_LEFT), tyres, targets, now, TextAlign.End, showEmptyWheels, onWheel, Modifier.weight(1f))
        Canvas(Modifier.width(height * 0.52f).height(height).clearAndSetSemantics {}) { drawCar(spots, wheelColors, lights, sweep) }
        WheelLabels(listOf(Wheel.FRONT_RIGHT, Wheel.REAR_RIGHT), tyres, targets, now, TextAlign.Start, showEmptyWheels, onWheel, Modifier.weight(1f))
    }
}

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

/** Where each area sits on the 100 x 220 drawing, and how wide its glow is. */
private val SPOTS = mapOf(
    Area.COOLING to Triple(50f, 17f, 20f), Area.ENGINE to Triple(43f, 42f, 22f), Area.FUEL_AIR to Triple(63f, 34f, 18f),
    Area.ELECTRICAL to Triple(66f, 54f, 17f), Area.GEARBOX to Triple(50f, 82f, 19f), Area.BRAKES to Triple(28f, 62f, 18f),
    Area.BODY to Triple(50f, 126f, 26f), Area.EXHAUST to Triple(58f, 194f, 20f),
)

/** Draws on a 100 x 220 grid centred in the canvas. The right half is described and the left half mirrored. */
private fun DrawScope.drawCar(spots: Map<Area, Color>, wheels: Map<Wheel, Color?>, lights: Float, sweep: Float?) {
    val unit = size.height / 236f
    withTransform({
        translate((size.width - 100f * unit) / 2, 12f * unit)
        scale(unit, unit, Offset.Zero)
    }) {
        if (lights > 0f) headlightBeams(lights)

        // Contact shadow.
        withTransform({ scale(0.62f, 1f, Offset(50f, 114f)) }) {
            drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.6f), 0.7f to Color.Black.copy(alpha = 0.45f), 1f to Color.Transparent,
                center = Offset(50f, 114f), radius = 122f), 122f, Offset(50f, 114f))
        }

        val places = mapOf(Wheel.FRONT_LEFT to Offset(5f, 33f), Wheel.FRONT_RIGHT to Offset(83f, 33f),
            Wheel.REAR_LEFT to Offset(4f, 150f), Wheel.REAR_RIGHT to Offset(84f, 150f))
        places.forEach { (wheel, at) ->
            drawRoundRect(Color(0xFF05090B), at, Size(12f, 32f), CornerRadius(4f))
            wheels[wheel]?.let { color ->
                val left = at.x < 50
                if (color != Band.NORMAL.glow()) drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), Offset(if (left) at.x + 1 else at.x + 11, at.y + 16), 26f),
                    26f, Offset(if (left) at.x + 1 else at.x + 11, at.y + 16))
                drawRoundRect(color, Offset(if (left) at.x - 0.6f else at.x + 9.4f, at.y + 3), Size(3.2f, 26f), CornerRadius(1.6f))
            }
        }

        // Door mirrors.
        for (side in listOf(1f, -1f)) mirrored(side) {
            drawPath(Path().apply { moveTo(86f, 80f); cubicTo(92f, 77f, 99f, 79f, 99f, 83f); cubicTo(98f, 87f, 91f, 87f, 86f, 86f); close() }, Color(0xFF7F969E))
        }

        val body = symmetric {
            moveTo(50f, 3f)
            cubicTo(67f, 3f, 80f, 7f, 86f, 17f)
            cubicTo(91f, 26f, 92.5f, 38f, 92f, 52f)
            cubicTo(91.5f, 68f, 89f, 80f, 89f, 96f)
            cubicTo(89f, 118f, 92f, 138f, 92.5f, 158f)
            cubicTo(93f, 180f, 91f, 198f, 85f, 206f)
            cubicTo(78f, 214f, 65f, 216f, 50f, 216f)
        }
        drawPath(body, Brush.horizontalGradient(
            0f to Color(0xFF3F545C), 0.10f to Color(0xFF9DB3BA), 0.24f to Color(0xFFD9E5E8), 0.50f to Color(0xFFB4C6CB),
            0.76f to Color(0xFFE1EBED), 0.90f to Color(0xFF93A9B1), 1f to Color(0xFF384C54), startX = 7f, endX = 93f))
        clipPath(body) {
            // Light falls from the front, so the tail is darker.
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent, Color(0xFF0B1B21).copy(alpha = 0.42f)), 0f, 216f), Offset.Zero, Size(100f, 220f))
        }

        val crease = Color(0xFF5D747C)
        for (side in listOf(1f, -1f)) mirrored(side) {
            // Bonnet creases, shut lines and door handles.
            drawPath(open { moveTo(64f, 12f); cubicTo(69f, 30f, 73f, 50f, 75f, 66f) }, crease.copy(alpha = 0.55f), style = Stroke(0.7f))
            drawPath(open { moveTo(88.6f, 100f); lineTo(80f, 101f) }, crease, style = Stroke(0.7f))
            drawPath(open { moveTo(89.6f, 132f); lineTo(80f, 132f) }, crease, style = Stroke(0.7f))
            drawLine(crease, Offset(86.8f, 122f), Offset(87.2f, 128f), 1.3f, StrokeCap.Round)
            drawLine(crease, Offset(87.8f, 152f), Offset(88.1f, 158f), 1.3f, StrokeCap.Round)
        }
        drawPath(symmetric(close = false) { moveTo(50f, 60f); cubicTo(62f, 60f, 74f, 62f, 81f, 68f) }, crease.copy(alpha = 0.6f), style = Stroke(0.7f))
        drawPath(symmetric(close = false) { moveTo(50f, 194f); cubicTo(63f, 194f, 74f, 192f, 82f, 187f) }, crease, style = Stroke(0.8f))

        // Cabin: one dark glasshouse with the roof laid over it.
        val glass = symmetric {
            moveTo(50f, 64f)
            cubicTo(63f, 64f, 74f, 67f, 79.5f, 75f)
            cubicTo(82f, 96f, 82.5f, 140f, 80f, 172f)
            cubicTo(73f, 183f, 62f, 185f, 50f, 185f)
        }
        drawPath(glass, Brush.verticalGradient(listOf(Color(0xFF23404B), Color(0xFF0A161B), Color(0xFF16282F)), 64f, 185f))
        drawPath(open { moveTo(27f, 73f); cubicTo(38f, 67f, 46f, 66.5f, 52f, 66.5f); lineTo(40f, 88f); cubicTo(35f, 88.5f, 32f, 89f, 29f, 90f); close() }, Color.White.copy(alpha = 0.10f))
        val roof = symmetric {
            moveTo(50f, 87f)
            cubicTo(61f, 87f, 69f, 89f, 72.5f, 97f)
            cubicTo(75f, 114f, 75f, 140f, 72.5f, 156f)
            cubicTo(69f, 165f, 60f, 166.5f, 50f, 166.5f)
        }
        drawPath(roof, Brush.horizontalGradient(0f to Color(0xFF8AA0A8), 0.3f to Color(0xFFDCE7EA), 0.5f to Color(0xFFBCCDD2),
            0.72f to Color(0xFFE4EDEF), 1f to Color(0xFF7F969E), startX = 26f, endX = 74f))
        for (side in listOf(1f, -1f)) mirrored(side) {
            drawLine(Color(0xFF9FB4BB), Offset(73.6f, 128f), Offset(81.6f, 129f), 2.2f)
        }

        for (side in listOf(1f, -1f)) mirrored(side) {
            val lamp = Path().apply { moveTo(66f, 7.5f); cubicTo(75f, 9.5f, 82f, 14f, 86.5f, 24f); cubicTo(80f, 22f, 71f, 17f, 66f, 7.5f); close() }
            drawPath(lamp, Color(0xFF50666E))
            drawPath(lamp, Stage.lamp.copy(alpha = 0.25f + 0.75f * lights))
            val tail = Path().apply { moveTo(88.5f, 192f); cubicTo(87f, 203f, 79f, 210f, 66f, 212.5f); lineTo(67f, 208f); cubicTo(77f, 206f, 83f, 200f, 85f, 191f); close() }
            drawPath(tail, Color(0xFF7A1F1C))
            drawPath(tail, Color(0xFFFF5147).copy(alpha = 0.85f * lights))
        }

        spots.forEach { (area, color) ->
            val (x, y, radius) = SPOTS[area] ?: return@forEach
            val at = Offset(x, y)
            clipPath(body) {
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.95f), color.copy(alpha = 0.45f), Color.Transparent), at, radius), radius, at)
            }
            drawCircle(Color.White, 3.6f, at)
            drawCircle(color, 2.5f, at)
        }

        if (sweep != null) {
            val y = 3f + sweep * 213f
            clipPath(body) {
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Stage.lamp.copy(alpha = 0.6f), Color.Transparent), y - 26f, y + 26f), Offset(0f, y - 26f), Size(100f, 52f))
            }
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Stage.lamp, Color.Transparent), -14f, 114f), Offset(-14f, y), Offset(114f, y), 1.2f)
        }
    }
}

private fun DrawScope.headlightBeams(amount: Float) {
    for (side in listOf(1f, -1f)) mirrored(side) {
        val beam = Path().apply { moveTo(68f, 10f); lineTo(84f, 20f); lineTo(104f, -40f); lineTo(56f, -40f); close() }
        // Bright at the lamp and gone well before it reaches the words above.
        drawPath(beam, Brush.radialGradient(listOf(Stage.lamp.copy(alpha = 0.5f * amount), Stage.lamp.copy(alpha = 0.14f * amount), Color.Transparent), Offset(75f, 14f), 40f))
    }
}

/** Runs [draw] as is, or flipped across the car's centre line when [side] is -1. */
private inline fun DrawScope.mirrored(side: Float, crossinline draw: DrawScope.() -> Unit) =
    withTransform({ scale(side, 1f, Offset(50f, 0f)) }) { draw() }

private inline fun open(build: Path.() -> Unit) = Path().apply(build)

/** Builds the right half from top centre to bottom centre, then adds its mirror image. */
private fun symmetric(close: Boolean = true, build: Path.() -> Unit): Path {
    val right = Path().apply(build)
    val left = Path().apply {
        addPath(right)
        transform(androidx.compose.ui.graphics.Matrix().apply { translate(100f, 0f); scale(-1f, 1f) })
    }
    if (!close) return Path().apply { addPath(right); addPath(left) }
    right.close()
    left.close()
    return Path().apply { op(right, left, androidx.compose.ui.graphics.PathOperation.Union) }
}
