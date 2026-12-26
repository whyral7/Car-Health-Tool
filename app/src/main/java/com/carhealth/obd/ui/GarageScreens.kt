package com.carhealth.obd.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import com.carhealth.obd.data.Body
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carhealth.obd.BuildConfig
import com.carhealth.obd.CarHealthApp
import com.carhealth.obd.R
import com.carhealth.obd.codes.CodeLibrary
import com.carhealth.obd.data.CarProfile
import com.carhealth.obd.data.Reminder
import com.carhealth.obd.data.SavedCar
import com.carhealth.obd.data.ReminderKind
import com.carhealth.obd.drive.CarState
import com.carhealth.obd.health.TyreTargets
import com.carhealth.obd.health.UsedCarCheck
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class Entry(val route: String, val icon: Int, val title: String, val detail: String)

@Composable
fun GarageScreen(app: CarHealthApp, state: CarState, nav: Navigator) {
    val history by app.store.history.collectAsStateWithLifecycle()
    val reminders by app.store.reminders.collectAsStateWithLifecycle()
    val profile by app.store.profile.collectAsStateWithLifecycle()
    val quiet = LocalTones.current.quiet
    val cars by app.store.cars.collectAsStateWithLifecycle()
    val active by app.store.active.collectAsStateWithLifecycle()
    Page("Garage") {
        CarList(app, state, nav)
        SectionTitle(profile.name.ifBlank { if (cars.size == 1) "Your car" else "Unnamed car" })
        val reminderText = when (reminders.size) { 0 -> "Oil, insurance, PUC and more"; 1 -> "1 reminder set"; else -> "${reminders.size} reminders set" }
        Rows(listOf(
            Entry("car/$active", R.drawable.ic_garage, "Car details", "Name, type, fuel and tyre pressures"),
            Entry("reminders", R.drawable.ic_wrench, "Service and papers", reminderText),
            Entry("history", R.drawable.ic_scan, "Past scans", if (history.isEmpty()) "None yet" else "${history.size} saved"),
        )) { LineItem(it.icon, quiet, it.title, it.detail) { nav.open(it.route) } }
        SectionTitle("Tools")
        Rows(listOf(
            Entry("used", R.drawable.ic_info, "Buying a used car?", "Look for signs that faults were hidden"),
            Entry("codes", R.drawable.ic_search, "Look up a fault code", "Works without a scanner or internet"),
            Entry("connect", R.drawable.ic_plug, "Scanner", "Connect or change your scanner"),
            Entry("auto", R.drawable.ic_live, "Android Auto", "How to show this on your car's screen"),
            Entry("credits", R.drawable.ic_info, "Credits", "Who made the cars and the typeface"),
        )) { LineItem(it.icon, quiet, it.title, it.detail) { nav.open(it.route) } }
        Muted("Everything stays on this phone unless you share it. The app reads what the car's computers report and does not replace a mechanic's inspection.")
        Muted("Car Health ${BuildConfig.VERSION_NAME}")
    }
}

@Composable
fun CarsScreen(app: CarHealthApp, state: CarState, nav: Navigator) = Page("Your cars", nav::back) {
    CarList(app, state, nav, onPicked = { nav.tab("health") })
    Muted("Each car keeps its own scans, reminders and tyre sensors. When you connect, the app checks which car it is in and switches by itself, if the car reports its chassis number (VIN).")
}

/** Every saved car. Tapping one shows it, and tapping the one already shown opens its details. */
@Composable
private fun CarList(app: CarHealthApp, state: CarState, nav: Navigator, onPicked: () -> Unit = {}) {
    val cars by app.store.cars.collectAsStateWithLifecycle()
    val active by app.store.active.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf<SavedCar?>(null) }
    fun pick(car: SavedCar) { app.hub.pickCar(car.id); onPicked() }

    Column {
        Rows(cars) { car ->
            val on = car.id == active
            Row(
                Modifier.fillMaxWidth().semantics { selected = on }
                    .clickable(onClickLabel = if (on) "Open details" else "Show this car") {
                        if (on) nav.open("car/$active") else if (state.connected && !state.demo) asking = car else pick(car)
                    }.padding(vertical = 12.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Surface(Modifier.width(104.dp), MaterialTheme.shapes.medium, color = Stage.floor, border = if (on) BorderStroke(2.dp, Stage.text) else null) {
                    Image(painterResource(CAR_PICTURES.getValue(car.profile.body).let { if (on) it.heroLit else it.hero }), null, Modifier.padding(6.dp))
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text(car.label, style = MaterialTheme.typography.titleMedium)
                    Muted("${car.profile.body.label}, ${car.profile.fuel.lowercase()}")
                }
                if (on) Glyph(R.drawable.ic_check, "Shown now", tint = LocalTones.current.good.strong)
            }
        }
        LineItem(R.drawable.ic_add, LocalTones.current.quiet, "Add a car", "") { nav.open("car/new") }
    }

    asking?.let { car ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text("Switch to ${car.label}?") },
            text = { Text("The scanner is connected to the car shown now. Switching disconnects it.") },
            confirmButton = { TextButton({ asking = null; pick(car) }) { Text("Switch") } },
            dismissButton = { TextButton({ asking = null }) { Text("Cancel") } },
        )
    }
}

private val CARS_BY = listOf(
    Entry("https://sketchfab.com/3d-models/skoda-fabia-6d5c9e83f6434a8ba20ef04ac4597b67", R.drawable.ic_garage, "Hatchback", "\"Skoda Fabia\" by straton.geo"),
    Entry("https://sketchfab.com/3d-models/nissan-sentra-b17-4e261bd2d93a438ebdabf8cc6b41cf58", R.drawable.ic_garage, "Sedan", "\"Nissan Sentra B17\" by Davidson"),
    Entry("https://sketchfab.com/3d-models/duster-b9b2f8e358654590b69bd2f95750c3b0", R.drawable.ic_garage, "5-seater SUV", "\"Duster\" by Toady"),
    Entry("https://sketchfab.com/3d-models/generic-suv-snow-covered-wrecked-80fa8ee8cb34490390bccd54659d90b3", R.drawable.ic_garage, "7-seater SUV", "\"Generic SUV Snow covered wrecked\" by 1d_inc"),
)

/** The car models are CC BY 4.0, which asks for the maker, the licence and the changes to be named. */
@Composable
fun CreditsScreen(nav: Navigator) {
    val uris = LocalUriHandler.current
    fun open(link: String) { runCatching { uris.openUri(link) } }     // a phone without a browser stays on this page
    val quiet = LocalTones.current.quiet
    Page("Credits", nav::back) {
        Muted("The cars are 3D models by artists on Sketchfab. They are repainted and mirrored here, without the makers' badges or number plates. The car makers have no part in this app.")
        Rows(CARS_BY) { LineItem(it.icon, quiet, it.title, it.detail) { open(it.route) } }
        Rows(listOf(
            Entry("https://creativecommons.org/licenses/by/4.0/", R.drawable.ic_info, "Licence of the car models", "Creative Commons Attribution 4.0"),
            Entry("https://github.com/Instrument/instrument-sans", R.drawable.ic_info, "Typeface", "Instrument Sans by Rodrigo Fuenzalida and Jordan Egstad, SIL Open Font License"),
        )) { LineItem(it.icon, quiet, it.title, it.detail) { open(it.route) } }
    }
}

@Composable
fun UsedCarScreen(state: CarState, nav: Navigator) = Page("Used-car check", nav::back) {
    val scan = state.scan.takeIf { state.connected }
    if (scan == null) {
        Text("Plug your scanner into the car you want to buy. The app looks for codes that were wiped just before the sale.",
            style = MaterialTheme.typography.bodyLarge)
        MainButton("Connect") { nav.open("connect") }
    } else {
        val clues = UsedCarCheck.clues(scan)
        val (band, headline) = UsedCarCheck.headline(clues)
        if (scan.demo) Muted("These results come from the demo car.")
        InfoRow(band.icon(), band.tone(), headline, "These are clues, not proof. Ask the seller about each one.")
        Rows(clues) { LineItem(it.band.icon(), it.band.tone(), it.title, it.detail) }
    }
    SectionTitle("Check these by eye")
    Bullets(listOf(
        "Start the engine cold. Blue, thick white or black smoke needs an explanation.",
        "Look for uneven gaps and mismatched paint between body panels.",
        "Lift the boot floor and carpets. Mud or a damp smell can mean flood damage.",
        "Check that tyre wear is even across each tyre.",
        "Compare the RC, chassis plate and insurance papers.",
    ))
}

@Composable
fun CodeSearchScreen(nav: Navigator) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query) { CodeLibrary.search(query) }
    Page("Look up a code", nav::back) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Code or words, such as P0301 or misfire") }, singleLine = true)
        if (results.isEmpty()) Muted("Nothing found. A code is one letter and four characters, such as P0420.")
        if (results.isNotEmpty()) Rows(results.take(40)) { info ->
            LineItem(info.severity.icon(), info.severity.tone(), info.title, "", "${info.code} · ${info.severity.label}") { nav.open("code/${info.code}") }
        }
        if (results.size > 40) Muted("Showing 40 of ${results.size}. Type more to narrow it down.")
    }
}

/** Details of car [id], or an empty form for a new car when it is null. */
@Composable
fun CarScreen(id: Int?, app: CarHealthApp, state: CarState, nav: Navigator) {
    val cars by app.store.cars.collectAsStateWithLifecycle()
    val saved = cars.firstOrNull { it.id == id }
    val profile = saved?.profile ?: CarProfile()
    var removing by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(profile.name) }
    var picked by rememberSaveable { mutableStateOf(profile.pickedBody) }
    var fuel by rememberSaveable { mutableStateOf(profile.fuel) }
    var odometer by rememberSaveable { mutableStateOf(profile.odometerKm?.toString().orEmpty()) }
    var front by rememberSaveable { mutableStateOf(profile.targets.front?.toInt()?.toString().orEmpty()) }
    var rear by rememberSaveable { mutableStateOf(profile.targets.rear?.toInt()?.toString().orEmpty()) }
    fun valid(psi: String) = psi.isEmpty() || psi.toInt() in 20..80

    Page(if (id == null) "Add a car" else "Car details", nav::back) {
        OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Make, model and year") }, singleLine = true)
        SectionTitle("Type of car")
        BodyPicker(picked ?: Body.guess(name) ?: Body.SEDAN) { picked = it }
        SectionTitle("Fuel")
        Column {
            listOf("Petrol", "Petrol + CNG", "Diesel", "Hybrid").forEach { option ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(fuel == option, role = Role.RadioButton) { fuel = option },
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    RadioButton(fuel == option, null)
                    Text(option, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        NumberField(odometer, { odometer = it }, "Odometer, km", 7)
        SectionTitle("Tyre pressure")
        Muted("Copy the numbers for normal load from the sticker inside the driver's door or the fuel flap.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(front, { front = it }, "Front, psi", 2, Modifier.weight(1f), !valid(front))
            NumberField(rear, { rear = it }, "Rear, psi", 2, Modifier.weight(1f), !valid(rear))
        }
        if (!valid(front) || !valid(rear)) Text("Enter 20 to 80 psi.", color = MaterialTheme.colorScheme.error)
        if (saved != null) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(profile.spokenAlerts, role = Role.Switch) {
            app.store.saveProfile(profile.copy(spokenAlerts = it), saved.id)
        }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Speak warnings aloud", style = MaterialTheme.typography.titleMedium)
                Muted("Plays through the car's speakers when connected.")
            }
            Switch(profile.spokenAlerts, null)
        }
        MainButton(if (id == null) "Add car" else "Save", enabled = valid(front) && valid(rear) && (id != null || name.isNotBlank())) {
            val edited = profile.copy(
                name = name.trim(), pickedBody = picked, fuel = fuel, odometerKm = odometer.toIntOrNull(),
                targets = TyreTargets(front.toDoubleOrNull(), rear.toDoubleOrNull()),
            )
            if (saved != null) app.store.saveProfile(edited, saved.id)
            if (id == null) {
                val added = app.store.addCar(edited.copy(spokenAlerts = app.store.profile.value.spokenAlerts))
                // While a real car is being watched, that car stays on show.
                if (!state.connected || state.demo) app.hub.pickCar(added)
            }
            nav.back()
        }
        if (saved != null && cars.size > 1) QuietButton("Remove this car") { removing = true }
    }

    if (removing && saved != null) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text("Remove ${saved.label}?") },
        text = { Text("This deletes its scans, reminders and tyre sensors from this phone. It cannot be undone.") },
        confirmButton = { TextButton({ removing = false; nav.back(); app.hub.removeCar(saved.id) }) { Text("Remove") } },
        dismissButton = { TextButton({ removing = false }) { Text("Keep") } },
    )
}

/** Pictures of the four body types, two in a row. */
@Composable
private fun BodyPicker(selected: Body, onPick: (Body) -> Unit) = Column(Modifier.selectableGroup(), Arrangement.spacedBy(12.dp)) {
    listOf(Body.HATCHBACK, Body.SEDAN, Body.SUV5, Body.SUV7).chunked(2).forEach { pair ->
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            pair.forEach { body ->
                val on = body == selected
                Surface(
                    Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.RadioButton) { onPick(body) }, MaterialTheme.shapes.medium,
                    color = Stage.floor, contentColor = Stage.text, border = if (on) BorderStroke(2.dp, Stage.text) else null,
                ) {
                    Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(CAR_PICTURES.getValue(body).let { if (on) it.heroLit else it.hero }), null, Modifier.fillMaxWidth())
                        Row(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            if (on) Glyph(R.drawable.ic_check, size = 18.dp, tint = Stage.text)
                            Text(body.label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NumberField(
    value: String, onChange: (String) -> Unit, label: String, digits: Int, modifier: Modifier = Modifier, error: Boolean = false,
) = OutlinedTextField(value, { onChange(it.filter(Char::isDigit).take(digits)) }, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
    isError = error, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))

@Composable
fun ReminderItem(reminder: Reminder, today: LocalDate, odometerKm: Int?, onClick: () -> Unit) {
    val tones = LocalTones.current
    val (icon, tone) = when (reminder.state(today, odometerKm)) {
        Reminder.State.OVERDUE -> R.drawable.ic_warning to tones.stop
        Reminder.State.SOON -> R.drawable.ic_warning to tones.soon
        Reminder.State.LATER -> R.drawable.ic_check to tones.good
    }
    LineItem(icon, tone, reminder.kind.label, reminder.describe(today, odometerKm), onClick = onClick)
}

private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

@Composable
fun RemindersScreen(app: CarHealthApp, nav: Navigator) {
    val reminders by app.store.reminders.collectAsStateWithLifecycle()
    val profile by app.store.profile.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<ReminderKind?>(null) }
    val today = LocalDate.now()
    Page("Service and papers", nav::back) {
        Rows(ReminderKind.entries) { kind ->
            val reminder = reminders.firstOrNull { it.kind == kind }
            when {
                editing == kind -> ReminderForm(kind, reminder, onDone = { editing = null }, app)
                reminder != null -> ReminderItem(reminder, today, profile.odometerKm) { editing = kind }
                else -> LineItem(R.drawable.ic_wrench, LocalTones.current.quiet, kind.label, "Tap to set") { editing = kind }
            }
        }
        if (profile.odometerKm == null) Muted("Add your odometer reading under Car details to track service by distance.")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderForm(kind: ReminderKind, current: Reminder?, onDone: () -> Unit, app: CarHealthApp) {
    var date by rememberSaveable { mutableStateOf(current?.dueDate) }
    var km by rememberSaveable { mutableStateOf(current?.dueKm?.toString().orEmpty()) }
    var picking by remember { mutableStateOf(false) }
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
        Text(kind.label, style = MaterialTheme.typography.titleMedium)
        QuietButton(date?.let { "Due ${SHORT_DATE.format(it)}" } ?: if (kind.usesKm) "Choose a due date" else "Choose the expiry date") { picking = true }
        if (kind.usesKm) NumberField(km, { km = it }, "Due at odometer, km", 7)
        MainButton("Save", enabled = date != null || km.isNotEmpty()) {
            app.store.saveReminder(Reminder(kind, date, km.toIntOrNull()))
            onDone()
        }
        if (current != null) QuietButton("Remove") { app.store.removeReminder(kind); onDone() }
        TextButton(onDone) { Text("Cancel") }
    }
    if (picking) {
        val picker = rememberDatePickerState((date ?: LocalDate.now()).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton({
                    picker.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text("OK") }
            },
        ) { DatePicker(picker) }
    }
}

@Composable
fun AndroidAutoScreen(nav: Navigator) = Page("Android Auto", nav::back) {
    Text("Your car's screen can list the car's health, live readings and tyres. Tap a line to hear it read aloud.", style = MaterialTheme.typography.bodyLarge)
    SectionTitle("Turn it on once")
    Steps(listOf(
        "Open Android's Settings and search for Android Auto.",
        "Scroll to Version and tap it. Tap \"Version and permission info\" 10 times, until it offers developer settings, then accept.",
        "Open the three-dot menu, then Developer settings.",
        "Turn on Unknown sources.",
        "Go back, open Customise launcher and make sure Car Health is ticked.",
        "Unplug the phone from the car and plug it in again.",
    ))
    Muted("Android Auto lists Car Health beside your music apps, because Google allows only media and messaging apps from outside the Play Store. Menu names can differ between versions.")
    SectionTitle("Without Android Auto")
    Text("Spoken warnings still play through the car's speakers over Bluetooth.", style = MaterialTheme.typography.bodyLarge)
}
