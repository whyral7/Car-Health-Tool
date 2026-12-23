package com.carhealth.obd.protocol

data class Monitor(val name: String, val complete: Boolean)

/** Mode 01 PID 01: warning light state, code count and self-test progress. */
data class CarStatus(val warningLightOn: Boolean, val codeCount: Int, val monitors: List<Monitor>)

object ObdDecoder {

    /** Two bytes to a five-character code, for example 0x01 0x33 to P0133. */
    fun decodeCode(high: Int, low: Int): String {
        val letter = "PCBU"[high shr 6]
        return "%c%d%X%02X".format(java.util.Locale.ROOT, letter, (high shr 4) and 0x03, high and 0x0F, low)
    }

    /**
     * Fault codes from a mode 03, 07 or 0A reply. Null means no control unit answered,
     * which is not the same as an answer with no codes.
     */
    fun decodeCodes(messages: List<EcuMessage>, mode: Int, bus: BusType): List<String>? {
        val replies = messages.filter { it.bytes.first() == mode + 0x40 }
        if (replies.isEmpty()) return null
        // CAN replies carry a count byte after the mode. Older protocols do not.
        val dataStart = if (bus == BusType.LEGACY) 1 else 2
        return replies.flatMap { reply ->
            reply.bytes.drop(dataStart).chunked(2)
                .filter { it.size == 2 && (it[0] != 0 || it[1] != 0) }
                .map { decodeCode(it[0], it[1]) }
        }.distinct()
    }

    /** Combines every control unit's answer: the light is on if any unit asks for it. */
    fun decodeStatus(messages: List<EcuMessage>): CarStatus? {
        val replies = pidReplies(messages, 0x01).filter { it.size >= 4 }
        if (replies.isEmpty()) return null
        val monitors = replies.flatMap { decodeMonitors(it[1], it[2], it[3]) }
            .groupBy { it.name }
            .map { (name, parts) -> Monitor(name, parts.all { it.complete }) }
        return CarStatus(
            warningLightOn = replies.any { it[0] and 0x80 != 0 },
            codeCount = replies.sumOf { it[0] and 0x7F },
            monitors = monitors,
        )
    }

    private fun decodeMonitors(b: Int, c: Int, d: Int): List<Monitor> {
        val diesel = b and 0x08 != 0
        val continuous = listOf("Misfire", "Fuel system", "Components")
        val petrolNames = listOf(
            "Catalyst", "Heated catalyst", "Fuel vapour system", "Secondary air",
            null, "Oxygen sensor", "Oxygen sensor heater", "EGR system",
        )
        val dieselNames = listOf(
            "Hydrocarbon catalyst", "NOx system", null, "Boost pressure",
            null, "Exhaust gas sensor", "Particulate filter", "EGR system",
        )
        val first = continuous.mapIndexedNotNull { bit, name ->
            if (b and (1 shl bit) != 0) Monitor(name, b and (1 shl (bit + 4)) == 0) else null
        }
        val second = (if (diesel) dieselNames else petrolNames).mapIndexedNotNull { bit, name ->
            if (name != null && c and (1 shl bit) != 0) Monitor(name, d and (1 shl bit) == 0) else null
        }
        return first + second
    }

    /** Data bytes after "41 <pid>" from every control unit that answered. */
    fun pidReplies(messages: List<EcuMessage>, pid: Int): List<List<Int>> =
        messages.map { it.bytes }
            .filter { it.size > 2 && it[0] == 0x41 && it[1] == pid }
            .map { it.drop(2) }

    /** Data bytes after "42 <pid> <frame>": the snapshot saved when a fault was confirmed. */
    fun freezeReplies(messages: List<EcuMessage>, pid: Int): List<List<Int>> =
        messages.map { it.bytes }
            .filter { it.size > 3 && it[0] == 0x42 && it[1] == pid }
            .map { it.drop(3) }

    /** PIDs flagged in a support bitmap, where [base] is 0x00, 0x20, 0x40 and so on. */
    fun decodeSupported(messages: List<EcuMessage>, base: Int): Set<Int> =
        pidReplies(messages, base).filter { it.size >= 4 }.flatMap { data ->
            (0 until 32).filter { bit -> data[bit / 8] and (0x80 shr (bit % 8)) != 0 }.map { base + it + 1 }
        }.toSet()

    fun decodeVin(messages: List<EcuMessage>, bus: BusType): String? {
        val replies = messages.filter { it.bytes.size > 3 && it.bytes[0] == 0x49 && it.bytes[1] == 0x02 }
        val ecu = replies.firstOrNull()?.ecu ?: return null
        val own = replies.filter { it.ecu == ecu }
        // Older protocols split the VIN over five numbered messages.
        val data = if (bus == BusType.LEGACY) {
            own.sortedBy { it.bytes[2] }.flatMap { it.bytes.drop(3) }
        } else {
            own.first().bytes.drop(3)
        }
        val vin = data.filter { it != 0 }.map { it.toChar() }.joinToString("")
        return vin.takeIf { it.length == 17 && it.all { c -> c in '0'..'9' || c in 'A'..'Z' } }
    }
}
