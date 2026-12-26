package com.carhealth.obd

import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanRecord
import android.bluetooth.le.ScanResult
import android.location.LocationManager
import android.os.Looper
import com.carhealth.obd.data.Store
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.tpms.Listening
import com.carhealth.obd.tpms.TyreScanner
import com.carhealth.obd.ui.hearing
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBluetoothLeScanner
import org.robolectric.shadow.api.Shadow
import java.time.Duration

/** Listening has to survive everything a phone does to it. Addresses are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TyreScannerTest {
    private val app = RuntimeEnvironment.getApplication()
    private val adapter = app.getSystemService(BluetoothManager::class.java).adapter
    private val location = app.getSystemService(LocationManager::class.java)
    private val store = Store(app)
    private val scanner = TyreScanner(app, store)
    private val address = "C0:11:22:A1:B2:44"

    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
    private fun radio(): ShadowBluetoothLeScanner = Shadow.extract(adapter.bluetoothLeScanner)
    private fun ready() {
        shadowOf(app).grantPermissions(*TyreScanner.requiredPermissions().toTypedArray())
        shadowOf(adapter).setEnabled(true)
        shadowOf(location).setLocationEnabled(true)
    }

    private fun hear(from: String, company: String) {
        val data = company.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val bytes = byteArrayOf((data.size + 3).toByte(), -1, 0x4C, 0) + data
        val record = ScanRecord::class.java.getMethod("parseFromBytes", ByteArray::class.java).invoke(null, bytes) as ScanRecord
        val result = ScanResult(adapter.getRemoteDevice(from), 0, 1, 0, 0, 0, -60, 0, record, 0)
        radio().scanCallbacks.single().onScanResult(1, result)
    }
    private fun hearSensor() = hear(address, "0215FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFE0A1B2442197")

    @Test fun `starts by itself once Location is turned on`() {
        ready()
        shadowOf(location).setLocationEnabled(false)
        scanner.start(TyreScanner.SCREEN); pass(3)
        assertFalse(scanner.listening.value.on)
        shadowOf(location).setLocationEnabled(true); pass(3)
        assertTrue(scanner.listening.value.on)
        assertEquals(1, radio().activeScans.size)
        scanner.stop(TyreScanner.SCREEN)
        assertTrue(radio().activeScans.isEmpty())
    }

    @Test fun `starts again after Android ends the scan`() {
        ready()
        scanner.start(TyreScanner.SCREEN); pass(1)
        radio().scanCallbacks.single().onScanFailed(6)
        assertFalse(scanner.listening.value.on)
        pass(3)
        assertFalse("not at once, or Android would refuse again", scanner.listening.value.on)
        pass(7)
        assertTrue(scanner.listening.value.on)
    }

    @Test fun `starts again after Bluetooth is switched off and on`() {
        ready()
        scanner.start("drive"); pass(10)
        shadowOf(adapter).setEnabled(false); pass(2)
        assertFalse(scanner.listening.value.on)
        shadowOf(adapter).setEnabled(true); pass(10)
        assertTrue(scanner.listening.value.on)
    }

    @Test fun `opening the page many times does not flood Android`() {
        ready()
        var starts = 0
        repeat(10) {
            scanner.start(TyreScanner.SCREEN); pass(1)
            if (scanner.listening.value.on) starts++
            scanner.stop(TyreScanner.SCREEN); pass(1)
        }
        assertTrue("$starts scans in 20 seconds", starts <= 4)
        scanner.start(TyreScanner.SCREEN); pass(9)
        assertTrue(scanner.listening.value.on)
    }

    @Test fun `a sensor heard earlier can be linked after a restart`() {
        ready()
        scanner.start(TyreScanner.SCREEN); pass(1)
        hear("C0:11:22:A1:B2:99", "0215000102030405060708090A0B0C0D0E0F00010002C5")
        assertEquals(1, scanner.listening.value.devices)
        assertTrue("another beacon is not a tyre", scanner.nearby.value.isEmpty())
        hearSensor()
        assertEquals(33.0, scanner.nearby.value.getValue(address).reading.psi, 0.0)

        val later = TyreScanner(app, Store(app))
        assertEquals(setOf(address), later.nearby.value.keys)
        later.assign(Wheel.REAR_LEFT, address)
        assertEquals(33.0, later.readings.value.getValue(Wheel.REAR_LEFT).psi, 0.0)
    }

    @Test fun `a recording holds beacons only`() {
        ready()
        scanner.start(TyreScanner.SCREEN); pass(1)
        scanner.startRecording()
        hear("C0:11:22:A1:B2:98", "10050B1C")
        hearSensor()
        assertEquals(1, scanner.recording.value!!.size)
    }

    @Test fun `says what it hears`() {
        assertTrue(hearing(Listening(), 0).startsWith("Starting"))
        assertTrue(hearing(Listening(true), 0).contains("nothing on Bluetooth"))
        assertTrue(hearing(Listening(true, 9), 0).startsWith("Listening works: 9 other"))
        assertEquals("Listening. 1 tyre sensor is awake.", hearing(Listening(true, 9), 1))
    }
}
