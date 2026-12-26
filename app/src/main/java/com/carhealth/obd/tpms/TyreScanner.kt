package com.carhealth.obd.tpms

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.carhealth.obd.data.Store
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.Wheel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** Whether a scan is running, and how many Bluetooth devices of any kind it has heard. */
data class Listening(val on: Boolean = false, val devices: Int = 0)

/** Listens for tyre sensors. It only listens and never connects to a sensor. */
@SuppressLint("MissingPermission")
class TyreScanner(private val context: Context, private val store: Store) {
    private val bluetooth = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val users = mutableSetOf<String>()
    private var listener: Job? = null
    private var lastSaved = 0L
    private var lastHeardSaved = 0L
    private var startedAt = 0L

    private val _readings = MutableStateFlow(store.readTyres())
    val readings: StateFlow<Map<Wheel, TyreReading>> = _readings.asStateFlow()

    private val _nearby = MutableStateFlow(store.readHeard())
    /** Every tyre sensor heard lately, by address, including those on other cars. Kept for when they are asleep. */
    val nearby: StateFlow<Map<String, SensorSighting>> = _nearby.asStateFlow()

    private val _listening = MutableStateFlow(Listening())
    val listening: StateFlow<Listening> = _listening.asStateFlow()

    private val _recording = MutableStateFlow<List<String>?>(null)
    /** Raw broadcasts captured so far, or null when not recording. */
    val recording: StateFlow<List<String>?> = _recording.asStateFlow()

    fun hasPermission(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Why nothing can be heard right now, or null. */
    fun blockedReason(): String? = when {
        bluetooth == null -> "This phone has no Bluetooth."
        !bluetooth.isEnabled -> "Turn on Bluetooth to read your tyres."
        context.getSystemService(LocationManager::class.java)?.let(LocationManagerCompat::isLocationEnabled) == false ->
            "Turn on Location in Android's quick settings. Android needs it to pass on tyre sensor signals."
        else -> null
    }

    /** Listens until every user has called [stop]. Waits by itself for a permission, Bluetooth or Location to be turned on. */
    fun start(user: String) {
        users.add(user)
        if (listener == null) listener = scope.launch { listen() }
    }

    fun stop(user: String) {
        users.remove(user)
        if (users.isNotEmpty()) return
        listener?.cancel()
        listener = null
        silence()
    }

    /**
     * Keeps a scan running. Android can end one without a word: when Bluetooth is switched off and on, when an app starts
     * scans too often, and when one has run for long. So this starts a new scan whenever the current one looks dead.
     */
    private suspend fun listen() {
        var wide = false
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val state = _listening.value
            // With the page open, all Bluetooth devices are let in, which shows that listening works at all.
            // Android gives such a scan nothing while the screen is off, so a drive uses filters.
            val wantWide = SCREEN in users
            val age = now - startedAt
            when {
                !hasPermission() || blockedReason() != null -> if (state.on) silence()
                state.on && wide == wantWide && age < (if (wide && state.devices == 0) SILENT_MS else RENEW_MS) -> Unit
                // Android ignores apps that start more than 5 scans in 30 seconds.
                startedAt != 0L && age < SPACING_MS -> Unit
                else -> {
                    silence()
                    wide = wantWide
                    startedAt = now
                    _listening.value = Listening(startScan(wide))
                }
            }
            delay(1_000)
        }
    }

    private fun silence() {
        runCatching { bluetooth?.bluetoothLeScanner?.stopScan(callback) }
        others.clear()
        _listening.value = Listening()
    }

    fun startRecording() {
        _recording.value = emptyList()
        start(RECORDER)
    }

    /** Ends the recording and returns it as text to share. */
    fun stopRecording(): String {
        val lines = _recording.value.orEmpty()
        _recording.value = null
        stop(RECORDER)
        return "Treel tyre sensor recording. Each line: address, signal strength, company data, service data.\n" +
            "It can include other beacons nearby.\n" + lines.joinToString("\n")
    }

    /** True once Android has accepted the scan. */
    private fun startScan(wide: Boolean): Boolean {
        others.clear()
        val filters = if (wide) emptyList() else listOf(
            ScanFilter.Builder().setManufacturerData(TreelDecoder.COMPANY_ID, byteArrayOf(2, 0x15), byteArrayOf(-1, -1)).build(),
            ScanFilter.Builder().setServiceUuid(NEWER_SENSOR).build(),
        )
        val mode = if (wide) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_BALANCED
        return runCatching {
            bluetooth!!.bluetoothLeScanner.startScan(filters, ScanSettings.Builder().setScanMode(mode).build(), callback)
        }.isSuccess
    }

    private val others = mutableSetOf<String>()

    private val callback = object : ScanCallback() {
        override fun onScanFailed(errorCode: Int) { _listening.value = Listening() }

        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord ?: return
            val address = result.device.address
            if (others.add(address)) _listening.update { it.copy(devices = others.size) }
            val company = record.getManufacturerSpecificData(TreelDecoder.COMPANY_ID)
            val beacon = company != null && company.size > 1 && company[0].toInt() == 2 && company[1].toInt() == 0x15
            if (_recording.value != null && (beacon || NEWER_SENSOR in record.serviceUuids.orEmpty())) record(address, result)
            onSighting(TreelDecoder.decode(address, result.rssi, company, System.currentTimeMillis()) ?: return)
        }
    }

    internal fun onSighting(seen: SensorSighting) {
        val before = _nearby.value[seen.address]
        _nearby.update { it + (seen.address to seen) }
        if (before == null || seen.reading.at - lastHeardSaved > 60_000) {
            lastHeardSaved = seen.reading.at
            store.saveHeard(_nearby.value)
        }
        link(seen)
    }

    private fun link(seen: SensorSighting) {
        val wheel = store.sensors.value.entries.firstOrNull { it.value == seen.address }?.key ?: return
        _readings.update { it + (wheel to seen.reading) }
        if (seen.reading.at - lastSaved > 60_000) {
            lastSaved = seen.reading.at
            store.saveTyres(_readings.value)
        }
    }

    /** Shows the tyres of the car that was just selected. */
    fun carChanged() {
        lastSaved = 0
        _readings.value = store.readTyres()
        _nearby.value.values.forEach(::link)
    }

    fun assign(wheel: Wheel, address: String?) {
        store.assignSensor(wheel, address)
        _readings.update { old -> old.filterKeys { it in store.sensors.value && it != wheel } }
        address?.let { _nearby.value[it] }?.let(::link)
        store.saveTyres(_readings.value)
    }

    private fun record(address: String, result: ScanResult) {
        val record = result.scanRecord ?: return
        val company = record.manufacturerSpecificData
        val companyText = (0 until company.size()).joinToString(" ") { "%04X:%s".format(Locale.ROOT, company.keyAt(it), hex(company.valueAt(it))) }
        val serviceText = record.serviceData.orEmpty().entries.joinToString(" ") { "${it.key}:${hex(it.value)}" }
        val body = "$companyText | $serviceText"
        _recording.update { lines ->
            if (lines == null || lines.size >= MAX_LINES || lines.any { it.startsWith(address) && it.endsWith(body) }) lines
            else lines + "$address ${result.rssi} $body"
        }
    }

    private fun hex(bytes: ByteArray?) = bytes.orEmpty().joinToString("") { "%02X".format(Locale.ROOT, it) }
    private fun ByteArray?.orEmpty() = this ?: ByteArray(0)

    companion object {
        /** The user of [start] for the Tyres page. */
        const val SCREEN = "screen"
        private const val RECORDER = "recorder"
        private const val SPACING_MS = 7_000L
        private const val SILENT_MS = 30_000L
        private const val RENEW_MS = 8 * 60_000L
        private const val MAX_LINES = 300
        private val NEWER_SENSOR = ParcelUuid.fromString("0000FFE0-0000-1000-8000-00805F9B34FB")

        fun requiredPermissions(): List<String> =
            if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION)
            else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}
