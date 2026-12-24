package com.carhealth.obd.tpms

import com.carhealth.obd.health.TyreReading

/** A broadcast that looks like a Treel tyre sensor. */
data class SensorSighting(val address: String, val rssi: Int, val reading: TyreReading)

/**
 * Reads the unencrypted broadcast of JK Tyre Treel sensors, as described by independent open-source projects.
 * JK Tyre publishes no specification, so the app treats readings as unconfirmed until the user has compared
 * them with the Treel app.
 *
 * Layout after Apple's company id (0x004C): 02 15, 16-byte UUID, then the last 3 bytes of the sensor's address,
 * 1 byte of psi and 1 byte of °C + 110. The UUID is the same on every sensor: fifteen FF and one E0.
 * Sensors also send a second, encrypted signal, which is not needed for pressure or heat.
 */
object TreelDecoder {
    const val COMPANY_ID = 0x004C
    private const val LENGTH = 23

    fun decode(address: String, rssi: Int, data: ByteArray?, at: Long): SensorSighting? {
        if (data == null || data.size < LENGTH || data.u(0) != 0x02 || data.u(1) != 0x15) return null
        // Ordinary beacons have another UUID and do not repeat their own address, so this rejects them.
        if ((2..16).any { data.u(it) != 0xFF } || data.u(17) != 0xE0) return null
        val mac = address.split(':').mapNotNull { it.toIntOrNull(16) }
        if (mac.size != 6 || (0..2).any { data.u(18 + it) != mac[3 + it] }) return null
        val psi = data.u(21)
        val temp = data.u(22) - 110
        if (psi > 120 || temp !in -40..125) return null
        return SensorSighting(address, rssi, TyreReading(psi.toDouble(), temp, at))
    }

    private fun ByteArray.u(index: Int) = this[index].toInt() and 0xFF
}
