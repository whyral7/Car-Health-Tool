package com.carhealth.obd.health

import com.carhealth.obd.codes.Area
import com.carhealth.obd.codes.CodeLibrary
import com.carhealth.obd.codes.Severity
import com.carhealth.obd.data.ScanRecord
import com.carhealth.obd.protocol.LivePid

/** One thing that needs attention, from a fault code, a live reading or a tyre. */
data class Issue(
    val id: String,
    val severity: Severity,
    val area: Area,
    val title: String,
    val meaning: String,
    val action: String,
    val code: String? = null,
    /** How sure the car is, for fault codes. */
    val certainty: String? = null,
)

enum class Verdict(val headline: String, val word: String) {
    NOT_CHECKED("Check your car", "Not checked"),
    STOP("Do not drive yet", "Stop"),
    SOON("Get this looked at soon", "Fix soon"),
    LOOK("Needs a closer look", "Look closer"),
    PLAN("Nothing urgent, plan a repair", "Plan"),
    INCOMPLETE("The car gave only part of the answer", "Incomplete"),
    CLEAR("No problems reported", "Clear"),
}

data class Health(val verdict: Verdict, val summary: String, val issues: List<Issue>)

object HealthEngine {

    fun assess(scan: ScanRecord?, live: List<Issue> = emptyList()): Health {
        val issues = (live + scan?.let(::codeIssues).orEmpty()).sortedBy { it.severity.ordinal }
        val worst = issues.map { it.severity }.minByOrNull { ORDER.indexOf(it) }
        val verdict = when {
            worst == Severity.STOP -> Verdict.STOP
            worst == Severity.SOON -> Verdict.SOON
            worst == Severity.UNKNOWN -> Verdict.LOOK
            scan == null && issues.isEmpty() -> Verdict.NOT_CHECKED
            worst == Severity.PLAN -> Verdict.PLAN
            scan!!.stored == null || scan.warningLightOn == null || scan.warningLightOn || scan.codeCount > 0 -> Verdict.INCOMPLETE
            else -> Verdict.CLEAR
        }
        val summary = when (verdict) {
            Verdict.NOT_CHECKED -> "Plug in your scanner, turn the ignition on and connect."
            Verdict.INCOMPLETE -> "Scan again with the ignition on. If the engine light is on, ask a workshop to read it."
            Verdict.CLEAR -> "The car's computers found no faults. They cannot see worn brake pads, oil age or body damage."
            else -> {
                val first = issues.minByOrNull { ORDER.indexOf(it.severity) }!!
                val more = issues.size - 1
                first.title + when (more) {
                    0 -> "."
                    1 -> ", and 1 more thing to check."
                    else -> ", and $more more things to check."
                }
            }
        }
        return Health(verdict, summary, issues.sortedBy { ORDER.indexOf(it.severity) })
    }

    private val ORDER = listOf(Severity.STOP, Severity.SOON, Severity.UNKNOWN, Severity.PLAN)

    fun codeIssues(scan: ScanRecord): List<Issue> = scan.allCodes.map { code ->
        val info = CodeLibrary.lookup(code)
        Issue(
            id = "code:$code",
            severity = info.severity,
            area = info.area,
            title = info.title,
            meaning = info.meaning,
            action = info.action,
            code = code,
            certainty = when (code) {
                in scan.stored.orEmpty() -> "Confirmed by the car"
                in scan.pending.orEmpty() -> "Seen recently, not confirmed yet"
                else -> "Cleared earlier, but the car has not yet proved it is fixed"
            },
        )
    }
}

/**
 * Watches live readings and tyres. A problem must hold for several samples before it is raised, and must
 * stay away for longer before it is dropped, so one odd reading never causes an alarm.
 */
class LiveWatch {
    private class Track(var hits: Int = 0, var misses: Int = 0, var active: Issue? = null)

    private val tracks = linkedMapOf<String, Track>()
    private val tyreHistory = mutableMapOf<Wheel, ArrayDeque<TyreReading>>()

    val active: List<Issue> get() = tracks.values.mapNotNull { it.active }

    /** Returns only the issues that became active, or got worse, on this sample. */
    fun update(
        readings: Map<LivePid, Double>,
        tyres: Map<Wheel, TyreReading>,
        targets: TyreTargets,
        now: Long,
    ): List<Issue> {
        val found = (engineIssues(readings) + tyreIssues(tyres, targets, now)).associateBy { it.id }
        val raised = mutableListOf<Issue>()
        for (id in tracks.keys + found.keys) {
            val track = tracks.getOrPut(id) { Track() }
            val issue = found[id]
            if (issue == null) {
                track.hits = 0
                if (++track.misses >= SAMPLES_TO_CLEAR) track.active = null
                continue
            }
            track.misses = 0
            val current = track.active
            if (++track.hits >= SAMPLES_TO_RAISE) {
                if (current == null || issue.severity.ordinal < current.severity.ordinal) raised += issue
                track.active = issue
            }
        }
        return raised
    }

    private fun engineIssues(readings: Map<LivePid, Double>): List<Issue> = buildList {
        val running = (readings[LivePid.RPM] ?: 0.0) > Limits.RUNNING_RPM
        readings[LivePid.COOLANT]?.let { temp ->
            val shown = LivePid.COOLANT.format(temp)
            if (temp >= Limits.COOLANT_DANGER) {
                add(Issue("coolant", Severity.STOP, Area.COOLING, "Engine is overheating, $shown °C",
                    "At this heat the engine can be damaged within minutes.",
                    "Stop safely and switch the engine off. Do not open the radiator cap while it is hot."))
            } else if (temp >= Limits.COOLANT_HOT) {
                add(Issue("coolant", Severity.SOON, Area.COOLING, "Engine is running hot, $shown °C",
                    "It is hotter than most engines run, but not yet at the danger point.",
                    "Switch the AC off and ease off. If it keeps rising, stop."))
            }
        }
        readings[LivePid.OIL_TEMP]?.takeIf { it >= Limits.OIL_HOT }?.let {
            add(Issue("oil", Severity.SOON, Area.ENGINE, "Engine oil is very hot, ${LivePid.OIL_TEMP.format(it)} °C",
                "Very hot oil protects the engine less.", "Slow down and let it cool. Check the oil level when parked."))
        }
        readings[LivePid.VOLTAGE]?.let { volts ->
            val shown = LivePid.VOLTAGE.format(volts)
            if (running && volts < Limits.CHARGING_LOW) {
                add(Issue("voltage", Severity.SOON, Area.ELECTRICAL, "Battery is not charging, $shown V",
                    "The car is running on its battery alone and may stop when it is empty.",
                    "Switch off the AC and heated seats, and drive to a workshop. Do not switch the engine off on the way."))
            } else if (volts > Limits.CHARGING_HIGH) {
                add(Issue("voltage", Severity.SOON, Area.ELECTRICAL, "Battery is charging too hard, $shown V",
                    "Too much voltage can damage the battery and electronics.", "Have the alternator tested today."))
            } else if (!running && readings.containsKey(LivePid.RPM) && volts < Limits.RESTING_LOW) {
                add(Issue("voltage", Severity.PLAN, Area.ELECTRICAL, "Battery is weak, $shown V",
                    "A healthy battery at rest shows about 12.4 V or more.", "Have the battery tested before a long trip."))
            }
        }
    }

    private fun tyreIssues(tyres: Map<Wheel, TyreReading>, targets: TyreTargets, now: Long): List<Issue> =
        tyres.filterValues { it.isFresh(now) }.mapNotNull { (wheel, reading) ->
            val psi = "%.0f psi".format(java.util.Locale.ROOT, reading.psi)
            if (isLosingAir(wheel, reading)) {
                return@mapNotNull Issue("tyre:$wheel", Severity.STOP, Area.TYRES, "${wheel.label} tyre is losing air, $psi",
                    "The pressure dropped quickly in the last few minutes, which suggests a puncture.",
                    "Slow down gently, stop somewhere safe and check the tyre.")
            }
            val check = TyreCheck.explain(reading, targets.of(wheel))
            when (check.band) {
                Band.BAD -> Issue("tyre:$wheel", Severity.STOP, Area.TYRES, "${wheel.label} tyre is ${if (reading.tempC >= Limits.TYRE_HOT) "too hot, ${reading.tempC} °C" else "very low, $psi"}",
                    check.text, "Stop somewhere safe and check the tyre before driving on.")
                Band.WATCH -> Issue("tyre:$wheel", Severity.SOON, Area.TYRES, "${wheel.label} tyre is ${if (reading.psi < (targets.of(wheel) ?: 0.0)) "low" else "over-inflated"}, $psi",
                    check.text, "Set it to the pressure on the door sticker when the tyre is cold.")
                else -> null
            }
        }

    private fun isLosingAir(wheel: Wheel, reading: TyreReading): Boolean {
        val history = tyreHistory.getOrPut(wheel) { ArrayDeque() }
        if (history.lastOrNull()?.at != reading.at) history.addLast(reading)
        while (reading.at - history.first().at > LEAK_WINDOW_MS) history.removeFirst()
        return history.maxOf { it.psi } - reading.psi >= LEAK_DROP_PSI
    }

    private companion object {
        const val SAMPLES_TO_RAISE = 3
        const val SAMPLES_TO_CLEAR = 20
        const val LEAK_WINDOW_MS = 10 * 60_000L
        const val LEAK_DROP_PSI = 4.0
    }
}
