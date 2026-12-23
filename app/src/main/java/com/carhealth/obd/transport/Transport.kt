package com.carhealth.obd.transport

import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream

/** A byte link to an ELM327-compatible adapter. */
interface Transport : Closeable {
    fun write(text: String)

    /** Returns whatever has arrived, or an empty string. Never blocks. */
    fun readAvailable(): String
}

class StreamTransport(
    private val input: InputStream,
    private val output: OutputStream,
    private val onClose: () -> Unit,
) : Transport {
    override fun write(text: String) {
        output.write(text.toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    override fun readAvailable(): String {
        val count = input.available()
        if (count <= 0) return ""
        val buffer = ByteArray(count)
        val read = input.read(buffer)
        return if (read <= 0) "" else String(buffer, 0, read, Charsets.US_ASCII)
    }

    override fun close() = onClose()
}
