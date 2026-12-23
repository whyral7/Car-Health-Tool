package com.carhealth.obd.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.carhealth.obd.drive.CarState
import com.carhealth.obd.health.Explain
import com.carhealth.obd.health.format
import com.carhealth.obd.protocol.LivePid

@Composable
fun LiveScreen(state: CarState, nav: Navigator) = Page("Live readings") {
    if (!state.connected) {
        Panel {
            Text("Not connected", style = MaterialTheme.typography.titleMedium)
            Muted("Connect your scanner to see what the engine is doing, with each number explained.")
            MainButton("Connect") { nav.open("connect") }
        }
        return@Page
    }
    if (state.demo) Muted("These readings come from the demo car.")
    state.livePids.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            pair.forEach { Gauge(it, state, Modifier.weight(1f)) }
            if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        }
    }
    Muted("Your car decides which readings it shares, so some may be missing.")
}

@Composable
private fun Gauge(pid: LivePid, state: CarState, modifier: Modifier) {
    val value = state.readings[pid]
    val explained = value?.let { Explain.reading(pid, it, state.readings) }
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.heightIn(min = 124.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(pid.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(value?.let(pid::format) ?: "No data", style = if (value == null) MaterialTheme.typography.titleLarge else Figure)
                if (value != null) Text(pid.unit, Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.labelMedium)
            }
            if (explained != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Glyph(explained.band.icon(), size = 18.dp, tint = explained.band.tone().strong)
                    Text(explained.text, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
