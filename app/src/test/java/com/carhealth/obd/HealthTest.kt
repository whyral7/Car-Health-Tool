package com.carhealth.obd

import com.carhealth.obd.codes.*
import com.carhealth.obd.data.*
import com.carhealth.obd.health.*
import com.carhealth.obd.protocol.*
import com.carhealth.obd.tpms.TreelDecoder
import com.carhealth.obd.transport.DemoTransport
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HealthTest {
    private fun scan(
        stored: List<String>? = emptyList(), pending: List<String>? = emptyList(), permanent: List<String>? = emptyList(),
        light: Boolean? = false, kmClear: Int? = 3000, monitors: List<Monitor> = listOf(Monitor("Catalyst", true)), at: Long = 1000,
    ) = ScanRecord(at, false, "MALBB51BLDM123456", light, stored?.size ?: 0, monitors, stored, pending, permanent, null,
        null, kmClear, null, null, emptyMap())

    @Test fun `every library entry is complete`() {
        assertTrue(CodeLibrary.all.size > 180)
        for (info in CodeLibrary.all) {
            assertTrue(info.code, CodeLibrary.isValid(info.code))
            assertTrue(info.code, info.causes.isNotEmpty() && info.tests.isNotEmpty() && !info.avoid.isNullOrBlank())
        }
    }

    @Test fun `unknown codes say so`() {
        val maker = CodeLibrary.lookup("P1326")
        assertFalse(maker.exact)
        assertEquals(Severity.UNKNOWN, maker.severity)
        assertEquals(1, CodeLibrary.search("p1326").size)
        assertTrue(CodeLibrary.search("misfire").size >= 9)
    }

    @Test fun `body type follows the model name until one is picked`() {
        val names = mapOf("Maruti Swift 2019" to Body.HATCHBACK, "Swift Dzire VXi" to Body.SEDAN, "WagonR" to Body.HATCHBACK, "Etios Liva" to Body.HATCHBACK,
            "Hyundai Creta" to Body.SUV5, "XUV700 AX7" to Body.SUV7, "XUV 300" to Body.SUV5, "MG Hector" to Body.SUV5, "MG Hector Plus" to Body.SUV7, "Honda City" to Body.SEDAN)
        names.forEach { (name, body) -> assertEquals(name, body, CarProfile(name).body) }
        assertNull(Body.guess("Velocity i200"))
        assertEquals(Body.SUV7, CarProfile("Hyundai i20", pickedBody = Body.SUV7).body)
    }

    @Test fun `verdict follows the worst problem`() {
        assertEquals(Verdict.NOT_CHECKED, HealthEngine.assess(null).verdict)
        assertEquals(Verdict.CLEAR, HealthEngine.assess(scan()).verdict)
        assertEquals(Verdict.PLAN, HealthEngine.assess(scan(listOf("P0420"))).verdict)
        assertEquals(Verdict.SOON, HealthEngine.assess(scan(listOf("P0420", "P0301"))).verdict)
        assertEquals(Verdict.STOP, HealthEngine.assess(scan(listOf("P0420", "P1326", "P0524"))).verdict)
        assertEquals(Verdict.LOOK, HealthEngine.assess(scan(listOf("P0420", "P1326"))).verdict)
    }

    @Test fun `never says clear when the car did not fully answer`() {
        assertEquals(Verdict.INCOMPLETE, HealthEngine.assess(scan(stored = null)).verdict)
        assertEquals(Verdict.INCOMPLETE, HealthEngine.assess(scan(light = null)).verdict)
        assertEquals(Verdict.INCOMPLETE, HealthEngine.assess(scan(light = true)).verdict)
    }

    private val targets = TyreTargets(33.0, 33.0)

    @Test fun `overheating is raised once and only after it holds`() {
        val watch = LiveWatch()
        val hot = mapOf(LivePid.COOLANT to 119.0, LivePid.RPM to 900.0)
        assertTrue(watch.update(hot, emptyMap(), targets, 1).isEmpty())
        assertTrue(watch.update(hot, emptyMap(), targets, 2).isEmpty())
        assertEquals(Severity.STOP, watch.update(hot, emptyMap(), targets, 3).single().severity)
        assertTrue(watch.update(hot, emptyMap(), targets, 4).isEmpty())
        repeat(20) { watch.update(mapOf(LivePid.COOLANT to 90.0), emptyMap(), targets, 5) }
        assertTrue(watch.active.isEmpty())
    }

    @Test fun `running hot then overheating raises again`() {
        val watch = LiveWatch()
        repeat(3) { watch.update(mapOf(LivePid.COOLANT to 112.0), emptyMap(), targets, 1) }
        assertEquals(Severity.SOON, watch.active.single().severity)
        assertEquals(Severity.STOP, watch.update(mapOf(LivePid.COOLANT to 120.0), emptyMap(), targets, 2).single().severity)
    }

    @Test fun `smart alternator voltage is not an alarm`() {
        val watch = LiveWatch()
        repeat(10) { watch.update(mapOf(LivePid.VOLTAGE to 12.5, LivePid.RPM to 1500.0), emptyMap(), targets, 1) }
        assertTrue(watch.active.isEmpty())
        repeat(3) { watch.update(mapOf(LivePid.VOLTAGE to 11.7, LivePid.RPM to 1500.0), emptyMap(), targets, 1) }
        assertEquals("voltage", watch.active.single().id)
    }

    @Test fun `tyre puncture, low tyre and old reading`() {
        val puncture = LiveWatch()
        for (i in 0..6) puncture.update(emptyMap(), mapOf(Wheel.REAR_LEFT to TyreReading(34.0 - i, 40, i * 60_000L)), targets, i * 60_000L)
        assertEquals(Severity.STOP, puncture.active.single().severity)
        val low = LiveWatch()
        repeat(3) { low.update(emptyMap(), mapOf(Wheel.FRONT_LEFT to TyreReading(28.0, 35, 0)), targets, 1) }
        assertEquals(Severity.SOON, low.active.single().severity)
        val stale = LiveWatch()
        repeat(3) { stale.update(emptyMap(), mapOf(Wheel.FRONT_LEFT to TyreReading(10.0, 35, 0)), targets, 3_600_000) }
        assertTrue(stale.active.isEmpty())
    }

    @Test fun `treel broadcast decodes only when it matches its own address`() {
        // The layout of a real recording, with a made-up address.
        val data = "0215FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFE0A1B2442197".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val seen = TreelDecoder.decode("C0:11:22:A1:B2:44", -60, data, 5)!!
        assertEquals(33.0, seen.reading.psi, 0.0)
        assertEquals(41, seen.reading.tempC)
        assertNull(TreelDecoder.decode("C0:11:22:A1:B3:44", -60, data, 5))
        assertNull(TreelDecoder.decode("C0:11:22:A1:B2:45", -60, data, 5))
        assertNull(TreelDecoder.decode("C0:11:22:A1:B2:44", -60, data.copyOf(10), 5))
        assertNull("another maker's beacon", TreelDecoder.decode("C0:11:22:A1:B2:44", -60, data.copyOf().also { it[5] = 0 }, 5))
    }

    @Test fun `used car check spots a recent reset`() {
        val reset = scan(permanent = listOf("P0420"), kmClear = 12,
            monitors = List(4) { Monitor("Test $it", false) })
        assertEquals(Band.BAD, UsedCarCheck.headline(UsedCarCheck.clues(reset)).first)
        assertEquals(Band.NORMAL, UsedCarCheck.headline(UsedCarCheck.clues(scan())).first)
        assertEquals(Band.INFO, UsedCarCheck.headline(UsedCarCheck.clues(scan(light = null, kmClear = null, monitors = emptyList()))).first)
    }

    @Test fun `scan survives saving`() = runTest {
        val session = ObdSession(DemoTransport()).apply { start() }
        val record = ScanRecord.from(session.scan(), mapOf(LivePid.COOLANT to 90.0), 42, true)
        assertEquals(record, ScanRecord.fromJson(JSONObject(record.toJson().toString())))
        val silent = scan(stored = null, light = null)
        assertEquals(silent, ScanRecord.fromJson(JSONObject(silent.toJson().toString())))
    }

    @Test fun `report hides the VIN serial and lists codes`() {
        val now = scan(listOf("P0301"), light = true, at = 2000)
        val text = ClaudeReport.build(CarProfile("Test car"), now, emptyList(),
            mapOf(Wheel.FRONT_LEFT to TyreReading(31.0, 40, 1500)), listOf(now, scan(listOf("P0171"), at = 1000)), ZoneOffset.UTC)
        assertFalse(text.contains("123456"))
        assertTrue(text.contains("P0301 Misfire in cylinder 1"))
        assertTrue(text.contains("P0171"))
        assertTrue(text.contains("Front left: 31 psi"))
    }

    @Test fun `reminders by date and distance`() {
        val today = LocalDate.of(2026, 12, 23)
        assertEquals(Reminder.State.SOON, Reminder(ReminderKind.PUC, today.plusDays(9), null).state(today, null))
        assertEquals(Reminder.State.OVERDUE, Reminder(ReminderKind.OIL, today.plusDays(90), 40_000).state(today, 40_100))
        assertEquals(Reminder.State.LATER, Reminder(ReminderKind.OIL, null, 40_000).state(today, null))
        assertEquals("1 day overdue", Reminder(ReminderKind.PUC, today.minusDays(1), null).describe(today, null))
    }
}
