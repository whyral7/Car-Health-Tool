package com.carhealth.obd.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carhealth.obd.CarHealthApp
import com.carhealth.obd.drive.CarState
import com.carhealth.obd.health.Wheel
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

    DisposableEffect(allowed) {
        scanner.start("screen")
        onDispose { scanner.stop("screen") }
    }

    Page("Tyres") {
        Panel {
            CarDiagram(emptyList(), state.tyres, profile.targets, now)
            state.tyres.values.maxOfOrNull { it.at }?.let {
                Muted("Last signal ${ago(it, now)}")
            }
        }
        if (state.demo) Muted("These tyres belong to the demo car.")

        if (!allowed) {
            Panel {
                Text("Let the app hear your tyre sensors", style = MaterialTheme.typography.titleMedium)
                Muted("Your sensors broadcast over Bluetooth. Android asks for Nearby devices and Location before it passes those signals on. The app never stores or sends your location.")
                MainButton("Allow") {
                    ask.launch((TyreScanner.requiredPermissions() + android.Manifest.permission.ACCESS_COARSE_LOCATION).toTypedArray())
                }
            }
            return@Page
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
        Wheel.entries.forEach { wheel ->
            val address = sensors[wheel]
            InfoRow(com.carhealth.obd.R.drawable.ic_tyre, if (address == null) LocalTones.current.quiet else LocalTones.current.good,
                wheel.label, address?.let { "Sensor $it" } ?: "Tap to choose a sensor") { choosing = wheel }
        }
        if (nearby.isEmpty()) {
            Muted("No tyre sensors heard yet. Sensors inside tyres sleep when parked, so drive for 5 minutes and have a passenger open this page, or look right after you park.")
        }

        SectionTitle("Sensors not showing up?")
        Panel {
            Muted("Newer Treel sensors use a protected signal that this version cannot read. Record it after a drive, then send it to Claude to work out support.")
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
                    nearby.values.sortedByDescending { it.rssi }.forEach { seen ->
                        val used = sensors.entries.firstOrNull { it.value == seen.address }?.key
                        QuietButton("${seen.reading.psi.toInt()} psi, ${seen.reading.tempC} °C · ${seen.address.takeLast(8)}" +
                            (used?.let { " (${it.short})" } ?: "")) {
                            scanner.assign(wheel, seen.address)
                            app.store.confirmTyres(false)
                            choosing = null
                        }
                    }
                    if (nearby.isEmpty()) Text("No sensors heard yet.")
                }
            },
            confirmButton = { TextButton({ choosing = null }) { Text("Close") } },
            dismissButton = { if (wheel in sensors) TextButton({ scanner.assign(wheel, null); choosing = null }) { Text("Remove sensor") } },
        )
    }
}
