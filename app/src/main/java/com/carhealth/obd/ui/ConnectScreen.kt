package com.carhealth.obd.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.carhealth.obd.CarHealthApp
import com.carhealth.obd.R
import com.carhealth.obd.data.Adapter
import com.carhealth.obd.drive.CarState
import com.carhealth.obd.transport.BluetoothConnector

@Composable
fun ConnectScreen(app: CarHealthApp, state: CarState, nav: Navigator) {
    val context = LocalContext.current
    val connector = remember { BluetoothConnector(context) }
    fun permitted() = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    var refresh by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose {} }
    val allowed = remember(refresh) { permitted() }
    val devices = remember(refresh) { if (allowed && connector.isEnabled) connector.pairedDevices() else emptyList() }

    fun connect(adapter: Adapter) {
        app.hub.connect(adapter)
        nav.tab("health")
    }

    Page("Connect", nav::back) {
        Panel {
            Text("Before you start", style = MaterialTheme.typography.titleMedium)
            Steps(listOf(
                "Plug the scanner into the port under the dashboard, near the driver's knees.",
                "Turn the ignition on. The engine can be running.",
                "Close other scanner apps, because only one can connect at a time.",
            ))
        }
        SectionTitle("Bluetooth scanner")
        when {
            !connector.isAvailable -> Muted("This phone has no Bluetooth.")
            !allowed -> {
                Muted("Android asks for Nearby devices so the app can talk to your scanner, and for Notifications so it can warn you while you drive.")
                MainButton("Allow") {
                    ask.launch(buildList {
                        if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }.toTypedArray())
                }
            }
            !connector.isEnabled -> Muted("Bluetooth is off. Turn it on, then come back here.")
            devices.isEmpty() -> Muted("No paired devices. Pair the scanner in Bluetooth settings first. The PIN is usually 1234 or 0000.")
        }
        if (devices.isNotEmpty()) {
            Rows(devices) { device ->
                val likely = BluetoothConnector.looksLikeScanner(device.name)
                LineItem(R.drawable.ic_plug, if (likely) LocalTones.current.good else LocalTones.current.quiet, device.name,
                    if (likely) "Looks like a scanner. Tap to connect." else "Tap to connect") { connect(Adapter.Bluetooth(device.name, device.address)) }
            }
        }
        if (allowed) QuietButton("Open Bluetooth settings") { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }

        WifiForm(::connect)

        SectionTitle("No scanner with you?")
        QuietButton("Try the demo car") { connect(Adapter.Demo) }
        if (state.connected) QuietButton("Disconnect") { app.hub.disconnect() }
    }
}

@Composable
private fun WifiForm(connect: (Adapter) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var host by rememberSaveable { mutableStateOf("192.168.0.10") }
    var port by rememberSaveable { mutableStateOf("35000") }
    if (!open) return QuietButton("I have a Wi-Fi scanner") { open = true }
    SectionTitle("Wi-Fi scanner")
    Muted("Join the scanner's Wi-Fi network first. These numbers suit most scanners.")
    OutlinedTextField(host, { host = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Address") }, singleLine = true)
    OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(), label = { Text("Port") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    val number = port.toIntOrNull()?.takeIf { it in 1..65535 }
    MainButton("Connect over Wi-Fi", enabled = host.isNotEmpty() && number != null) { connect(Adapter.Wifi(host, number!!)) }
}
