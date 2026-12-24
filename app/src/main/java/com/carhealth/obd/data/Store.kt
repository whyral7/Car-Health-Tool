package com.carhealth.obd.data

import android.content.Context
import androidx.core.content.edit
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.health.Wheel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

sealed interface Adapter {
    val name: String

    data class Bluetooth(override val name: String, val address: String) : Adapter
    data class Wifi(val host: String, val port: Int) : Adapter {
        override val name get() = "Wi-Fi scanner"
    }
    data object Demo : Adapter {
        override val name get() = "Demo car"
    }
}

/** Everything the app remembers. It all stays on this phone. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("car", Context.MODE_PRIVATE)
    private val historyFile = File(context.filesDir, "history.json")

    private val _profile = MutableStateFlow(readProfile())
    val profile: StateFlow<CarProfile> = _profile.asStateFlow()

    private val _history = MutableStateFlow(readHistory())
    /** Newest first. */
    val history: StateFlow<List<ScanRecord>> = _history.asStateFlow()

    private val _reminders = MutableStateFlow(readReminders())
    val reminders: StateFlow<List<Reminder>> = _reminders.asStateFlow()

    private val _sensors = MutableStateFlow(Wheel.entries.mapNotNull { w -> prefs.getString("sensor_$w", null)?.let { w to it } }.toMap())
    val sensors: StateFlow<Map<Wheel, String>> = _sensors.asStateFlow()

    private val _tyresConfirmed = MutableStateFlow(prefs.getBoolean("tyresConfirmed", false))
    /** True once the user has compared a reading with the Treel app. Tyre alarms stay off until then. */
    val tyresConfirmed: StateFlow<Boolean> = _tyresConfirmed.asStateFlow()

    var lastAdapter: Adapter?
        get() {
            val address = prefs.getString("adapterAddress", null) ?: return null
            val port = prefs.getInt("adapterPort", 0)
            return if (port > 0) Adapter.Wifi(address, port) else Adapter.Bluetooth(prefs.getString("adapterName", null) ?: address, address)
        }
        set(value) = prefs.edit {
            when (value) {
                is Adapter.Bluetooth -> { putString("adapterAddress", value.address); putString("adapterName", value.name); remove("adapterPort") }
                is Adapter.Wifi -> { putString("adapterAddress", value.host); putInt("adapterPort", value.port) }
                else -> Unit
            }
        }

    fun saveProfile(profile: CarProfile) {
        _profile.value = profile
        prefs.edit {
            putString("name", profile.name)
            putString("fuel", profile.fuel)
            putInt("odometer", profile.odometerKm ?: -1)
            putFloat("front", profile.targets.front?.toFloat() ?: -1f)
            putFloat("rear", profile.targets.rear?.toFloat() ?: -1f)
            putBoolean("spoken", profile.spokenAlerts)
            putString("body", profile.pickedBody?.name)
        }
    }

    private fun readProfile() = CarProfile(
        name = prefs.getString("name", null).orEmpty(),
        fuel = prefs.getString("fuel", null) ?: "Petrol",
        odometerKm = prefs.getInt("odometer", -1).takeIf { it >= 0 },
        targets = TyreTargets(
            prefs.getFloat("front", -1f).takeIf { it > 0 }?.toDouble(),
            prefs.getFloat("rear", -1f).takeIf { it > 0 }?.toDouble(),
        ),
        spokenAlerts = prefs.getBoolean("spoken", true),
        pickedBody = Body.entries.firstOrNull { it.name == prefs.getString("body", null) },
    )

    @Synchronized
    fun saveScan(record: ScanRecord) {
        _history.value = (listOf(record) + _history.value.filter { it.at != record.at }).sortedByDescending { it.at }.take(MAX_SCANS)
        val text = JSONArray(_history.value.map { it.toJson() }).toString()
        // Write beside the old file, then swap, so a crash cannot leave half a history.
        val temp = File(historyFile.path + ".new")
        temp.writeText(text)
        temp.renameTo(historyFile)
    }

    private fun readHistory(): List<ScanRecord> = runCatching {
        val array = JSONArray(historyFile.readText())
        List(array.length()) { ScanRecord.fromJson(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun saveReminder(reminder: Reminder) = writeReminders(_reminders.value.filter { it.kind != reminder.kind } + reminder)

    fun removeReminder(kind: ReminderKind) = writeReminders(_reminders.value.filter { it.kind != kind })

    private fun writeReminders(list: List<Reminder>) {
        _reminders.value = list.sortedBy { it.kind }
        val array = JSONArray(list.map {
            JSONObject().put("kind", it.kind.name).putOpt("date", it.dueDate?.toString()).putOpt("km", it.dueKm)
        })
        prefs.edit { putString("reminders", array.toString()) }
    }

    private fun readReminders(): List<Reminder> = runCatching {
        val array = JSONArray(prefs.getString("reminders", "[]"))
        List(array.length()) { array.getJSONObject(it) }.map { o ->
            Reminder(
                ReminderKind.valueOf(o.getString("kind")),
                o.optString("date").ifEmpty { null }?.let(LocalDate::parse),
                if (o.has("km")) o.getInt("km") else null,
            )
        }.sortedBy { it.kind }
    }.getOrDefault(emptyList())

    /** Links a sensor to a wheel, or unlinks the wheel when [address] is null. */
    fun assignSensor(wheel: Wheel, address: String?) {
        val next = _sensors.value.filterValues { it != address }.toMutableMap()
        if (address == null) next.remove(wheel) else next[wheel] = address
        _sensors.value = next
        prefs.edit { Wheel.entries.forEach { w -> next[w]?.let { putString("sensor_$w", it) } ?: remove("sensor_$w") } }
    }

    fun confirmTyres(confirmed: Boolean) {
        _tyresConfirmed.value = confirmed
        prefs.edit { putBoolean("tyresConfirmed", confirmed) }
    }

    fun saveTyres(readings: Map<Wheel, TyreReading>) = prefs.edit {
        putString("tyres", JSONObject().apply {
            readings.forEach { (w, r) -> put(w.name, JSONObject().put("psi", r.psi).put("temp", r.tempC).put("at", r.at)) }
        }.toString())
    }

    fun readTyres(): Map<Wheel, TyreReading> = runCatching {
        val o = JSONObject(prefs.getString("tyres", "{}")!!)
        Wheel.entries.filter { o.has(it.name) }.associateWith {
            o.getJSONObject(it.name).run { TyreReading(getDouble("psi"), getInt("temp"), getLong("at")) }
        }
    }.getOrDefault(emptyMap())

    private companion object {
        const val MAX_SCANS = 200
    }
}
