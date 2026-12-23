package com.carhealth.obd.health

enum class Wheel(val label: String, val short: String, val front: Boolean) {
    FRONT_LEFT("Front left", "FL", true),
    FRONT_RIGHT("Front right", "FR", true),
    REAR_LEFT("Rear left", "RL", false),
    REAR_RIGHT("Rear right", "RR", false),
}

data class TyreReading(val psi: Double, val tempC: Int, val at: Long) {
    fun isFresh(now: Long): Boolean = now - at < FRESH_MS

    companion object {
        /** Sensors inside tyres sleep when parked, so an older reading no longer describes the tyre. */
        const val FRESH_MS = 20 * 60_000L
    }
}

/** The pressures printed on the sticker in the driver's door frame, cold, in psi. */
data class TyreTargets(val front: Double?, val rear: Double?) {
    fun of(wheel: Wheel): Double? = if (wheel.front) front else rear
}

object TyreCheck {
    fun explain(reading: TyreReading, target: Double?): Explanation = when {
        reading.psi < Limits.TYRE_MINIMUM_PSI || (target != null && reading.psi < target * Limits.TYRE_DANGER) ->
            Explanation(Band.BAD, "Very low. Do not drive on it.")
        reading.tempC >= Limits.TYRE_HOT -> Explanation(Band.BAD, "Too hot. Stop and let it cool.")
        target == null -> Explanation(Band.INFO, "Set the door-sticker pressure")
        reading.psi < target * Limits.TYRE_LOW -> Explanation(Band.WATCH, "Low. Add air.")
        reading.psi > target * Limits.TYRE_HIGH -> Explanation(Band.WATCH, "Too high. Check when cold.")
        else -> Explanation(Band.NORMAL, "Good")
    }
}
