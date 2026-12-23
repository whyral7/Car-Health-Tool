package com.carhealth.obd.ui

import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carhealth.obd.CarHealthApp
import com.carhealth.obd.R
import com.carhealth.obd.codes.CodeLibrary
import com.carhealth.obd.data.Adapter
import com.carhealth.obd.data.ClaudeReport
import com.carhealth.obd.data.Reminder
import com.carhealth.obd.data.ScanRecord
import com.carhealth.obd.drive.CarState
import com.carhealth.obd.drive.Link
import com.carhealth.obd.health.Explain
import com.carhealth.obd.health.Health
import com.carhealth.obd.health.HealthEngine
import com.carhealth.obd.health.Verdict
import com.carhealth.obd.health.format
import com.carhealth.obd.protocol.LivePid
import java.time.LocalDate

@Composable
fun HealthScreen(app: CarHealthApp, state: CarState, nav: Navigator) {
    val context = LocalContext.current
    val profile by app.store.profile.collectAsStateWithLifecycle()
    val history by app.store.history.collectAsStateWithLifecycle()
    val reminders by app.store.reminders.collectAsStateWithLifecycle()
    val now = rememberNow()
    val health = state.health

    Page(profile.name.ifBlank { "Your car" }) {
        VerdictCard(health, state, now)

        when (val link = state.link) {
            is Link.Off -> {
                MainButton(if (app.store.lastAdapter == null) "Connect your scanner" else "Connect") {
                    if (app.store.lastAdapter == null) nav.open("connect") else app.hub.connectLast()
                }
                if (app.store.lastAdapter == null) QuietButton("Try it with a demo car") { app.hub.connect(Adapter.Demo) }
                else QuietButton("Use a different scanner") { nav.open("connect") }
            }
            is Link.Connecting -> {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Column {
                        Text("Connecting to ${link.name}", style = MaterialTheme.typography.titleMedium)
                        Muted("Keep the ignition on. This can take 30 seconds.")
                    }
                }
                QuietButton("Cancel") { app.hub.disconnect() }
            }
            is Link.On -> MainButton(if (state.scanning) "Scanning" else "Scan again", enabled = !state.scanning) { app.hub.scanNow() }
        }

        if (health.issues.isNotEmpty() || state.tyres.isNotEmpty()) {
            Panel { CarDiagram(health.issues, state.tyres, profile.targets, now) }
        }

        if (health.issues.isNotEmpty()) {
            SectionTitle("What needs attention")
            health.issues.forEach { issue -> IssueRow(issue) { nav.open(issue.code?.let { "code/$it" } ?: "issue/${issue.id}") } }
        }

        state.scan?.let { scan ->
            AskClaude { shareToClaude(context, ClaudeReport.build(profile, scan, state.liveIssues, state.tyres, history)) }
        }

        if (state.connected) {
            SectionTitle("Right now")
            listOf(LivePid.COOLANT, LivePid.VOLTAGE).forEach { pid ->
                state.readings[pid]?.let { value ->
                    val explained = Explain.reading(pid, value, state.readings)
                    InfoRow(explained.band.icon(), explained.band.tone(), "${pid.label} ${pid.format(value)} ${pid.unit}", explained.text)
                }
            }
        }

        val today = LocalDate.now()
        val due = reminders.filter { it.state(today, profile.odometerKm) != Reminder.State.LATER }
        if (due.isNotEmpty()) {
            SectionTitle("Coming up")
            due.forEach { reminder -> ReminderRow(reminder, today, profile.odometerKm) { nav.open("reminders") } }
        }

        if (state.connected && state.scan?.stored?.isNotEmpty() == true) ClearCodes(state) { app.hub.clearCodes() }
        if (state.connected) QuietButton("Disconnect") { app.hub.disconnect() }
    }
}

@Composable
private fun VerdictCard(health: Health, state: CarState, now: Long) {
    val tone = health.verdict.tone()
    Surface(Modifier.fillMaxWidth().animateContentSize(), shape = MaterialTheme.shapes.large, color = tone.soft, contentColor = tone.ink) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph(health.verdict.icon(), size = 40.dp, tint = tone.strong)
            Text(health.verdict.headline, style = MaterialTheme.typography.headlineLarge)
            Text(health.summary, style = MaterialTheme.typography.bodyLarge)
            state.scan?.let {
                Text(if (it.demo) "Demo car, not your car" else "Last scan ${ago(it.at, now)}", style = MaterialTheme.typography.labelMedium)
            }
            if (state.scanning) LinearProgressIndicator(Modifier.fillMaxWidth(), color = tone.strong)
        }
    }
}

@Composable
fun AskClaude(onClick: () -> Unit) = Panel {
    Text("Work out the fix with Claude", style = MaterialTheme.typography.titleMedium)
    Muted("Sends this scan, live readings, tyres and past codes to the Claude app. The last 6 digits of the VIN are left out.")
    MainButton("Send to Claude", onClick = onClick)
}

@Composable
private fun ClearCodes(state: CarState, onClear: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    QuietButton("Clear codes and engine light", enabled = !state.scanning) { asking = true }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Clear the codes?") },
            text = {
                Text("This does not fix the fault. It also erases the clues a mechanic needs and restarts the car's self-tests, " +
                    "which can fail a PUC check for a few days.\n\nThe app saves a copy first. The engine must be off with the ignition on.")
            },
            confirmButton = { TextButton({ asking = false; onClear() }) { Text("Clear codes") } },
            dismissButton = { TextButton({ asking = false }) { Text("Keep them") } },
        )
    }
}

/** A live problem that has no fault code, such as low tyre pressure. */
@Composable
fun IssueScreen(id: String, state: CarState, nav: Navigator) {
    val issue = state.liveIssues.firstOrNull { it.id == id }
    Page(issue?.area?.label ?: "Problem", nav::back) {
        if (issue == null) {
            Panel { Text("This has gone back to normal.", style = MaterialTheme.typography.titleMedium) }
        } else {
            InfoRow(issue.severity.icon(), issue.severity.tone(), issue.title, issue.meaning, issue.severity.label)
            SectionTitle("What to do")
            Text(issue.action, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun CodeScreen(code: String, scan: ScanRecord?, app: CarHealthApp, nav: Navigator) {
    val context = LocalContext.current
    val info = CodeLibrary.lookup(code)
    val profile by app.store.profile.collectAsStateWithLifecycle()
    Page(info.title, nav::back) {
        InfoRow(info.severity.icon(), info.severity.tone(), info.severity.label, info.action, "$code · ${info.area.label}")
        SectionTitle("What it means")
        Text(info.meaning, style = MaterialTheme.typography.bodyLarge)
        scan?.let(HealthEngine::codeIssues)?.firstOrNull { it.code == code }?.certainty?.let { Muted("$it.") }
        scan?.freeze?.takeIf { it.code == code && it.readings.isNotEmpty() }?.let { frame ->
            Panel {
                Text("When it happened", style = MaterialTheme.typography.titleMedium)
                frame.readings.forEach { (pid, value) -> Muted("${pid.label}: ${pid.format(value)} ${pid.unit}") }
            }
        }
        if (info.causes.isNotEmpty()) {
            SectionTitle("Usual causes")
            Bullets(info.causes)
            Muted("A code points to a system, not to a broken part. Test before you replace anything.")
        }
        if (profile.fuel.contains("CNG") && info.area == com.carhealth.obd.codes.Area.FUEL_AIR) {
            Muted("Your car also runs on CNG. Check if this happens on petrol, on CNG or on both, and tell the mechanic. It narrows the cause a lot.")
        }
        SectionTitle("At the mechanic")
        Panel {
            Text("Say this", style = MaterialTheme.typography.titleMedium)
            Text("\"My scanner shows $code, ${info.title.replaceFirstChar(Char::lowercase)}. Please find the cause and show me the test result before changing any part.\"",
                style = MaterialTheme.typography.bodyLarge)
        }
        Panel {
            Text("Ask for these tests", style = MaterialTheme.typography.titleMedium)
            Bullets(info.tests)
        }
        info.avoid?.let { InfoRow(R.drawable.ic_warning, LocalTones.current.soon, "Do not pay for this yet", "$it.") }
        QuietButton("Share this with a mechanic") {
            share(context, "$code: ${info.title}\n\nUsual causes: ${info.causes.joinToString().ifEmpty { "depends on the make" }}\n" +
                "Tests to do first: ${info.tests.joinToString()}")
        }
    }
}

@Composable
fun ScanScreen(at: Long?, app: CarHealthApp, nav: Navigator) {
    val context = LocalContext.current
    val history by app.store.history.collectAsStateWithLifecycle()
    val profile by app.store.profile.collectAsStateWithLifecycle()
    val scan = history.firstOrNull { it.at == at }
    Page("Past scan", nav::back) {
        if (scan == null) return@Page Muted("This scan is no longer saved.")
        val health = HealthEngine.assess(scan)
        InfoRow(health.verdict.icon(), health.verdict.tone(), health.verdict.headline, dateTime(context, scan.at))
        health.issues.forEach { issue -> IssueRow(issue) { nav.open("code/${issue.code}") } }
        if (scan.readings.isNotEmpty()) Panel {
            Text("Readings at the time", style = MaterialTheme.typography.titleMedium)
            scan.readings.forEach { (pid, value) -> Muted("${pid.label}: ${pid.format(value)} ${pid.unit}") }
        }
        AskClaude { shareToClaude(context, ClaudeReport.build(profile, scan, emptyList(), emptyMap(), history)) }
    }
}

@Composable
fun HistoryScreen(app: CarHealthApp, nav: Navigator) {
    val context = LocalContext.current
    val history by app.store.history.collectAsStateWithLifecycle()
    Page("Past scans", nav::back) {
        if (history.isEmpty()) Muted("Scans of your car appear here. Demo scans are not saved.")
        history.forEach { scan ->
            val verdict = HealthEngine.assess(scan).verdict
            InfoRow(verdict.icon(), verdict.tone(), summary(scan, verdict), dateTime(context, scan.at),
                if (scan.beforeClear) "Codes cleared after this" else null) { nav.open("scan/${scan.at}") }
        }
    }
}

private fun summary(scan: ScanRecord, verdict: Verdict) = scan.allCodes.joinToString().ifEmpty { verdict.headline }

fun dateTime(context: android.content.Context, at: Long): String = DateUtils.formatDateTime(context, at,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH)
