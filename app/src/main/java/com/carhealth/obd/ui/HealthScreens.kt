package com.carhealth.obd.ui

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.carhealth.obd.codes.Severity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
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
import com.carhealth.obd.codes.CodeLibrary
import com.carhealth.obd.data.Adapter
import com.carhealth.obd.data.ClaudeReport
import com.carhealth.obd.data.Reminder
import com.carhealth.obd.data.ScanRecord
import com.carhealth.obd.drive.CarState
import com.carhealth.obd.drive.Link
import com.carhealth.obd.health.Health
import com.carhealth.obd.health.HealthEngine
import com.carhealth.obd.health.Verdict
import com.carhealth.obd.health.format
import com.carhealth.obd.protocol.LivePid
import java.time.LocalDate

@Composable
fun HealthScreen(app: CarHealthApp, state: CarState, nav: Navigator) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val profile by app.store.profile.collectAsStateWithLifecycle()
    val history by app.store.history.collectAsStateWithLifecycle()
    val reminders by app.store.reminders.collectAsStateWithLifecycle()
    val cars by app.store.cars.collectAsStateWithLifecycle()
    val now = rememberNow()
    val health = state.health
    val link = state.link
    val busy = state.scanning || link is Link.Connecting
    val send = { scan: ScanRecord ->
        shareToClaude(context, ClaudeReport.build(profile, scan, state.liveIssues, state.tyres, history))
    }

    // A small tap when a scan finishes, so nobody has to stare at the screen.
    var felt by remember { mutableStateOf(state.scan?.at) }
    LaunchedEffect(state.scan?.at) {
        if (state.connected && state.scan?.at != felt) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        felt = state.scan?.at
    }

    StagePage(stage = {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Row(Modifier.weight(1f)) {
                Row(Modifier.clip(MaterialTheme.shapes.medium).clickable(onClickLabel = "Change car") { nav.open(if (cars.size == 1 && profile.name.isBlank()) "car/${cars.first().id}" else "cars") }.heightIn(min = 48.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Text(profile.name.ifBlank { if (cars.size == 1) "Choose your car" else "Unnamed car" }, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
                    Glyph(com.carhealth.obd.R.drawable.ic_next, size = 16.dp, tint = Stage.muted)
                }
            }
            LinkState(link)
        }
        AnimatedContent(stageWords(state, health), Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
            transitionSpec = { fadeIn(tween(420, 120)) togetherWith fadeOut(tween(160)) }, label = "verdict") { (headline, detail) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(headline, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!busy && state.scan != null) Glyph(health.verdict.icon(), size = 24.dp, tint = health.verdict.tone().strong)
                    Text(detail, style = MaterialTheme.typography.bodyLarge, color = Stage.muted)
                }
            }
        }
        CarHero(profile.body, if (busy) emptyList() else health.issues, state.connected, busy)
        if (state.tyres.isNotEmpty()) {
            TyreStrip(state.tyres, profile.targets, now)
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        val scan = state.scan
        when {
            link is Link.Off -> {
                val known = app.store.lastAdapter != null
                MainButton(if (known) "Connect" else "Connect your scanner") { if (known) app.hub.connectLast() else nav.open("connect") }
                if (known) StageLink("Use a different scanner") { nav.open("connect") }
                else StageLink("Look around with a demo car") { app.hub.connect(Adapter.Demo) }
            }
            link is Link.Connecting -> StageLink("Cancel") { app.hub.disconnect() }
            scan != null && health.issues.isNotEmpty() -> {
                MainButton("Ask Claude how to fix it", enabled = !state.scanning) { send(scan) }
                StageLink("Scan again", !state.scanning) { app.hub.scanNow() }
            }
            else -> MainButton("Scan again", enabled = !state.scanning) { app.hub.scanNow() }
        }
        val note = when {
            scan == null -> null
            scan.demo -> "This is a demo car, not yours"
            state.connected -> "Scanned ${ago(scan.at, now)}"
            else -> "Last scan ${ago(scan.at, now)}"
        }
        if (note != null) Text(note, Modifier.fillMaxWidth().padding(top = 4.dp), Stage.muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
    }) {
        if (state.scan == null && link is Link.Off) {
            SectionTitle("How it works")
            Steps(listOf(
                "Plug the scanner into the port under the dashboard.",
                "Turn the ignition on and connect.",
                "Read one clear answer: what is wrong, how urgent it is and what to do.",
            ))
        }
        if (health.issues.isNotEmpty()) {
            SectionTitle(if (health.issues.size == 1) "1 thing needs attention" else "${health.issues.size} things need attention")
            Rows(health.issues) { issue ->
                LineItem(issue.severity.icon(), issue.severity.tone(), issue.title, issue.meaning, "${issue.severity.label} · ${issue.area.label}") {
                    nav.open(issue.code?.let { "code/$it" } ?: "issue/${issue.id}")
                }
            }
        }

        if (state.connected) {
            SectionTitle("Right now")
            Rows(listOf(LivePid.COOLANT, LivePid.VOLTAGE).filter { it in state.readings }) { ReadingRow(it, state.readings) }
        }

        val today = LocalDate.now()
        val due = reminders.filter { it.state(today, profile.odometerKm) != Reminder.State.LATER }
        if (due.isNotEmpty()) {
            SectionTitle("Coming up")
            Rows(due) { ReminderItem(it, today, profile.odometerKm) { nav.open("reminders") } }
        }

        if (state.scan != null && !(state.connected && health.issues.isNotEmpty())) AskClaude { send(state.scan) }
        else if (state.scan != null) Muted("Ask Claude shares this scan, live readings, tyres and past codes with the Claude app. The last 6 characters of the VIN are left out.")

        if (state.connected && state.scan?.stored?.isNotEmpty() == true) ClearCodes(state) { app.hub.clearCodes() }
        if (state.connected) QuietButton("Disconnect") { app.hub.disconnect() }
    }
}

private fun stageWords(state: CarState, health: Health): Pair<String, String> = when {
    state.link is Link.Connecting -> "Waking up your car" to "Keep the ignition on. The first time can take half a minute."
    state.scanning -> "Checking every system" to "Reading what the car's computers have noticed."
    state.scan == null && state.link is Link.Off -> "Hear what your car is telling you" to "Plug in your scanner and get the answer in plain words."
    else -> health.verdict.headline to health.summary
}

@Composable
private fun LinkState(link: Link) {
    val (text, color) = when (link) {
        is Link.On -> (if (link.demo) "Demo" else "Connected") to LocalTones.current.good.strong
        is Link.Connecting -> "Connecting" to Stage.text
        Link.Off -> "Not connected" to Stage.muted
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Stage.muted)
    }
}

@Composable
fun AskClaude(onClick: () -> Unit) = Panel {
    Text("Ask Claude about this scan", style = MaterialTheme.typography.titleLarge)
    Muted("Shares this scan, live readings, tyres and past codes with the Claude app. The last 6 characters of the VIN are left out.")
    MainButton("Ask Claude", onClick = onClick)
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

private fun Severity.canDrive(): String = when (this) {
    Severity.STOP -> "No. Stop as soon as it is safe."
    Severity.SOON -> "Yes, gently. Get it checked soon."
    Severity.PLAN -> "Yes. Plan a repair when it suits you."
    Severity.UNKNOWN -> "Not certain. Ask before a long trip."
}

@Composable
fun CodeScreen(code: String, scan: ScanRecord?, app: CarHealthApp, nav: Navigator) {
    val context = LocalContext.current
    val info = CodeLibrary.lookup(code)
    val profile by app.store.profile.collectAsStateWithLifecycle()
    val tone = info.severity.tone()
    Page(info.title, nav::back) {
        Muted(listOfNotNull(code, info.area.label, scan?.let(HealthEngine::codeIssues)?.firstOrNull { it.code == code }?.certainty).joinToString(" · "))
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = tone.soft, contentColor = tone.ink) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(info.severity.icon(), tint = tone.strong)
                    Text("Can I drive?", style = MaterialTheme.typography.labelLarge)
                }
                Text(info.severity.canDrive(), style = MaterialTheme.typography.headlineSmall)
                Text(info.action, style = MaterialTheme.typography.bodyLarge)
            }
        }
        SectionTitle("What it means")
        Text(info.meaning, style = MaterialTheme.typography.bodyLarge)
        scan?.freeze?.takeIf { it.code == code && it.readings.isNotEmpty() }?.let { frame ->
            SectionTitle("When it happened")
            Panel {
                frame.readings.forEach { (pid, value) ->
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Muted(pid.label)
                        Text("${pid.format(value)} ${pid.unit}", style = Figure.copy(fontSize = 20.sp, lineHeight = 24.sp))
                    }
                }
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
        info.avoid?.let {
            Panel {
                Text("Do not pay for this yet", style = MaterialTheme.typography.titleMedium, color = LocalTones.current.soon.strong)
                Text("$it.", style = MaterialTheme.typography.bodyLarge)
            }
        }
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
        if (health.issues.isNotEmpty()) Rows(health.issues) { issue ->
            LineItem(issue.severity.icon(), issue.severity.tone(), issue.title, issue.meaning, issue.severity.label) { nav.open("code/${issue.code}") }
        }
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
        if (history.isNotEmpty()) Rows(history) { scan ->
            val verdict = HealthEngine.assess(scan).verdict
            LineItem(verdict.icon(), verdict.tone(), summary(scan, verdict), dateTime(context, scan.at),
                if (scan.beforeClear) "Codes cleared after this" else null) { nav.open("scan/${scan.at}") }
        }
    }
}

private fun summary(scan: ScanRecord, verdict: Verdict) = scan.allCodes.joinToString().ifEmpty { verdict.headline }

fun dateTime(context: android.content.Context, at: Long): String = DateUtils.formatDateTime(context, at,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH)
