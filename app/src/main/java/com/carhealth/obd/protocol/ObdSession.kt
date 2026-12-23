package com.carhealth.obd.protocol

import com.carhealth.obd.transport.Transport
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** A failure with a message that can be shown to the user as is. */
class ObdException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** What the car recorded at the moment a fault was confirmed. */
data class FreezeFrame(val code: String, val readings: Map<LivePid, Double>)

data class ScanResult(
    val vin: String?,
    val status: CarStatus?,
    /** Null in any of the three lists means the car did not answer that request. */
    val stored: List<String>?,
    val pending: List<String>?,
    val permanent: List<String>?,
    val freeze: FreezeFrame?,
    val kmWithLightOn: Int?,
    val kmSinceClear: Int?,
    val warmUpsSinceClear: Int?,
    val odometerKm: Int?,
)

/** Talks to the car through an ELM327-compatible adapter. [clearCodes] is the only call that changes anything. */
class ObdSession(private val transport: Transport) {

    private val lock = Mutex()
    private var bus: BusType = BusType.CAN_11
    private var supported: Set<Int> = emptySet()

    val livePids: List<LivePid> get() = LivePid.entries.filter { it.pid in supported }

    suspend fun start() {
        exchange("ATZ", RESET_TIMEOUT_MS)
        // Echo, linefeeds and spaces off, headers on so replies can be split by control unit.
        for (command in listOf("ATE0", "ATL0", "ATS0", "ATH1", "ATSP0")) exchange(command)
        // The first real request makes the adapter search for the car's protocol.
        val first = exchange("0100", SEARCH_TIMEOUT_MS)
        ResponseParser.findError(first)?.let { throw ObdException(it.message) }
        bus = ResponseParser.busType(exchange("ATDPN"))
            ?: throw ObdException("This car uses a protocol the app does not support.")
        supported = ObdDecoder.decodeSupported(ResponseParser.parse(first, bus), 0x00)
        if (supported.isEmpty()) {
            throw ObdException("The car did not answer. Turn the ignition on and try again.")
        }
        for (next in 0x20..0xA0 step 0x20) {
            if (next !in supported) break
            supported = supported + ObdDecoder.decodeSupported(request(1, next), next)
        }
    }

    suspend fun scan(): ScanResult {
        val stored = codes(0x03)
        return ScanResult(
            stored = stored,
            pending = codes(0x07),
            permanent = codes(0x0A),
            status = ObdDecoder.decodeStatus(request(0x01, 0x01)),
            vin = ObdDecoder.decodeVin(request(0x09, 0x02), bus),
            freeze = if (stored.isNullOrEmpty()) null else freezeFrame(),
            kmWithLightOn = value(ScanPid.KM_WITH_LIGHT, 2),
            kmSinceClear = value(ScanPid.KM_SINCE_CLEAR, 2),
            warmUpsSinceClear = value(ScanPid.WARM_UPS_SINCE_CLEAR, 1),
            odometerKm = value(ScanPid.ODOMETER, 4)?.div(10),
        )
    }

    suspend fun read(pid: LivePid): Double? =
        ObdDecoder.pidReplies(request(0x01, pid.pid), pid.pid).firstNotNullOfOrNull(pid::decode)

    /** Erases fault codes, the freeze frame and self-test results. Refuses unless the engine is known to be off. */
    suspend fun clearCodes() {
        val rpm = read(LivePid.RPM)
            ?: throw ObdException("The app could not confirm that the engine is off, so nothing was cleared.")
        if (rpm > 0) throw ObdException("Switch the engine off and leave the ignition on. Nothing was cleared.")
        if (request(0x04).none { it.bytes.first() == 0x44 }) {
            throw ObdException("The car refused to clear its codes.")
        }
    }

    private suspend fun codes(mode: Int): List<String>? = ObdDecoder.decodeCodes(request(mode), mode, bus)

    private suspend fun freezeFrame(): FreezeFrame? {
        val code = frozen(0x02)?.takeIf { it.size >= 2 && (it[0] != 0 || it[1] != 0) } ?: return null
        val readings = listOf(LivePid.SPEED, LivePid.RPM, LivePid.COOLANT, LivePid.LOAD)
            .mapNotNull { pid -> frozen(pid.pid)?.let(pid::decode)?.let { pid to it } }
        return FreezeFrame(ObdDecoder.decodeCode(code[0], code[1]), readings.toMap())
    }

    private suspend fun frozen(pid: Int): List<Int>? =
        ObdDecoder.freezeReplies(request(0x02, pid, "00"), pid).firstOrNull()

    fun close() = transport.close()

    /** A big-endian whole number of [size] bytes, or null if the car does not offer it. */
    private suspend fun value(pid: Int, size: Int): Int? {
        if (pid !in supported) return null
        return ObdDecoder.pidReplies(request(0x01, pid), pid).firstOrNull { it.size >= size }
            ?.take(size)?.fold(0) { sum, byte -> sum * 256 + byte }
    }

    private suspend fun request(mode: Int, pid: Int? = null, suffix: String = ""): List<EcuMessage> {
        val command = listOfNotNull(mode, pid).joinToString("") { "%02X".format(java.util.Locale.ROOT, it) } + suffix
        val raw = exchange(command)
        ResponseParser.findError(raw)?.let { throw ObdException(it.message) }
        return ResponseParser.parse(raw, bus)
    }

    /**
     * Sends one command and reads up to the '>' prompt. It runs to the end even if the caller is
     * cancelled, so a late reply is never mistaken for the answer to the next command.
     */
    private suspend fun exchange(command: String, timeoutMs: Long = COMMAND_TIMEOUT_MS): String = lock.withLock {
        withContext(NonCancellable) {
            try {
                transport.write("$command\r")
                val reply = StringBuilder()
                var waited = 0L
                while (true) {
                    val chunk = transport.readAvailable()
                    if (chunk.isEmpty()) {
                        if (waited >= timeoutMs) {
                            throw ObdException("The adapter stopped answering. Check that it is powered and in range.")
                        }
                        delay(POLL_MS)
                        waited += POLL_MS
                        continue
                    }
                    // Some adapters pad replies with NUL bytes.
                    reply.append(chunk.replace("\u0000", ""))
                    if ('>' in chunk) break
                }
                reply.toString().substringBefore('>')
            } catch (e: ObdException) {
                throw e
            } catch (e: IOException) {
                throw ObdException("Lost the connection to the adapter.", e)
            }
        }
    }

    private companion object {
        const val POLL_MS = 10L
        const val COMMAND_TIMEOUT_MS = 8_000L
        const val RESET_TIMEOUT_MS = 5_000L
        const val SEARCH_TIMEOUT_MS = 25_000L
    }
}
