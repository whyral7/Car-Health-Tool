package com.carhealth.obd.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.carhealth.obd.drive.CarState
import com.carhealth.obd.health.Band
import com.carhealth.obd.health.Explain
import com.carhealth.obd.health.Limits
import com.carhealth.obd.health.format
import com.carhealth.obd.protocol.LivePid
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LiveScreen(state: CarState, nav: Navigator) {
    StagePage(stage = {
        Text(if (state.connected) "Your engine, live" else "Watch your engine think", Modifier.padding(top = 20.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineLarge)
        Text(when {
            state.demo -> "These readings come from the demo car."
            state.connected -> "Straight from the car."
            else -> "Connect your scanner to see each reading, and if it is normal."
        }, Modifier.padding(top = 8.dp), Stage.muted, style = MaterialTheme.typography.bodyLarge)
        Tachometer(state.readings[LivePid.RPM], state.readings[LivePid.SPEED])
        if (!state.connected) MainButton("Connect") { nav.open("connect") }
    }) {
        val rest = state.livePids.filter { it != LivePid.RPM && it != LivePid.SPEED && it in state.readings }
        if (rest.isNotEmpty()) {
            Rows(rest) { ReadingRow(it, state.readings) }
            Muted("The green band shows what is normal. Your car decides which readings it shares, so some may be missing.")
        }
    }
}

private const val TOP_RPM = 7000f
private const val START = 150f
private const val SWEEP = 240f

@Composable
private fun Tachometer(rpm: Double?, speed: Double?) {
    val shown by animateFloatAsState((rpm ?: 0.0).toFloat().coerceIn(0f, TOP_RPM), tween(700), label = "rpm")
    val words = if (rpm == null) "No engine speed" else "Engine speed ${LivePid.RPM.format(rpm)} rpm"
    val stage = Stage
    val high = LocalTones.current.soon.strong
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) {
        Canvas(Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1.18f).semantics { contentDescription = words }) {
            val radius = size.width * 0.44f
            val centre = Offset(size.width / 2, size.height * 0.56f)
            val box = Size(radius * 2, radius * 2)
            val corner = Offset(centre.x - radius, centre.y - radius)
            drawArc(stage.line, START, SWEEP, false, corner, box, style = Stroke(4.dp.toPx()))
            drawArc(high, START + SWEEP * 5500 / TOP_RPM, SWEEP * 1500 / TOP_RPM, false, corner, box, style = Stroke(4.dp.toPx()))
            if (shown > 0) drawArc(stage.text, START, SWEEP * shown / TOP_RPM, false, corner, box, style = Stroke(4.dp.toPx()))
            for (step in 0..7) {
                val angle = Math.toRadians((START + SWEEP * step / 7).toDouble())
                val way = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(stage.muted, centre + way * (radius - 18.dp.toPx()), centre + way * (radius - 10.dp.toPx()), 1.5.dp.toPx())
            }
        }
        Column(Modifier.padding(top = 26.dp).clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(rpm?.let(LivePid.RPM::format) ?: "–", style = Figure.copy(fontSize = 64.sp, lineHeight = 64.sp))
            Text("rpm", style = MaterialTheme.typography.labelMedium, color = Stage.muted)
        }
        if (speed != null) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
            Text(LivePid.SPEED.format(speed), style = Figure)
            Text("km/h", Modifier.padding(bottom = 3.dp), Stage.muted, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** The scale of a reading and, where one exists, its normal zone. */
private class Scale(val from: Double, val to: Double, val normalFrom: Double? = null, val normalTo: Double? = null)

private fun scaleOf(pid: LivePid, running: Boolean): Scale = when (pid) {
    LivePid.COOLANT -> Scale(0.0, 130.0, Limits.COOLANT_WARM, Limits.COOLANT_HOT)
    LivePid.VOLTAGE -> if (running) Scale(10.0, 17.0, Limits.CHARGING_LOW, Limits.CHARGING_HIGH) else Scale(10.0, 17.0, Limits.RESTING_LOW, Limits.CHARGING_HIGH)
    LivePid.OIL_TEMP -> Scale(0.0, 160.0, 60.0, Limits.OIL_HOT)
    LivePid.SHORT_TRIM, LivePid.LONG_TRIM -> Scale(-40.0, 40.0, -Limits.TRIM_HIGH, Limits.TRIM_HIGH)
    LivePid.INTAKE_TEMP -> Scale(-10.0, 90.0)
    LivePid.RPM -> Scale(0.0, 7000.0)
    LivePid.SPEED -> Scale(0.0, 200.0)
    LivePid.LOAD, LivePid.THROTTLE, LivePid.FUEL_LEVEL -> Scale(0.0, 100.0)
}

/** One reading: its value, what it means, and where it sits against normal. */
@Composable
fun ReadingRow(pid: LivePid, readings: Map<LivePid, Double>) {
    val value = readings[pid] ?: return
    val explained = Explain.reading(pid, value, readings)
    val tone = explained.band.tone()
    val scale = scaleOf(pid, (readings[LivePid.RPM] ?: 0.0) > Limits.RUNNING_RPM)
    val place by animateFloatAsState(((value - scale.from) / (scale.to - scale.from)).toFloat().coerceIn(0f, 1f), tween(600), label = "reading")
    Column(Modifier.padding(vertical = 16.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(pid.label, style = MaterialTheme.typography.titleMedium)
                Text(explained.text, style = MaterialTheme.typography.bodyMedium,
                    color = if (explained.band == Band.INFO) MaterialTheme.colorScheme.onSurfaceVariant else tone.strong)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                Text(pid.format(value), style = Figure)
                Text(pid.unit, Modifier.padding(bottom = 3.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
        RangeBar(place, scale, if (explained.band == Band.INFO) MaterialTheme.colorScheme.onSurface else tone.strong)
    }
}

@Composable
private fun RangeBar(place: Float, scale: Scale, marker: Color) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val normal = LocalTones.current.good.strong.copy(alpha = 0.5f)
    val ring = MaterialTheme.colorScheme.surfaceContainerLowest
    Canvas(Modifier.fillMaxWidth().height(18.dp).clearAndSetSemantics {}) {
        val thick = 4.dp.toPx()
        val top = (size.height - thick) / 2
        val round = CornerRadius(thick / 2)
        drawRoundRect(track, Offset(0f, top), Size(size.width, thick), round)
        if (scale.normalFrom != null && scale.normalTo != null) {
            val span = scale.to - scale.from
            val left = ((scale.normalFrom - scale.from) / span * size.width).toFloat()
            val right = ((scale.normalTo - scale.from) / span * size.width).toFloat()
            drawRoundRect(normal, Offset(left, top), Size(right - left, thick), round)
        }
        val radius = 6.dp.toPx()
        val at = Offset(radius + (size.width - radius * 2) * place, size.height / 2)
        drawCircle(ring, radius + 2.dp.toPx(), at)
        drawCircle(marker, radius, at)
    }
}
