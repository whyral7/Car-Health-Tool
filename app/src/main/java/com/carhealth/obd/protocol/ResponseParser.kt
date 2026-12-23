package com.carhealth.obd.protocol

/** One complete reply from one control unit, without headers, length bytes or checksum. */
data class EcuMessage(val ecu: String, val bytes: List<Int>)

enum class BusType { CAN_11, CAN_29, LEGACY }

/** Something the adapter said in place of data. */
enum class AdapterError(val marker: String, val message: String) {
    NO_CONNECTION("UNABLETOCONNECT", "The adapter works, but the car did not answer. Turn the ignition on and try again."),
    BUS_INIT("BUSINIT:ERROR", "The adapter works, but the car did not answer. Turn the ignition on and try again."),
    BUS_BUSY("BUSBUSY", "The car's data line was busy. Try again."),
    BUS_ERROR("BUSERROR", "The adapter could not read the car's data line. Reseat it in the port and try again."),
    CAN_ERROR("CANERROR", "The adapter could not read the car's data line. Turn the ignition on and reseat the adapter."),
    FEEDBACK("FBERROR", "The adapter reported a wiring fault. Reseat it in the port and try again."),
    BUFFER_FULL("BUFFERFULL", "The adapter could not keep up with the car. Try again."),
    LOW_VOLTAGE("LVRESET", "The adapter lost power. Check the car battery and reseat the adapter."),
    DATA_ERROR("DATAERROR", "The adapter received damaged data. Try again."),
    STOPPED("STOPPED", "The adapter stopped before the car finished answering. Try again."),
}

/** Turns raw ELM327 text (headers on) into messages. Pure functions, no I/O. */
object ResponseParser {

    fun findError(raw: String): AdapterError? {
        val compact = raw.uppercase().filterNot { it.isWhitespace() || it == '.' }
        return AdapterError.entries.firstOrNull { it.marker in compact }
    }

    /** Reads the reply to ATDPN, for example "A6" (automatic, protocol 6) or "3". */
    fun busType(reply: String): BusType? {
        val number = reply.trim().uppercase().let { if (it.length > 1) it.removePrefix("A") else it }
        return when (number) {
            "6", "8" -> BusType.CAN_11
            "7", "9" -> BusType.CAN_29
            "1", "2", "3", "4", "5" -> BusType.LEGACY
            else -> null
        }
    }

    fun parse(raw: String, bus: BusType): List<EcuMessage> {
        val lines = raw.uppercase()
            .split('\r', '\n')
            .map { line ->
                line.replace("SEARCHING", "").replace("BUS INIT:", "").replace("OK", "")
                    .filterNot { it.isWhitespace() || it == '.' || it == '>' }
            }
            .filter { line -> line.isNotEmpty() && line.all { it in '0'..'9' || it in 'A'..'F' } }
        return when (bus) {
            BusType.CAN_11 -> parseCan(lines, headerDigits = 3)
            BusType.CAN_29 -> parseCan(lines, headerDigits = 8)
            BusType.LEGACY -> lines.mapNotNull(::parseLegacy)
        }
    }

    private fun parseLegacy(line: String): EcuMessage? {
        val bytes = hexBytes(line) ?: return null
        // Three header bytes (priority, target, source), data, one checksum byte.
        if (bytes.size < 5) return null
        return EcuMessage(line.substring(4, 6), bytes.subList(3, bytes.size - 1))
    }

    private class Partial(val length: Int, val data: MutableList<Int>, var nextIndex: Int = 1)

    /** Joins ISO 15765-2 frames. Incomplete or out-of-order sequences are dropped, never guessed. */
    private fun parseCan(lines: List<String>, headerDigits: Int): List<EcuMessage> {
        val done = mutableListOf<EcuMessage>()
        val partials = mutableMapOf<String, Partial>()
        for (line in lines) {
            if (line.length < headerDigits + 2) continue
            val ecu = line.take(headerDigits)
            val frame = hexBytes(line.drop(headerDigits)) ?: continue
            when (frame[0] shr 4) {
                0 -> {
                    val length = frame[0] and 0x0F
                    if (length > 0 && frame.size > length) {
                        done += EcuMessage(ecu, frame.subList(1, 1 + length))
                    }
                }
                1 -> if (frame.size > 2) {
                    val length = ((frame[0] and 0x0F) shl 8) or frame[1]
                    partials[ecu] = Partial(length, frame.drop(2).toMutableList())
                }
                2 -> {
                    val partial = partials[ecu] ?: continue
                    if (frame[0] and 0x0F != partial.nextIndex) {
                        partials.remove(ecu)
                        continue
                    }
                    partial.nextIndex = (partial.nextIndex + 1) and 0x0F
                    partial.data += frame.drop(1)
                    if (partial.data.size >= partial.length) {
                        done += EcuMessage(ecu, partial.data.take(partial.length))
                        partials.remove(ecu)
                    }
                }
            }
        }
        return done
    }

    private fun hexBytes(hex: String): List<Int>? =
        if (hex.isEmpty() || hex.length % 2 != 0) null else hex.chunked(2).map { it.toInt(16) }
}
