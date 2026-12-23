package com.carhealth.obd.health

import com.carhealth.obd.data.ScanRecord

data class Clue(val band: Band, val title: String, val detail: String)

/** Looks for signs that faults were hidden before a sale. It reports clues, not proof. */
object UsedCarCheck {
    fun clues(scan: ScanRecord): List<Clue> = buildList {
        val km = scan.kmSinceClear
        when {
            km == null -> add(Clue(Band.INFO, "Distance since codes were cleared: not available", "This car does not share it."))
            km < 100 -> add(Clue(Band.BAD, "Fault codes were cleared $km km ago",
                "Ask why. A battery change also resets this, so ask for the bill."))
            km < 500 -> add(Clue(Band.WATCH, "Fault codes were cleared $km km ago",
                "Some faults take longer than this to come back. Ask what was repaired."))
            else -> add(Clue(Band.NORMAL, "No clearing in the last $km km", "Faults have had time to show up."))
        }
        val unfinished = scan.monitors.filterNot { it.complete }
        when {
            scan.monitors.isEmpty() -> add(Clue(Band.INFO, "Self-tests: not available", "The car did not report its self-tests."))
            unfinished.isEmpty() -> add(Clue(Band.NORMAL, "All ${scan.monitors.size} self-tests are finished",
                "The car has checked its own emission systems."))
            else -> add(Clue(if (unfinished.size >= 3) Band.BAD else Band.WATCH,
                "${unfinished.size} of ${scan.monitors.size} self-tests are not finished",
                "Not finished: ${unfinished.joinToString { it.name.lowercase() }}. Many unfinished tests can mean a recent reset. Scan again after a longer drive."))
        }
        val leftover = scan.permanent.orEmpty() - scan.stored.orEmpty().toSet()
        if (leftover.isNotEmpty()) {
            add(Clue(Band.BAD, "Faults cleared but not proved fixed: ${leftover.joinToString()}",
                "The car keeps these until it passes its own test. A scanner cannot erase them."))
        }
        when (scan.warningLightOn) {
            true -> add(Clue(Band.BAD, "The car is asking for its engine light to be on",
                "If the light is not lit on the dashboard, the bulb may have been disabled."))
            false -> add(Clue(Band.NORMAL, "The engine light is not requested",
                "Check that it lights up for a moment when you turn the ignition on. If it never lights, ask why."))
            null -> Unit
        }
        if (scan.vin != null) {
            add(Clue(Band.INFO, "VIN in the engine computer: ${scan.vin}",
                "Compare it with the chassis plate and the RC. All three must match."))
        } else {
            add(Clue(Band.INFO, "VIN: not available from the computer", "Compare the chassis plate with the RC by eye."))
        }
    }

    fun headline(clues: List<Clue>): Pair<Band, String> = when {
        clues.any { it.band == Band.BAD } -> Band.BAD to "Ask questions before you pay"
        clues.any { it.band == Band.WATCH } -> Band.WATCH to "Some things to clear up"
        clues.none { it.band == Band.NORMAL } -> Band.INFO to "Not enough data to tell"
        else -> Band.NORMAL to "No sign of hidden faults"
    }
}
