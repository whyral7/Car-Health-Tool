package com.carhealth.obd.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.carhealth.obd.codes.Area
import com.carhealth.obd.health.Issue
import com.carhealth.obd.health.TyreCheck
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.health.Wheel
import java.util.Locale

/** The car from above. Problem areas are filled, and each wheel shows its own pressure. */
@Composable
fun CarDiagram(issues: List<Issue>, tyres: Map<Wheel, TyreReading>, targets: TyreTargets, now: Long, modifier: Modifier = Modifier) {
    val tones = issues.groupBy { it.area }.mapValues { (_, list) -> list.minBy { it.severity.ordinal }.severity.tone() }
    val body = MaterialTheme.colorScheme.surfaceContainerHighest
    val glass = MaterialTheme.colorScheme.outlineVariant
    val line = MaterialTheme.colorScheme.outline
    val wheelTones = Wheel.entries.associateWith { w ->
        tyres[w]?.takeIf { it.isFresh(now) }?.let { TyreCheck.explain(it, targets.of(w)).band.tone().strong } ?: line
    }
    // Large text needs taller labels, and a tyre pressure must never be cut off.
    val height = 230.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)
    Row(modifier.fillMaxWidth().height(height), Arrangement.Center, Alignment.CenterVertically) {
        WheelLabels(Wheel.FRONT_LEFT, Wheel.REAR_LEFT, tyres, targets, now, TextAlign.End, Modifier.weight(1f))
        Canvas(Modifier.size(150.dp, 230.dp).clearAndSetSemantics {}) {
            drawCar(body, glass, line, wheelTones, tones)
        }
        WheelLabels(Wheel.FRONT_RIGHT, Wheel.REAR_RIGHT, tyres, targets, now, TextAlign.Start, Modifier.weight(1f))
    }
}

@Composable
private fun WheelLabels(
    front: Wheel, rear: Wheel, tyres: Map<Wheel, TyreReading>, targets: TyreTargets, now: Long, align: TextAlign, modifier: Modifier,
) {
    val largeText = LocalDensity.current.fontScale > 1.25f
    Column(modifier.fillMaxHeight(if (largeText) 1f else 0.86f), Arrangement.SpaceBetween) {
        listOf(front, rear).forEach { wheel ->
            val tyre = tyres[wheel]
            Column(Modifier.fillMaxWidth()) {
                Text(if (largeText) wheel.short else wheel.label, Modifier.fillMaxWidth().semantics { contentDescription = wheel.label }, textAlign = align, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (tyre == null) {
                    Text("No sensor", Modifier.fillMaxWidth(), textAlign = align, style = MaterialTheme.typography.bodyMedium)
                } else {
                    val fresh = tyre.isFresh(now)
                    val check = TyreCheck.explain(tyre, targets.of(wheel))
                    Text(String.format(Locale.ROOT, "%.0f psi", tyre.psi), Modifier.fillMaxWidth(), textAlign = align,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
                    Text(if (fresh) check.text else "Old reading", Modifier.fillMaxWidth(), textAlign = align,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (fresh) check.band.tone().strong else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun DrawScope.drawCar(body: Color, glass: Color, line: Color, wheels: Map<Wheel, Color>, areas: Map<Area, Tone>) {
    val w = size.width
    val h = size.height
    fun x(f: Float) = w * f
    fun y(f: Float) = h * f

    // Wheels sit under the body so only their outer edge shows.
    val wheel = Size(x(0.13f), y(0.17f))
    mapOf(
        Wheel.FRONT_LEFT to Offset(x(0.10f), y(0.15f)), Wheel.FRONT_RIGHT to Offset(x(0.77f), y(0.15f)),
        Wheel.REAR_LEFT to Offset(x(0.10f), y(0.69f)), Wheel.REAR_RIGHT to Offset(x(0.77f), y(0.69f)),
    ).forEach { (key, at) -> drawRoundRect(wheels.getValue(key), at, wheel, CornerRadius(5.dp.toPx())) }

    val shell = Path().apply {
        moveTo(x(0.30f), y(0.03f))
        quadraticTo(x(0.50f), y(-0.01f), x(0.70f), y(0.03f))
        quadraticTo(x(0.83f), y(0.06f), x(0.83f), y(0.18f))
        lineTo(x(0.83f), y(0.86f))
        quadraticTo(x(0.82f), y(0.97f), x(0.68f), y(0.98f))
        lineTo(x(0.32f), y(0.98f))
        quadraticTo(x(0.18f), y(0.97f), x(0.17f), y(0.86f))
        lineTo(x(0.17f), y(0.18f))
        quadraticTo(x(0.17f), y(0.06f), x(0.30f), y(0.03f))
        close()
    }
    drawPath(shell, body)
    drawPath(shell, line, style = Stroke(1.5.dp.toPx()))

    fun trapezoid(topLeft: Float, topRight: Float, top: Float, bottomLeft: Float, bottomRight: Float, bottom: Float) = Path().apply {
        moveTo(x(topLeft), y(top)); lineTo(x(topRight), y(top)); lineTo(x(bottomRight), y(bottom)); lineTo(x(bottomLeft), y(bottom)); close()
    }
    drawPath(trapezoid(0.23f, 0.77f, 0.32f, 0.29f, 0.71f, 0.42f), glass)
    drawPath(trapezoid(0.29f, 0.71f, 0.76f, 0.24f, 0.76f, 0.85f), glass)

    fun zone(area: Area, left: Float, top: Float, width: Float, height: Float) {
        val tone = areas[area] ?: return
        val at = Offset(x(left), y(top))
        val box = Size(x(width), y(height))
        drawRoundRect(tone.soft, at, box, CornerRadius(6.dp.toPx()))
        drawRoundRect(tone.strong, at, box, CornerRadius(6.dp.toPx()), style = Stroke(2.5.dp.toPx()))
    }
    zone(Area.COOLING, 0.27f, 0.045f, 0.46f, 0.045f)
    zone(Area.ENGINE, 0.27f, 0.11f, 0.25f, 0.16f)
    zone(Area.FUEL_AIR, 0.55f, 0.11f, 0.18f, 0.075f)
    zone(Area.ELECTRICAL, 0.55f, 0.20f, 0.18f, 0.07f)
    zone(Area.GEARBOX, 0.42f, 0.44f, 0.16f, 0.12f)
    zone(Area.BODY, 0.27f, 0.44f, 0.46f, 0.30f)
    zone(Area.BRAKES, 0.27f, 0.29f, 0.46f, 0.025f)
    zone(Area.EXHAUST, 0.45f, 0.58f, 0.10f, 0.36f)
}
