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
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.carhealth.obd.data.Store
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.Wheel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/** Listens for tyre sensors. It only listens and never connects to a sensor. */
@SuppressLint("MissingPermission")
class TyreScanner(private val context: Context, private val store: Store) {
    private val bluetooth = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val users = mutableSetOf<String>()
    private var lastSaved = 0L

    private val _readings = MutableStateFlow(store.readTyres())
    val readings: StateFlow<Map<Wheel, TyreReading>> = _readings.asStateFlow()

    private val _nearby = MutableStateFlow<Map<String, SensorSighting>>(emptyMap())
    /** Every matching sensor heard, by address, including those on other cars. */
    val nearby: StateFlow<Map<String, SensorSighting>> = _nearby.asStateFlow()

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

    @Synchronized
    fun start(user: String) {
        if (!hasPermission() || blockedReason() != null) return
        if (users.add(user) && users.size == 1) restart()
    }

    @Synchronized
    fun stop(user: String) {
        if (users.remove(user) && users.isEmpty()) runCatching { bluetooth?.bluetoothLeScanner?.stopScan(callback) }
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

    private fun restart() {
        val filters = listOf(
            ScanFilter.Builder().setManufacturerData(TreelDecoder.COMPANY_ID, byteArrayOf(2, 0x15), byteArrayOf(-1, -1)).build(),
            ScanFilter.Builder().setServiceUuid(NEWER_SENSOR).build(),
        )
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build()
        runCatching { bluetooth?.bluetoothLeScanner?.startScan(filters, settings, callback) }
    }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord ?: return
            val address = result.device.address
            if (_recording.value != null) record(address, result)
            val seen = TreelDecoder.decode(
                address, result.rssi, record.getManufacturerSpecificData(TreelDecoder.COMPANY_ID), System.currentTimeMillis(),
            ) ?: return
            onSighting(seen)
        }
    }

    internal fun onSighting(seen: SensorSighting) {
        _nearby.update { it + (seen.address to seen) }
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
        _nearby.value.values.forEach(::onSighting)
    }

    fun assign(wheel: Wheel, address: String?) {
        store.assignSensor(wheel, address)
        _readings.update { old -> old.filterKeys { it in store.sensors.value && it != wheel } }
        address?.let { _nearby.value[it] }?.let(::onSighting)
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
        private const val RECORDER = "recorder"
        private const val MAX_LINES = 300
        private val NEWER_SENSOR = ParcelUuid.fromString("0000FFE0-0000-1000-8000-00805F9B34FB")

        fun requiredPermissions(): List<String> =
            if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION)
            else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}
