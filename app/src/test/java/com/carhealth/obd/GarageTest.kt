package com.carhealth.obd

import android.content.Context
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.carhealth.obd.data.*
import com.carhealth.obd.drive.Link
import com.carhealth.obd.drive.ReminderWorker
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.transport.DemoTransport
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.time.LocalDate
import kotlin.concurrent.thread

/** More than one car. The point of most of these is that two cars never share data. */
class GarageTest : ScreensTest() {
    private fun scan(vin: String?, at: Long, code: String = "P0420", km: Int? = null) =
        ScanRecord(at, false, vin, true, 1, emptyList(), listOf(code), emptyList(), emptyList(), null, null, null, null, km, emptyMap())

    private val store get() = app.store
    private val vinA = "TESTCAR0000000001"
    private val vinB = "TESTCAR0000000002"

    @Test fun `data from a version with one car is kept`() {
        val context = app
        context.getSharedPreferences("garage", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("car", Context.MODE_PRIVATE).edit().putString("name", "Old car").putString("fuel", "Diesel")
            .putString("adapterAddress", "00:11:22:33:44:55").putString("adapterName", "Scanner").putString("sensor_REAR_LEFT", "AA").commit()
        File(context.filesDir, "history.json").writeText(JSONArray(listOf(scan(vinA, 2).toJson(), scan(vinB, 1).toJson(), scan(vinA, 0).toJson())).toString())
        val upgraded = Store(context)
        val car = upgraded.cars.value.single()
        assertEquals("Old car", car.profile.name)
        assertEquals("the VIN seen most often", vinA, car.vin)
        assertEquals(3, upgraded.history.value.size)
        assertEquals(mapOf(Wheel.REAR_LEFT to "AA"), upgraded.sensors.value)
        assertEquals(Adapter.Bluetooth("Scanner", "00:11:22:33:44:55"), upgraded.lastAdapter)
    }

    @Test fun `each car keeps its own data`() {
        store.saveProfile(CarProfile("First", odometerKm = 100))
        store.saveScan(scan(vinA, 1))
        store.saveReminder(Reminder(ReminderKind.PUC, LocalDate.now(), null))
        store.assignSensor(Wheel.FRONT_LEFT, "AA"); store.confirmTyres(true)
        store.saveTyres(mapOf(Wheel.FRONT_LEFT to TyreReading(18.0, 20, 5)))
        val second = store.addCar(CarProfile("Second"))
        assertEquals("First", store.profile.value.name)
        app.hub.pickCar(second); rule.waitForIdle()
        assertEquals("Second", store.profile.value.name)
        assertTrue(store.history.value.isEmpty() && store.reminders.value.isEmpty() && store.sensors.value.isEmpty())
        assertFalse(store.tyresConfirmed.value)
        assertNull(app.hub.state.value.scan)
        assertTrue(app.hub.state.value.tyres.isEmpty())
        assertEquals("First", store.otherCarWith("AA")!!.label)
        store.saveScan(scan(vinB, 2))
        assertEquals("a restart reads the same", listOf(2L), Store(app).history.value.map { it.at })

        assertEquals(listOf("First, PUC certificate: due today"), ReminderWorker.dueLines(store, LocalDate.now()))
        app.hub.removeCar(second); rule.waitForIdle()
        assertEquals("First", store.cars.value.single().label)
        assertEquals(listOf(1L), store.history.value.map { it.at })
        assertEquals(18.0, app.hub.state.value.tyres.getValue(Wheel.FRONT_LEFT).psi, 0.0)
        app.hub.removeCar(store.active.value); rule.waitForIdle()
        assertEquals("the last car stays", 1, store.cars.value.size)
        assertEquals(listOf("PUC certificate: due today"), ReminderWorker.dueLines(store, LocalDate.now()))
        val third = store.addCar(CarProfile("Third"))
        assertNotEquals("ids are not used again", second, third)
        store.select(third)
        assertTrue(store.history.value.isEmpty())
    }

    @Test fun `a scan goes to the car it came from`() {
        store.saveProfile(CarProfile("First"))
        app.hub.place(scan(vinA, 1))
        assertEquals("the first scan teaches the app which car this is", vinA, store.cars.value.single().vin)

        app.hub.place(scan(vinB, 2, km = 70_000))
        assertEquals("an unknown car gets its own page", 2, store.cars.value.size)
        assertEquals(listOf(2L), store.history.value.map { it.at })
        assertEquals(70_000, store.profile.value.odometerKm)
        assertNull(store.cars.value.first().profile.odometerKm)

        app.hub.place(scan(vinA, 3))
        assertEquals("First", store.profile.value.name)
        assertEquals(listOf(3L, 1L), store.history.value.map { it.at })
        app.hub.place(scan(null, 4))
        assertEquals("a car that hides its VIN is taken at the user's word", 3, store.history.value.size)
    }

    @Test fun `asks when a saved car might be this one`() {
        store.saveProfile(CarProfile("First")); app.hub.place(scan(vinA, 1))
        val second = store.addCar(CarProfile("Maruti Baleno 2021"))
        app.hub.place(scan(vinB, 2))
        assertEquals("nothing is saved until the user answers", 1, store.history.value.size)
        rule.onNodeWithText("Which car is this?").assertExists()
        rule.onNodeWithText("Maruti Baleno 2021").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Which car is this?").assertDoesNotExist()
        assertEquals(second, store.active.value)
        assertEquals(vinB, store.cars.value.last().vin)
        assertEquals(listOf(2L), store.history.value.map { it.at })
    }

    @Test fun `add, switch and remove on screen`() {
        store.saveProfile(CarProfile("Skoda Octavia 2017"))
        tab("Garage")
        fun add(name: String) {
            tap("Add a car")
            rule.onNodeWithText("Make, model and year").performTextInput(name)
            tap("Add car")
        }
        add("Maruti Baleno 2021")
        assertEquals("Maruti Baleno 2021", store.profile.value.name)
        add("Toyota Innova Crysta 2020")     // fails if the form still holds the last car's name
        assertEquals("Toyota Innova Crysta 2020", store.profile.value.name)
        shot("16-garage-cars")
        tab("Health"); tap("Toyota Innova Crysta 2020"); shot("17-cars")
        tap("Skoda Octavia 2017")
        assertEquals("Skoda Octavia 2017", store.profile.value.name)
        shot("18-switched")
        tab("Garage"); tap("Car details"); shot("19-details")
        tap("Remove this car"); rule.onNodeWithText("Remove").performClick(); rule.waitForIdle()
        await { store.cars.value.size == 2 }
        assertEquals("Maruti Baleno 2021", store.profile.value.name)
    }

    /** A pretend scanner on the local network, so the app treats the demo car as a real one. */
    @Test fun `a real connection finds its own car`() = ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { server ->
        thread(isDaemon = true) {
            while (true) {
                val client = runCatching { server.accept() }.getOrNull() ?: return@thread
                thread(isDaemon = true) {
                    runCatching {
                        val car = DemoTransport()
                        val input = client.getInputStream().bufferedReader()
                        val command = StringBuilder()
                        while (true) {
                            val c = input.read(); if (c < 0) break
                            if (c != '\r'.code) { command.append(c.toChar()); continue }
                            car.write("$command\r"); command.clear()
                            client.getOutputStream().apply { write(car.readAvailable().toByteArray()); flush() }
                        }
                    }
                }
            }
        }
        fun scanned(times: Int) = await { app.hub.state.value.run { connected && !scanning } && store.history.value.size == times }
        val scanner = Adapter.Wifi("127.0.0.1", server.localPort)
        store.saveProfile(CarProfile("First"))
        app.hub.connect(scanner); scanned(1)
        assertEquals("DEM0CARHEALTH0001", store.cars.value.single().vin)

        val second = store.addCar(CarProfile("Second"))
        app.hub.pickCar(second)
        await { app.hub.state.value.link == Link.Off && store.active.value == second }
        app.hub.connect(scanner)
        await { store.active.value != second }
        scanned(2)
        assertEquals("First", store.profile.value.name)
        assertNull(store.cars.value.last().vin)
        store.select(second)
        assertTrue("nothing was filed under the wrong car", store.history.value.isEmpty())
    }
}
