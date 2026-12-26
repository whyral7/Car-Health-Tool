package com.carhealth.obd

import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.os.Looper
import android.support.v4.media.MediaMetadataCompat
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.carhealth.obd.auto.CarArt
import com.carhealth.obd.auto.CarLines
import com.carhealth.obd.auto.Mark
import com.carhealth.obd.auto.SpokenHealthService
import com.carhealth.obd.codes.Area
import com.carhealth.obd.data.*
import com.carhealth.obd.drive.Link
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.health.Verdict
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.tpms.SensorSighting
import com.carhealth.obd.tpms.TyreScanner
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.time.Duration
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h1700dp-xhdpi")
abstract class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    protected val app get() = rule.activity.app

    /** Screens are written to app/build/screens for a person to look at. */
    protected fun shot(name: String) {
        rule.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    protected fun tap(text: String) { rule.onAllNodesWithText(text).onFirst().performScrollTo().performClick(); rule.waitForIdle() }
    protected fun tab(text: String) { rule.onNodeWithText(text).performClick(); rule.waitForIdle() }

    /** The app's timers run on Android's clock, which stands still in tests unless it is moved. */
    protected fun await(what: () -> Boolean) = rule.waitUntil(20_000) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        what()
    }

    protected fun connectDemo() {
        app.store.saveProfile(CarProfile("Hyundai i20 2019", targets = TyreTargets(33.0, 33.0)))
        app.hub.connect(Adapter.Demo)
        await { app.hub.state.value.run { scan?.demo == true && !scanning && liveIssues.isNotEmpty() } }
    }

    @After fun off() {
        app.hub.disconnect()
        await { app.hub.state.value.link == Link.Off }
    }
}

/** The main journeys. Split in two so they run side by side. */
class JourneyTest : ScreensTest() {
    @Test fun `first launch and connect page`() {
        shot("01-first-launch")
        rule.onNodeWithText("Hear what your car is telling you").assertExists()
        tap("Connect your scanner")
        shot("02-connect")
    }

    @Test fun `demo car end to end`() {
        connectDemo()
        assertEquals(Verdict.SOON, app.hub.state.value.health.verdict)
        app.store.saveReminder(Reminder(ReminderKind.PUC, LocalDate.now().plusDays(9), null))
        shot("03-health")
        tap("Misfire in cylinder 1")
        shot("04-code")
        rule.onNodeWithText("Do not pay for this yet").assertExists()
        tab("Live"); shot("05-live")
        tab("Tyres"); shot("06-tyres")
        tab("Garage"); shot("07-garage")
        tap("Buying a used car?"); shot("08-used")
        assertTrue("demo scans must not enter history", app.store.history.value.isEmpty())
    }

    @Test fun `clearing asks first and is refused with the engine running`() {
        connectDemo()
        tap("Clear codes and engine light")
        rule.onNodeWithText("Clear the codes?").assertExists()
        rule.onNodeWithText("Clear codes").performClick()
        await { rule.onAllNodesWithText("Switch the engine off", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, app.hub.state.value.scan!!.stored!!.size)
    }
}

class PagesTest : ScreensTest() {
    @Test fun `garage pages`() {
        tab("Garage")
        tap("Look up a fault code")
        rule.onNodeWithText("Code or words, such as P0301 or misfire").performTextInput("P0420")
        rule.onNodeWithText("Catalytic converter efficiency low, bank 1").assertExists()
        shot("09-lookup")
        tab("Garage"); tap("Service and papers"); tap("Engine oil and filter"); shot("10-reminders")
        rule.onNodeWithText("Due at odometer, km").performTextInput("45000")
        tap("Save")
        assertEquals(45_000, app.store.reminders.value.single().dueKm)
        tab("Garage"); tap("Credits"); shot("15-credits")
        tab("Garage"); tap("Car details"); tap("7-seater SUV"); shot("11-car")
        rule.onNodeWithText("Make, model and year").performTextInput("Tata Punch")
        tap("Save")
        assertEquals("a picked type beats the name", Body.SUV7, app.store.profile.value.body)
        tap("Car details")
        rule.onNodeWithText("Front, psi").performTextInput("5")
        rule.onNodeWithText("Enter 20 to 80 psi.").assertExists()
        tab("Garage"); tap("Android Auto"); shot("12-auto")
        tab("Garage"); tap("Past scans"); shot("13-history")
    }

    @Test fun `tyres page says what it hears and lists earlier sensors`() {
        shadowOf(app).grantPermissions(*TyreScanner.requiredPermissions().toTypedArray())
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setEnabled(true)
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)
        tab("Tyres")
        await { app.tyres.listening.value.on }
        rule.onNodeWithText("Listening, but nothing", substring = true).assertExists()
        shot("14-tyres-listening")
        app.tyres.onSighting(SensorSighting("C0:11:22:A1:B2:44", -60, TyreReading(33.0, 21, System.currentTimeMillis() - 200 * 60_000)))
        rule.onAllNodesWithText("Choose a sensor").onFirst().performClick()
        rule.onNodeWithText("33 psi, 21 °C · A1:B2:44, 3 hours ago").performClick(); rule.waitForIdle()
        assertEquals(mapOf(Wheel.FRONT_LEFT to "C0:11:22:A1:B2:44"), app.store.sensors.value)
    }

    @Test @Config(qualifiers = "w360dp-h1700dp-night-xhdpi") fun `dark theme`() {
        connectDemo()
        shot("20-dark-health")
        tab("Live"); shot("21-dark-live")
    }

    @Test @Config(qualifiers = "w360dp-h1700dp-xhdpi", fontScale = 1.6f) fun `large text`() {
        connectDemo()
        shot("30-large-health")
        tab("Live"); shot("31-large-live")
    }

    @Test fun `android auto media list`() {
        connectDemo()
        val service = Robolectric.setupService(SpokenHealthService::class.java)
        assertNull("strangers must not read car data", service.onGetRoot("com.example.other", 99_999, null))
        assertNotNull(service.onGetRoot(app.packageName, android.os.Process.myUid(), null))
        val state = app.hub.state.value
        assertEquals("Get this looked at soon", CarLines.health(state).first().title)
        assertTrue(CarLines.gauges(state).any { it.title.startsWith("Coolant 90") })
        assertEquals("Low. Add air.", CarLines.tyres(state, app.store.profile.value.targets, System.currentTimeMillis())[2].detail)

        val tabs = service.items("root")
        assertEquals(listOf("Health", "Live", "Tyres"), tabs.map { it.description.title })
        val lists = tabs.associate { it.description.title to service.items(it.mediaId!!) }
        assertNotNull("the verdict has the car beside it", lists.getValue("Health").first().description.iconBitmap)
        (tabs + lists.values.flatten()).filter { it.description.iconBitmap == null }.forEach {
            val link = it.description.iconUri!!
            assertNotNull("$link must open from outside the app", app.contentResolver.openInputStream(link)!!.use(BitmapFactory::decodeStream))
        }
        assertTrue(lists.getValue("Tyres")[2].description.iconUri.toString().endsWith("/drawable/auto_soon"))
        val verdict = CarLines.verdict(state)
        val cover = service.metadata(verdict, CarLines.view(verdict, state, Body.SEDAN, TyreTargets(null, null), 0))
        assertNotNull(cover.getBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART))
        service.onDestroy()
    }

    /** Android Auto hides a hand-installed app that also claims to be a template app. */
    @Test fun `the hand installed app is a media app only`() {
        assumeTrue(BuildConfig.FLAVOR == "direct")
        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_SERVICES or PackageManager.GET_META_DATA)
        assertTrue(info.services!!.none { "CarApp" in it.name })
        assertFalse(info.applicationInfo!!.metaData.containsKey("androidx.car.app.minCarApiLevel"))
        val uses = buildList {
            val xml = app.resources.getXml(R.xml.automotive_app_desc)
            while (xml.next() != XmlPullParser.END_DOCUMENT) if (xml.eventType == XmlPullParser.START_TAG && xml.name == "uses") add(xml.getAttributeValue(null, "name"))
        }
        assertEquals(listOf("media"), uses)
    }

    /** Writes the Android Auto pictures to app/build/screens as well. */
    @Test fun `android auto pictures`() {
        connectDemo()
        val state = app.hub.state.value
        val targets = app.store.profile.value.targets
        val now = System.currentTimeMillis()
        val verdict = CarLines.verdict(state)
        val tyre = CarLines.tyres(state, targets, now)[2]
        val views = Body.entries.associate { "verdict-$it" to CarLines.view(verdict, state, it, targets, now) } +
            Body.entries.associate { "tyre-$it" to CarLines.view(tyre, state, it, targets, now) } +
            ("exhaust" to CarLines.view(CarLines.health(state).first { it.area == Area.EXHAUST }, state, Body.HATCHBACK, targets, now))
        assertEquals(Mark.SOON, views.getValue("tyre-SEDAN").wheels!![Wheel.REAR_LEFT])
        assertEquals(setOf(Area.EXHAUST), views.getValue("exhaust").spots.keys)
        val folder = File("build/screens").apply { mkdirs() }
        views.forEach { (name, view) ->
            for ((kind, picture) in listOf("cover" to CarArt.cover(app, view), "tile" to CarArt.tile(app, view)))
                File(folder, "auto-$kind-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}

/** What people see without scrolling, on an ordinary phone. */
@Config(qualifiers = "w384dp-h832dp-xhdpi")
class PhoneTest : ScreensTest() {
    @Test fun `first screenful`() {
        shot("p1-first")
        connectDemo()
        shot("p2-health")
        tab("Live"); shot("p3-live")
        tab("Tyres"); shot("p4-tyres")
        listOf(Body.SEDAN, Body.SUV5, Body.SUV7).forEach { body ->
            app.store.saveProfile(app.store.profile.value.copy(pickedBody = body))
            tab("Health"); shot("p5-${body.name}")
            tab("Tyres"); shot("p6-${body.name}")
        }
    }
}
