package com.carhealth.obd.auto

import com.carhealth.obd.codes.Area
import com.carhealth.obd.data.Body
import com.carhealth.obd.drive.CarState
import com.carhealth.obd.drive.Link
import com.carhealth.obd.health.Explain
import com.carhealth.obd.health.TyreCheck
import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.health.Verdict
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.health.format
import java.util.Locale

/** One short row for the car screen, and what to say if it is read aloud. */
data class CarLine(val id: String, val title: String, val detail: String, val mark: Mark, val area: Area? = null) {
    val spoken get() = "$title. $detail"
}

/** Text for both Android Auto surfaces, kept short enough to read at a glance. */
object CarLines {
    fun health(state: CarState): List<CarLine> = buildList {
        add(verdict(state))
        state.health.issues.take(4).forEach { add(CarLine(it.id, it.title, it.action, it.severity.mark, it.area)) }
    }

    fun verdict(state: CarState): CarLine {
        val health = state.health
        return when {
            state.link is Link.Connecting -> CarLine("verdict", "Connecting to your car", "Keep the ignition on", Mark.OFF)
            !state.connected && health.verdict == Verdict.NOT_CHECKED -> CarLine("verdict", "Not connected", "Connect your scanner on the phone once", Mark.OFF)
            !state.connected -> CarLine("verdict", "Not connected", "Last scan: ${health.verdict.headline.lowercase()}", Mark.OFF)
            else -> CarLine("verdict", health.verdict.headline, health.summary, health.verdict.mark)
        }
    }

    fun gauges(state: CarState): List<CarLine> = state.livePids.mapNotNull { pid ->
        val value = state.readings[pid] ?: return@mapNotNull null
        val meaning = Explain.reading(pid, value, state.readings)
        CarLine("pid:$pid", "${pid.label} ${pid.format(value)} ${pid.unit}", meaning.text, meaning.band.mark)
    }.ifEmpty { listOf(CarLine("pid:none", "No live readings", "Connect your scanner to see them", Mark.OFF)) }

    fun tyres(state: CarState, targets: TyreTargets, now: Long): List<CarLine> = Wheel.entries.mapNotNull { wheel ->
        val tyre = state.tyres[wheel] ?: return@mapNotNull null
        val psi = String.format(Locale.ROOT, "%.0f psi", tyre.psi)
        val check = TyreCheck.explain(tyre, targets.of(wheel)).takeIf { tyre.isFresh(now) }
        CarLine("tyre:$wheel", "${wheel.label} $psi", check?.text ?: "Old reading. Drive to wake the sensor.", check?.band?.mark ?: Mark.QUIET, Area.TYRES)
    }.ifEmpty { listOf(CarLine("tyre:none", "No tyre sensors yet", "Add them in the phone app", Mark.QUIET, Area.TYRES)) }

    /** The picture that goes with [line]: every problem for the verdict, one for a problem, and the wheels for a tyre. */
    fun view(line: CarLine, state: CarState, body: Body, targets: TyreTargets, now: Long): CarView {
        val wheels = state.tyres.filterValues { it.isFresh(now) }.mapValues { (wheel, tyre) -> TyreCheck.explain(tyre, targets.of(wheel)).band.mark }
        val spots = when {
            line.id == "verdict" && state.connected -> state.health.issues.groupBy { it.area }.mapValues { (_, list) -> list.minBy { it.severity.ordinal }.severity.mark }
            line.area != null -> mapOf(line.area to line.mark)
            else -> emptyMap()
        }
        return CarView(body, state.connected, line.mark, spots, wheels.takeIf { line.area == Area.TYRES })
    }
}
