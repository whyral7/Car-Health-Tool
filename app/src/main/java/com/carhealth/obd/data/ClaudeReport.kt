package com.carhealth.obd.data

import com.carhealth.obd.codes.CodeLibrary
import com.carhealth.obd.health.HealthEngine
import com.carhealth.obd.health.Issue
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.health.format
import com.carhealth.obd.protocol.LivePid
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A plain-text report that a person or Claude can work from. The VIN's serial number is always left out. */
object ClaudeReport {
    private val time = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

    fun build(
        profile: CarProfile,
        scan: ScanRecord,
        live: List<Issue>,
        tyres: Map<Wheel, TyreReading>,
        history: List<ScanRecord>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = buildString {
        fun date(at: Long) = time.format(Instant.ofEpochMilli(at).atZone(zone))
        val health = HealthEngine.assess(scan, live)

        appendLine("Please help me fix my car. Explain in simple words, without jargon:")
        appendLine("1. Is it safe to drive?")
        appendLine("2. What is the most likely cause, looking at all the data together?")
        appendLine("3. What can I check myself, cheapest first?")
        appendLine("4. What should I ask a mechanic to test before I pay for parts, and what should it cost in India?")
        appendLine("Ask me about any symptoms you need to know.")
        appendLine()
        appendLine("CAR HEALTH REPORT")
        if (scan.demo) appendLine("This is demo data, not a real car.")
        appendLine("Car: ${profile.name.ifBlank { "not entered" }}, ${profile.fuel.lowercase()}")
        (scan.odometerKm ?: profile.odometerKm)?.let { appendLine("Odometer: $it km") }
        scan.vin?.let { appendLine("VIN: ${it.take(11)}****** (serial number hidden)") }
        appendLine("Scanned: ${date(scan.at)}")
        appendLine("App verdict: ${health.verdict.headline}")
        appendLine("Engine light: ${when (scan.warningLightOn) { true -> "on"; false -> "off"; null -> "not reported" }}")
        appendLine()

        appendLine("FAULT CODES")
        codeLine("Confirmed", scan.stored)
        codeLine("Pending", scan.pending)
        codeLine("Permanent", scan.permanent)
        scan.freeze?.let { frame ->
            appendLine("Snapshot when ${frame.code} was set: ${readings(frame.readings)}")
        }
        scan.kmWithLightOn?.let { appendLine("Driven with engine light on: $it km") }
        scan.kmSinceClear?.let { appendLine("Driven since codes were cleared: $it km") }
        scan.warmUpsSinceClear?.let { appendLine("Engine warm-ups since codes were cleared: $it") }
        scan.monitors.filterNot { it.complete }.takeIf { it.isNotEmpty() }
            ?.let { list -> appendLine("Self-tests not finished: ${list.joinToString { it.name }}") }

        if (scan.readings.isNotEmpty()) {
            appendLine()
            appendLine("READINGS AT SCAN")
            scan.readings.forEach { (pid, value) -> appendLine("${pid.label}: ${pid.format(value)} ${pid.unit}") }
        }
        if (live.isNotEmpty()) {
            appendLine()
            appendLine("LIVE WARNINGS")
            live.forEach { appendLine("${it.title}. ${it.meaning}") }
        }
        if (tyres.isNotEmpty()) {
            appendLine()
            appendLine("TYRES")
            tyres.forEach { (wheel, t) ->
                val target = profile.targets.of(wheel)?.let { ", door sticker ${it.toInt()} psi" }.orEmpty()
                appendLine("${wheel.label}: ${"%.0f".format(Locale.ROOT, t.psi)} psi, ${t.tempC} °C$target, read ${date(t.at)}")
            }
        }
        val earlier = history.filter { it.at < scan.at && it.demo == scan.demo }.sortedByDescending { it.at }.take(5)
        if (earlier.isNotEmpty()) {
            appendLine()
            appendLine("EARLIER SCANS")
            earlier.forEach { old ->
                val note = if (old.beforeClear) " (codes were then cleared)" else ""
                appendLine("${date(old.at)}: ${old.allCodes.joinToString().ifEmpty { "no codes" }}$note")
            }
        }
    }.trimEnd()

    private fun StringBuilder.codeLine(label: String, codes: List<String>?) = when {
        codes == null -> appendLine("$label: the car did not answer")
        codes.isEmpty() -> appendLine("$label: none")
        else -> appendLine("$label: " + codes.joinToString("; ") { "$it ${CodeLibrary.lookup(it).title}" })
    }

    private fun readings(values: Map<LivePid, Double>) =
        values.entries.joinToString { (pid, value) -> "${pid.label.lowercase()} ${pid.format(value)} ${pid.unit}" }
}
