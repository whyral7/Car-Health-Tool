package com.carhealth.obd.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.carhealth.obd.protocol.ObdException
import java.io.IOException
import java.net.InetSocketAddress
import java.util.UUID

data class PairedDevice(val name: String, val address: String)

/** Callers must hold BLUETOOTH_CONNECT on Android 12 and later. */
@SuppressLint("MissingPermission")
class BluetoothConnector(context: Context) {
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter

    val isAvailable: Boolean get() = adapter != null
    val isEnabled: Boolean get() = adapter?.isEnabled == true

    /** Classic (not Bluetooth LE only) devices already paired in Android settings. */
    fun pairedDevices(): List<PairedDevice> = adapter?.bondedDevices.orEmpty()
        .filter { it.type != BluetoothDevice.DEVICE_TYPE_LE }
        .map { PairedDevice(it.name ?: it.address, it.address) }
        .sortedByDescending { looksLikeScanner(it.name) }

    /** Blocks for up to about 12 seconds per attempt. Call off the main thread. */
    fun connect(address: String): Transport {
        val device = adapter?.getRemoteDevice(address) ?: throw ObdException("This phone has no Bluetooth.")
        // Some low-cost adapters accept only the insecure variant.
        val attempts = listOf(
            { device.createRfcommSocketToServiceRecord(SERIAL_PORT) },
            { device.createInsecureRfcommSocketToServiceRecord(SERIAL_PORT) },
        )
        var failure: IOException? = null
        for (open in attempts) {
            val socket = open()
            try {
                socket.connect()
                return StreamTransport(socket.inputStream, socket.outputStream) { runCatching { socket.close() } }
            } catch (e: IOException) {
                failure = e
                runCatching { socket.close() }
            }
        }
        throw ObdException("Could not reach the adapter. Check that it is plugged in and no other app is using it.", failure)
    }

    companion object {
        private val SERIAL_PORT: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private val SCANNER_NAMES = listOf("obd", "elm", "vgate", "icar", "veepeak", "vlink")

        fun looksLikeScanner(name: String) = SCANNER_NAMES.any { name.contains(it, ignoreCase = true) }
    }
}

class WifiConnector(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    fun connect(host: String, port: Int): Transport {
        // Adapter hotspots have no internet, so Android may route over mobile data unless told otherwise.
        @Suppress("DEPRECATION")
        val wifi = connectivity.allNetworks.firstOrNull {
            connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } ?: throw ObdException("Join the adapter's Wi-Fi network in Android settings, then try again.")
        val socket = wifi.socketFactory.createSocket()
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), 6_000)
            return StreamTransport(socket.getInputStream(), socket.getOutputStream()) { runCatching { socket.close() } }
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw ObdException("No adapter answered at $host:$port. Check the address in the adapter's manual.", e)
        }
    }
}
