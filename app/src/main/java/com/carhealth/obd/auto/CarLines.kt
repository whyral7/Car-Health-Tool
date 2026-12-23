package com.carhealth.obd.auto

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
data class CarLine(val id: String, val title: String, val detail: String, val spoken: String = "$title. $detail")

/** Text for both Android Auto surfaces, kept short enough to read at a glance. */
object CarLines {
    fun health(state: CarState): List<CarLine> = buildList {
        add(verdict(state))
        state.health.issues.take(4).forEach { add(CarLine(it.id, it.title, it.action)) }
    }

    fun verdict(state: CarState): CarLine {
        val health = state.health
        return when {
            state.link is Link.Connecting -> CarLine("verdict", "Connecting to your car", "Keep the ignition on")
            !state.connected && health.verdict == Verdict.NOT_CHECKED -> CarLine("verdict", "Not connected", "Connect your scanner on the phone once")
            !state.connected -> CarLine("verdict", "Not connected", "Last scan: ${health.verdict.headline.lowercase()}")
            else -> CarLine("verdict", health.verdict.headline, health.summary)
        }
    }

    fun gauges(state: CarState): List<CarLine> = state.livePids.mapNotNull { pid ->
        val value = state.readings[pid] ?: return@mapNotNull null
        CarLine("pid:$pid", "${pid.label} ${pid.format(value)} ${pid.unit}", Explain.reading(pid, value, state.readings).text)
    }.ifEmpty { listOf(CarLine("pid:none", "No live readings", "Connect your scanner to see them")) }

    fun tyres(state: CarState, targets: TyreTargets, now: Long): List<CarLine> = Wheel.entries.mapNotNull { wheel ->
        val tyre = state.tyres[wheel] ?: return@mapNotNull null
        val psi = String.format(Locale.ROOT, "%.0f psi", tyre.psi)
        val detail = if (tyre.isFresh(now)) TyreCheck.explain(tyre, targets.of(wheel)).text else "Old reading. Drive to wake the sensor."
        CarLine("tyre:$wheel", "${wheel.label} $psi", detail)
    }.ifEmpty { listOf(CarLine("tyre:none", "No tyre sensors yet", "Add them in the phone app")) }
}
