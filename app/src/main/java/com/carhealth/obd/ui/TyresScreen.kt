package com.carhealth.obd.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carhealth.obd.CarHealthApp
import com.carhealth.obd.drive.CarState
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.carhealth.obd.health.Band
import com.carhealth.obd.health.TyreCheck
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.tpms.Listening
import com.carhealth.obd.tpms.TyreScanner

@Composable
fun TyresScreen(app: CarHealthApp, state: CarState) {
    val context = LocalContext.current
    val scanner = app.tyres
    val profile by app.store.profile.collectAsStateWithLifecycle()
    val sensors by app.store.sensors.collectAsStateWithLifecycle()
    val confirmed by app.store.tyresConfirmed.collectAsStateWithLifecycle()
    val nearby by scanner.nearby.collectAsStateWithLifecycle()
    val recording by scanner.recording.collectAsStateWithLifecycle()
    val now = rememberNow()
    var allowed by remember { mutableStateOf(scanner.hasPermission()) }
    var choosing by remember { mutableStateOf<Wheel?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = scanner.hasPermission() }

    // Stops when the screen goes off, so that a drive goes back to the kind of listening that works in a pocket.
    LifecycleStartEffect(allowed) {
        scanner.start(TyreScanner.SCREEN)
        onStopOrDispose { scanner.stop(TyreScanner.SCREEN) }
    }
    val listening by scanner.listening.collectAsStateWithLifecycle()

    val worst = state.tyres.filterValues { it.isFresh(now) }.map { (wheel, tyre) -> TyreCheck.explain(tyre, profile.targets.of(wheel)).band }
    val headline = when {
        worst.isEmpty() -> if (sensors.isEmpty()) "Feel every tyre" else "Waiting for your tyres"
        Band.BAD in worst -> "Stop and check a tyre"
        Band.WATCH in worst -> "A tyre needs a look"
        Band.INFO in worst -> "Your tyres, right now"
        else -> "Your tyres look good"
    }
    StagePage(stage = {
        Text(headline, Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        val seen = state.tyres.values.maxOfOrNull { it.at }
        Text(when {
            state.demo -> "These tyres belong to the demo car."
            seen != null -> "Last signal ${ago(seen, now)}"
            sensors.isNotEmpty() -> "Sensors wake up after a few minutes of driving."
            else -> "Link your JK Tyre Treel sensors to see pressure and heat at each wheel."
        }, Modifier.padding(top = 8.dp, bottom = 24.dp), Stage.muted, style = MaterialTheme.typography.bodyLarge)
        CarFromAbove(profile.body, state.tyres, profile.targets, now,
            onWheel = if (allowed && !state.demo) ({ choosing = it }) else null)
    }) {
        if (!allowed) {
            Panel {
                Text("Let the app hear your tyre sensors", style = MaterialTheme.typography.titleMedium)
                Muted("Your sensors broadcast over Bluetooth. Android asks for Nearby devices and Location before it passes those signals on. The app never stores or sends your location.")
                MainButton("Allow") {
                    ask.launch((TyreScanner.requiredPermissions() + android.Manifest.permission.ACCESS_COARSE_LOCATION).toTypedArray())
                }
            }
            return@StagePage
        }
        scanner.blockedReason()?.let { InfoRow(com.carhealth.obd.R.drawable.ic_warning, LocalTones.current.soon, "Cannot hear the sensors", it) }

        if (sensors.isNotEmpty() && !confirmed) {
            Panel {
                Text("Do these match your Treel app?", style = MaterialTheme.typography.titleMedium)
                Muted("JK Tyre does not publish how its sensors talk, so check once. Tyre alarms stay off until you confirm. A difference of 1 psi is fine.")
                MainButton("Yes, they match") { app.store.confirmTyres(true) }
                QuietButton("No, they are different") { Wheel.entries.forEach { scanner.assign(it, null) } }
            }
        }

        SectionTitle("Sensors")
        Rows(Wheel.entries) { wheel ->
            val address = sensors[wheel]
            LineItem(com.carhealth.obd.R.drawable.ic_tyre, if (address == null) LocalTones.current.quiet else LocalTones.current.good,
                wheel.label, address?.let { "Sensor $it" } ?: "Choose a sensor") { choosing = wheel }
        }
        if (Wheel.entries.any { it !in sensors }) Muted(scanner.blockedReason() ?: hearing(listening, nearby.values.count { now - it.reading.at < RECENT_MS }))

        SectionTitle("Sensors not showing up?")
        Panel {
            Muted("If a sensor is still missing after a drive, record the signals and send them to Claude to find out why.")
            when (val lines = recording) {
                null -> QuietButton("Record sensor signals") { scanner.startRecording() }
                else -> {
                    Text("${lines.size} different signals recorded", style = MaterialTheme.typography.titleMedium)
                    MainButton("Stop and send to Claude") { shareToClaude(context, scanner.stopRecording()) }
                }
            }
        }
    }

    choosing?.let { wheel ->
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text(wheel.label) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    Muted("Match the pressure with this wheel in your Treel app. Other cars' sensors can appear here too.")
                    Text(scanner.blockedReason() ?: hearing(listening, nearby.values.count { now - it.reading.at < RECENT_MS }), style = MaterialTheme.typography.bodyMedium)
                    nearby.values.sortedBy { it.address }.forEach { seen ->
                        val used = sensors.entries.firstOrNull { it.value == seen.address }?.key
                        QuietButton("${seen.reading.psi.toInt()} psi, ${seen.reading.tempC} °C · ${seen.address.takeLast(8)}" +
                            (used?.let { " (${it.short})" } ?: app.store.otherCarWith(seen.address)?.let { " (on your ${it.label})" } ?: "") + (if (now - seen.reading.at < RECENT_MS) "" else ", ${ago(seen.reading.at, now)}")) {
                            scanner.assign(wheel, seen.address)
                            app.store.confirmTyres(false)
                            choosing = null
                        }
                    }
                }
            },
            confirmButton = { TextButton({ choosing = null }) { Text("Close") } },
            dismissButton = { if (wheel in sensors) TextButton({ scanner.assign(wheel, null); choosing = null }) { Text("Remove sensor") } },
        )
    }
}

private const val RECENT_MS = 2 * 60_000L

/** Says what the phone is hearing, so that a sleeping sensor can be told from a phone that is not listening. */
internal fun hearing(listening: Listening, awake: Int): String = when {
    awake > 0 -> "Listening. $awake tyre ${if (awake == 1) "sensor is" else "sensors are"} awake."
    !listening.on -> "Starting to listen. This can take 10 seconds."
    listening.devices == 0 -> "Listening, but nothing on Bluetooth has been heard yet. If this stays for a minute, turn Bluetooth off and on."
    else -> "Listening works: ${listening.devices} other Bluetooth ${if (listening.devices == 1) "device" else "devices"} heard, but no tyre sensor is awake nearby. " +
        "They sleep when the car is parked. Drive for 5 to 10 minutes with this app connected to the car. It remembers the sensors it hears, so you can link them after you park."
}
