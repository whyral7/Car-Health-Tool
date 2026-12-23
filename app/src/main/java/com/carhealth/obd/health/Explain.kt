package com.carhealth.obd.health

import com.carhealth.obd.protocol.LivePid

enum class Band { NORMAL, INFO, WATCH, BAD }

data class Explanation(val band: Band, val text: String)

/** Limits shared by the gauges, the alerts and Android Auto, so they never disagree. */
object Limits {
    const val COOLANT_WARM = 70.0
    const val COOLANT_HOT = 110.0
    const val COOLANT_DANGER = 118.0
    const val OIL_HOT = 135.0
    const val RUNNING_RPM = 400.0

    /** Cars with smart alternators can sit near 12.5 V while driving, so this is set lower than the textbook 13.5 V. */
    const val CHARGING_LOW = 12.0
    const val CHARGING_HIGH = 15.5
    const val RESTING_LOW = 11.8
    const val TRIM_HIGH = 15.0
    const val TYRE_LOW = 0.90
    const val TYRE_DANGER = 0.75
    const val TYRE_HIGH = 1.25
    const val TYRE_MINIMUM_PSI = 20.0
    const val TYRE_HOT = 85.0
}

/** Says what one reading means in everyday words. */
object Explain {
    fun reading(pid: LivePid, value: Double, readings: Map<LivePid, Double>): Explanation {
        val running = (readings[LivePid.RPM] ?: 0.0) > Limits.RUNNING_RPM
        return when (pid) {
            LivePid.COOLANT -> when {
                value >= Limits.COOLANT_DANGER -> bad("Overheating. Stop safely.")
                value >= Limits.COOLANT_HOT -> watch("Hotter than usual")
                value >= Limits.COOLANT_WARM -> normal("Normal")
                running -> info("Warming up. Drive gently.")
                else -> info("Cold")
            }
            LivePid.VOLTAGE -> when {
                running && value < Limits.CHARGING_LOW -> bad("Battery is not charging")
                value > Limits.CHARGING_HIGH -> bad("Charging too hard")
                running -> normal("Battery is charging")
                value < Limits.RESTING_LOW -> watch("Battery is weak")
                else -> normal("Battery is fine at rest")
            }
            LivePid.RPM -> when {
                !running -> info("Engine is off")
                value > 5500 -> watch("Very high")
                else -> normal("Running")
            }
            LivePid.OIL_TEMP -> when {
                value >= Limits.OIL_HOT -> bad("Oil is too hot. Slow down.")
                value < 60 -> info("Warming up")
                else -> normal("Normal")
            }
            LivePid.SHORT_TRIM, LivePid.LONG_TRIM -> when {
                value > Limits.TRIM_HIGH -> watch("Adding a lot of extra fuel")
                value < -Limits.TRIM_HIGH -> watch("Cutting back a lot of fuel")
                else -> normal("Normal")
            }
            LivePid.LOAD -> info(if (value > 85) "Working hard" else "How hard the engine works")
            LivePid.FUEL_LEVEL -> if (value < 12) watch("Fill up soon") else normal("In the tank")
            LivePid.THROTTLE -> info("How far it is open")
            LivePid.INTAKE_TEMP -> info("Air going into the engine")
            LivePid.SPEED -> info("As the engine sees it")
        }
    }

    private fun normal(text: String) = Explanation(Band.NORMAL, text)
    private fun info(text: String) = Explanation(Band.INFO, text)
    private fun watch(text: String) = Explanation(Band.WATCH, text)
    private fun bad(text: String) = Explanation(Band.BAD, text)
}

fun LivePid.format(value: Double): String =
    String.format(java.util.Locale.ROOT, "%.${decimals}f", value).let { if (it.toDouble() == 0.0) it.removePrefix("-") else it }
