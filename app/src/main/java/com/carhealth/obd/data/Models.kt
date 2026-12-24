package com.carhealth.obd.data

import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.protocol.FreezeFrame
import com.carhealth.obd.protocol.LivePid
import com.carhealth.obd.protocol.Monitor
import com.carhealth.obd.protocol.ScanResult
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One saved scan. */
data class ScanRecord(
    val at: Long,
    val demo: Boolean,
    val vin: String?,
    val warningLightOn: Boolean?,
    val codeCount: Int,
    val monitors: List<Monitor>,
    val stored: List<String>?,
    val pending: List<String>?,
    val permanent: List<String>?,
    val freeze: FreezeFrame?,
    val kmWithLightOn: Int?,
    val kmSinceClear: Int?,
    val warmUpsSinceClear: Int?,
    val odometerKm: Int?,
    val readings: Map<LivePid, Double>,
    /** True when this copy was saved just before the user cleared the codes. */
    val beforeClear: Boolean = false,
) {
    val allCodes: List<String> get() = (stored.orEmpty() + pending.orEmpty() + permanent.orEmpty()).distinct()

    fun toJson(): JSONObject = JSONObject()
        .put("at", at).put("demo", demo).putOpt("vin", vin).putOpt("light", warningLightOn).put("count", codeCount)
        .put("monitors", JSONObject().apply { monitors.forEach { put(it.name, it.complete) } })
        .putOpt("stored", stored?.let(::JSONArray)).putOpt("pending", pending?.let(::JSONArray))
        .putOpt("permanent", permanent?.let(::JSONArray))
        .putOpt("freezeCode", freeze?.code).putOpt("freeze", freeze?.readings?.let(::readingsJson))
        .putOpt("kmLight", kmWithLightOn).putOpt("kmClear", kmSinceClear).putOpt("warmUps", warmUpsSinceClear)
        .putOpt("odometer", odometerKm).put("readings", readingsJson(readings)).put("beforeClear", beforeClear)

    companion object {
        fun from(result: ScanResult, readings: Map<LivePid, Double>, at: Long, demo: Boolean) = ScanRecord(
            at, demo, result.vin, result.status?.warningLightOn, result.status?.codeCount ?: 0,
            result.status?.monitors.orEmpty(), result.stored, result.pending, result.permanent, result.freeze,
            result.kmWithLightOn, result.kmSinceClear, result.warmUpsSinceClear, result.odometerKm, readings,
        )

        fun fromJson(o: JSONObject): ScanRecord = ScanRecord(
            at = o.getLong("at"),
            demo = o.optBoolean("demo"),
            vin = o.optString("vin").ifEmpty { null },
            warningLightOn = if (o.has("light")) o.getBoolean("light") else null,
            codeCount = o.optInt("count"),
            monitors = o.optJSONObject("monitors")?.let { m -> m.keys().asSequence().map { Monitor(it, m.getBoolean(it)) }.toList() }.orEmpty(),
            stored = o.strings("stored"),
            pending = o.strings("pending"),
            permanent = o.strings("permanent"),
            freeze = o.optString("freezeCode").ifEmpty { null }?.let { FreezeFrame(it, readingsFrom(o.optJSONObject("freeze"))) },
            kmWithLightOn = o.int("kmLight"),
            kmSinceClear = o.int("kmClear"),
            warmUpsSinceClear = o.int("warmUps"),
            odometerKm = o.int("odometer"),
            readings = readingsFrom(o.optJSONObject("readings")),
            beforeClear = o.optBoolean("beforeClear"),
        )

        private fun readingsJson(readings: Map<LivePid, Double>) =
            JSONObject().apply { readings.forEach { (pid, value) -> put(pid.name, value) } }

        private fun readingsFrom(o: JSONObject?): Map<LivePid, Double> =
            LivePid.entries.filter { o?.has(it.name) == true }.associateWith { o!!.getDouble(it.name) }

        private fun JSONObject.int(key: String) = if (has(key)) getInt(key) else null

        private fun JSONObject.strings(key: String) =
            optJSONArray(key)?.let { array -> List(array.length()) { array.getString(it) } }
    }
}

data class CarProfile(
    val name: String = "",
    val fuel: String = "Petrol",
    val odometerKm: Int? = null,
    val targets: TyreTargets = TyreTargets(null, null),
    val spokenAlerts: Boolean = true,
    /** Null until the user picks one. */
    val pickedBody: Body? = null,
) {
    val body: Body get() = pickedBody ?: Body.guess(name) ?: Body.SEDAN
}

enum class ReminderKind(val label: String, val usesKm: Boolean) {
    OIL("Engine oil and filter", true),
    AIR_FILTER("Air filter", true),
    COOLANT("Coolant", true),
    BRAKES("Brake pads and fluid", true),
    TYRES("Tyre rotation", true),
    BATTERY("Battery check", false),
    INSURANCE("Insurance", false),
    PUC("PUC certificate", false),
}

data class Reminder(val kind: ReminderKind, val dueDate: LocalDate?, val dueKm: Int?) {
    enum class State { OVERDUE, SOON, LATER }

    fun state(today: LocalDate, odometerKm: Int?): State {
        val days = dueDate?.let { ChronoUnit.DAYS.between(today, it) }
        val km = if (dueKm != null && odometerKm != null) dueKm - odometerKm else null
        return when {
            (days != null && days < 0) || (km != null && km < 0) -> State.OVERDUE
            (days != null && days <= 30) || (km != null && km <= 500) -> State.SOON
            else -> State.LATER
        }
    }

    fun describe(today: LocalDate, odometerKm: Int?): String = listOfNotNull(
        dueDate?.let {
            val days = ChronoUnit.DAYS.between(today, it)
            when {
                days < -1 -> "${-days} days overdue"
                days == -1L -> "1 day overdue"
                days == 0L -> "Due today"
                days == 1L -> "Due tomorrow"
                else -> "Due in $days days"
            }
        },
        dueKm?.let { due ->
            when {
                odometerKm == null -> "Due at $due km"
                due < odometerKm -> "${odometerKm - due} km overdue"
                else -> "${due - odometerKm} km left"
            }
        },
    ).joinToString(" · ")
}
