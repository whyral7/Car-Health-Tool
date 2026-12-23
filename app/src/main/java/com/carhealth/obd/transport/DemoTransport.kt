package com.carhealth.obd.transport

import kotlin.math.sin

/** A pretend car on an 11-bit CAN bus, so the app can be tried without an adapter. */
class DemoTransport(private val engineOff: Boolean = false) : Transport {
    private var reply = ""
    private var tick = 0
    private var cleared = false

    override fun write(text: String) {
        reply = answer(text.trim()) + "\r\r>"
    }

    override fun readAvailable(): String = reply.also { reply = "" }

    override fun close() = Unit

    private fun answer(command: String): String = when (command) {
        "ATZ" -> "ELM327 v1.5"
        "ATDPN" -> "A6"
        "0100" -> "SEARCHING...\r7E8064100" + bitmap(0x00, 0x01, 0x04, 0x05, 0x06, 0x07, 0x0C, 0x0D, 0x0F, 0x11, 0x20)
        "0120" -> "7E8064120" + bitmap(0x20, 0x21, 0x2F, 0x30, 0x31, 0x40)
        "0140" -> "7E8064140" + bitmap(0x40, 0x42)
        // Light on, two codes, catalyst self-test not finished.
        "0101" -> if (cleared) "7E80641010007" + "6565" else "7E8064101820765" + "01"
        "03" -> if (cleared) "7E8024300" else "7E8064302" + "0301" + "0171"
        "07" -> if (cleared) "7E8024700" else "7E8044701" + "0420"
        "04" -> { cleared = true; "7E80144" }
        "020200" -> "7E805420200" + "0301"
        "020D00" -> "7E804420D00" + hex(62)
        "020C00" -> "7E805420C00" + "2328"
        "020500" -> "7E804420500" + hex(131)
        "020400" -> "7E804420400" + hex(150)
        "0A" -> "7E8024A00"
        // VIN reads DEM0CARHEALTH0001
        "0902" -> "7E8101449020144454D\r7E82130434152484541\r7E8224C544830303031"
        "0121" -> pid(0x21, 0, if (cleared) 0 else 146)
        "0130" -> pid(0x30, if (cleared) 0 else 88)
        "0131" -> if (cleared) pid(0x31, 0, 0) else pid(0x31, 9, 220)
        "010C" -> if (engineOff) pid(0x0C, 0, 0) else { tick++; ((820 + 60 * sin(tick / 2.0)) * 4).toInt().let { pid(0x0C, it / 256, it % 256) } }
        "010D" -> pid(0x0D, 0)
        "0105" -> pid(0x05, 130)
        "010F" -> pid(0x0F, 74)
        "0104" -> pid(0x04, (62 + 6 * sin(tick / 3.0)).toInt())
        "0111" -> pid(0x11, 38)
        "0106" -> pid(0x06, (139 + 4 * sin(tick / 1.5)).toInt())
        "0107" -> pid(0x07, 151)
        "012F" -> pid(0x2F, 140)
        "0142" -> pid(0x42, 0x37, 0x14)
        else -> if (command.startsWith("AT")) "OK" else "NO DATA"
    }

    private fun pid(pid: Int, vararg data: Int): String =
        "7E8" + hex(data.size + 2) + "41" + hex(pid) + data.joinToString("") { hex(it) }

    private fun bitmap(base: Int, vararg pids: Int): String {
        val bytes = IntArray(4)
        for (pid in pids) (pid - base - 1).let { bytes[it / 8] = bytes[it / 8] or (0x80 shr (it % 8)) }
        return bytes.joinToString("") { hex(it) }
    }

    private fun hex(value: Int) = "%02X".format(java.util.Locale.ROOT, value)
}
