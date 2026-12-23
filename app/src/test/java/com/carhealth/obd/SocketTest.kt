package com.carhealth.obd

import com.carhealth.obd.protocol.ObdException
import com.carhealth.obd.protocol.ObdSession
import com.carhealth.obd.transport.DemoTransport
import com.carhealth.obd.transport.StreamTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** Runs the real stream code over a real socket, with replies arriving in pieces as they do from a scanner. */
class SocketTest {
    private fun withScanner(dropAfter: Int = Int.MAX_VALUE, block: suspend (ObdSession) -> Unit) {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                val car = DemoTransport()
                server.accept().use { client ->
                    val input = client.getInputStream().bufferedReader()
                    repeat(dropAfter) {
                        val command = StringBuilder()
                        while (true) { val c = input.read(); if (c < 0) return@thread; if (c == '\r'.code) break; command.append(c.toChar()) }
                        car.write("$command\r")
                        car.readAvailable().chunked(5).forEach {
                            client.getOutputStream().apply { write(it.toByteArray()); flush() }
                            Thread.sleep(1)
                        }
                    }
                }
            }
            val socket = Socket(server.inetAddress, server.localPort)
            runBlocking { block(ObdSession(StreamTransport(socket.getInputStream(), socket.getOutputStream()) { socket.close() })) }
        }
    }

    @Test fun `scans over a real socket`() = withScanner { session ->
        session.start()
        val scan = session.scan()
        assertEquals("DEM0CARHEALTH0001", scan.vin)
        assertEquals(listOf("P0301", "P0171"), scan.stored)
        session.close()
    }

    @Test fun `a dropped connection is reported, not a crash`() = withScanner(dropAfter = 12) { session ->
        session.start()
        assertTrue(runCatching { session.scan() }.exceptionOrNull() is ObdException)
    }
}
