package com.carhealth.obd.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.tpms.SensorSighting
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

/** A car in the garage. [vin] is null until the car itself has reported it. */
data class SavedCar(val id: Int, val profile: CarProfile, val vin: String?) {
    val label get() = profile.name.ifBlank { "Unnamed car" }
}

/**
 * Everything the app remembers. It all stays on this phone.
 * Each car has its own files. The flows below are about the [active] car, the one the app is showing.
 */
class Store(private val context: Context) {
    private val garage = context.getSharedPreferences("garage", Context.MODE_PRIVATE)

    init {
        if (!garage.contains("cars")) setUpGarage()
    }

    private val _active = MutableStateFlow(garage.getInt("active", FIRST))
    /** The id of the car the app is showing. */
    val active: StateFlow<Int> = _active.asStateFlow()

    private val _cars = MutableStateFlow(readCars())
    /** Every car, in the order they were added. Never empty. */
    val cars: StateFlow<List<SavedCar>> = _cars.asStateFlow()

    private val prefs get() = prefsOf(active.value)

    // The first car keeps the file names from before there could be more than one.
    private fun prefsName(car: Int) = if (car == FIRST) "car" else "car_$car"
    private fun prefsOf(car: Int) = context.getSharedPreferences(prefsName(car), Context.MODE_PRIVATE)
    private fun historyOf(car: Int) = File(context.filesDir, if (car == FIRST) "history.json" else "history_$car.json")

    private val _profile = MutableStateFlow(readProfile(prefs))
    val profile: StateFlow<CarProfile> = _profile.asStateFlow()

    private val _history = MutableStateFlow(readHistory(historyOf(active.value)))
    /** Newest first. */
    val history: StateFlow<List<ScanRecord>> = _history.asStateFlow()

    private val _reminders = MutableStateFlow(readReminders(active.value))
    val reminders: StateFlow<List<Reminder>> = _reminders.asStateFlow()

    private val _sensors = MutableStateFlow(readSensors(active.value))
    val sensors: StateFlow<Map<Wheel, String>> = _sensors.asStateFlow()

    private val _tyresConfirmed = MutableStateFlow(prefs.getBoolean("tyresConfirmed", false))
    /** True once the user has compared a reading with the Treel app. Tyre alarms stay off until then. */
    val tyresConfirmed: StateFlow<Boolean> = _tyresConfirmed.asStateFlow()

    /** Runs once, for a new install or a version that knew only one car. */
    private fun setUpGarage() {
        val old = prefsOf(FIRST)
        val vins = readHistory(historyOf(FIRST)).mapNotNull { it.vin }.groupingBy { it }.eachCount()
        if (!old.contains("vin")) vins.maxByOrNull { it.value }?.let { old.edit { putString("vin", it.key) } }
        garage.edit {
            old.getString("adapterAddress", null)?.let { putString("adapterAddress", it) }
            old.getString("adapterName", null)?.let { putString("adapterName", it) }
            old.getInt("adapterPort", 0).takeIf { it > 0 }?.let { putInt("adapterPort", it) }
            putString("cars", "$FIRST")
        }
    }

    private fun carIds() = garage.getString("cars", null).orEmpty().split(',').mapNotNull(String::toIntOrNull).ifEmpty { listOf(FIRST) }

    private fun readCars() = carIds().map { id -> prefsOf(id).let { SavedCar(id, readProfile(it), it.getString("vin", null)) } }

    /** Adds a car and returns its id. The app keeps showing the current one. */
    fun addCar(profile: CarProfile, vin: String? = null): Int {
        // Ids are never used twice, so a new car cannot pick up a removed one's data.
        val id = garage.getInt("lastId", FIRST) + 1
        prefsOf(id).edit { vin?.let { putString("vin", it) } }
        garage.edit { putInt("lastId", id); putString("cars", (carIds() + id).joinToString(",")) }
        saveProfile(profile, id)
        return id
    }

    /** Makes [car] the one the app shows. */
    fun select(car: Int) {
        if (car == active.value || car !in carIds()) return
        garage.edit { putInt("active", car) }
        _active.value = car
        _profile.value = readProfile(prefs)
        _history.value = readHistory(historyOf(car))
        _reminders.value = readReminders(car)
        _sensors.value = readSensors(car)
        _tyresConfirmed.value = prefs.getBoolean("tyresConfirmed", false)
    }

    /** Deletes a car with its scans, reminders and tyre sensors. The car being shown cannot be removed. */
    fun removeCar(car: Int) {
        if (car == active.value) return
        garage.edit { putString("cars", (carIds() - car).joinToString(",")) }
        context.deleteSharedPreferences(prefsName(car))
        historyOf(car).delete()
        _cars.value = readCars()
    }

    fun setVin(car: Int, vin: String) {
        prefsOf(car).edit { putString("vin", vin) }
        _cars.value = readCars()
    }

    /** The scanner used last. It belongs to the phone, because one scanner can serve every car. */
    var lastAdapter: Adapter?
        get() {
            val address = garage.getString("adapterAddress", null) ?: return null
            val port = garage.getInt("adapterPort", 0)
            return if (port > 0) Adapter.Wifi(address, port) else Adapter.Bluetooth(garage.getString("adapterName", null) ?: address, address)
        }
        set(value) = garage.edit {
            when (value) {
                is Adapter.Bluetooth -> { putString("adapterAddress", value.address); putString("adapterName", value.name); remove("adapterPort") }
                is Adapter.Wifi -> { putString("adapterAddress", value.host); putInt("adapterPort", value.port) }
                else -> Unit
            }
        }

    fun saveProfile(profile: CarProfile, car: Int = active.value) {
        if (car == active.value) _profile.value = profile
        prefsOf(car).edit {
            putString("name", profile.name)
            putString("fuel", profile.fuel)
            putInt("odometer", profile.odometerKm ?: -1)
            putFloat("front", profile.targets.front?.toFloat() ?: -1f)
            putFloat("rear", profile.targets.rear?.toFloat() ?: -1f)
            putBoolean("spoken", profile.spokenAlerts)
            putString("body", profile.pickedBody?.name)
        }
        _cars.value = readCars()
    }

    private fun readProfile(prefs: SharedPreferences) = CarProfile(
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
        val file = historyOf(active.value)
        val temp = File(file.path + ".new")
        temp.writeText(text)
        temp.renameTo(file)
    }

    private fun readHistory(file: File): List<ScanRecord> = runCatching {
        val array = JSONArray(file.readText())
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

    fun readReminders(car: Int): List<Reminder> = runCatching {
        val array = JSONArray(prefsOf(car).getString("reminders", "[]"))
        List(array.length()) { array.getJSONObject(it) }.map { o ->
            Reminder(
                ReminderKind.valueOf(o.getString("kind")),
                o.optString("date").ifEmpty { null }?.let(LocalDate::parse),
                if (o.has("km")) o.getInt("km") else null,
            )
        }.sortedBy { it.kind }
    }.getOrDefault(emptyList())

    private fun readSensors(car: Int): Map<Wheel, String> =
        Wheel.entries.mapNotNull { w -> prefsOf(car).getString("sensor_$w", null)?.let { w to it } }.toMap()

    /** The other car that [address] is linked to, or null. */
    fun otherCarWith(address: String): SavedCar? = cars.value.firstOrNull { it.id != active.value && address in readSensors(it.id).values }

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

    /** Sensors heard lately, whichever car they are on. They sleep when parked, so this lets the user link them later. */
    fun saveHeard(sensors: Map<String, SensorSighting>) = garage.edit {
        putString("heard", JSONArray(sensors.values.sortedByDescending { it.reading.at }.take(MAX_HEARD).map {
            JSONObject().put("address", it.address).put("rssi", it.rssi).put("psi", it.reading.psi).put("temp", it.reading.tempC).put("at", it.reading.at)
        }).toString())
    }

    fun readHeard(): Map<String, SensorSighting> = runCatching {
        val array = JSONArray(garage.getString("heard", "[]"))
        List(array.length()) { array.getJSONObject(it) }.associate { o ->
            o.getString("address") to SensorSighting(o.getString("address"), o.getInt("rssi"), TyreReading(o.getDouble("psi"), o.getInt("temp"), o.getLong("at")))
        }
    }.getOrDefault(emptyMap())

    private companion object {
        const val MAX_HEARD = 12
        const val MAX_SCANS = 200
        const val FIRST = 1
    }
}
