package com.carhealth.obd

import com.carhealth.obd.protocol.*
import com.carhealth.obd.transport.DemoTransport
import com.carhealth.obd.transport.Transport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ProtocolTest {
    @Test fun `decodes code letters and digits`() {
        assertEquals("P0133", ObdDecoder.decodeCode(0x01, 0x33))
        assertEquals("C0035", ObdDecoder.decodeCode(0x40, 0x35))
        assertEquals("B1234", ObdDecoder.decodeCode(0x92, 0x34))
        assertEquals("U0100", ObdDecoder.decodeCode(0xC1, 0x00))
        assertEquals("P20EE", ObdDecoder.decodeCode(0x20, 0xEE))
    }

    @Test fun `joins CAN frames from two interleaved control units`() {
        val raw = "7E8100A430401330300\r7E9044301070000\r7E8210301030200000000\r\r"
        val messages = ResponseParser.parse(raw, BusType.CAN_11)
        assertEquals(setOf("P0133", "P0300", "P0301", "P0302", "P0700"),
            ObdDecoder.decodeCodes(messages, 3, BusType.CAN_11)!!.toSet())
    }

    @Test fun `drops a CAN message with a missing frame`() {
        val raw = "7E8101449020157304C\r7E82244363130313233"
        assertTrue(ResponseParser.parse(raw, BusType.CAN_11).isEmpty())
    }

    @Test fun `reads 29 bit CAN`() {
        val messages = ResponseParser.parse("18DAF110 04 43 01 01 71 00 00 00", BusType.CAN_29)
        assertEquals(listOf("P0171"), ObdDecoder.decodeCodes(messages, 3, BusType.CAN_29))
    }

    @Test fun `reads older protocol with checksum and padding`() {
        val messages = ResponseParser.parse("BUS INIT: ...OK\r486B104301330000000048", BusType.LEGACY)
        assertEquals(listOf("P0133"), ObdDecoder.decodeCodes(messages, 3, BusType.LEGACY))
    }

    @Test fun `no answer is different from no codes`() {
        assertNull(ObdDecoder.decodeCodes(ResponseParser.parse("NO DATA", BusType.CAN_11), 3, BusType.CAN_11))
        assertEquals(emptyList<String>(),
            ObdDecoder.decodeCodes(ResponseParser.parse("7E8024300", BusType.CAN_11), 3, BusType.CAN_11))
    }

    @Test fun `reads VIN from CAN and older protocols`() {
        val can = "7E8101449020144454D\r7E82130434152484541\r7E8224C544830303031"
        assertEquals("DEM0CARHEALTH0001".length, 17)
        assertEquals("DEM0CARHEALTH0001", ObdDecoder.decodeVin(ResponseParser.parse(can, BusType.CAN_11), BusType.CAN_11))
        val old = listOf("49020100000031", "49020244344750", "49020330305235", "49020435423132", "49020533343536")
            .joinToString("\r") { "486B10${it}00" }
        assertEquals("1D4GP00R55B123456", ObdDecoder.decodeVin(ResponseParser.parse(old, BusType.LEGACY), BusType.LEGACY))
    }

    @Test fun `finds adapter errors`() {
        assertEquals(AdapterError.NO_CONNECTION, ResponseParser.findError("SEARCHING...\rUNABLE TO CONNECT"))
        assertEquals(AdapterError.BUS_INIT, ResponseParser.findError("BUS INIT: ...ERROR"))
        assertNull(ResponseParser.findError("BUS INIT: ...OK\r7E8024300"))
    }

    @Test fun `protocol number survives automatic prefix`() {
        assertEquals(BusType.CAN_11, ResponseParser.busType("A6\r"))
        assertEquals(BusType.LEGACY, ResponseParser.busType("3"))
        assertNull(ResponseParser.busType("A"))
    }

    @Test fun `demo car scans end to end`() = runTest {
        val session = ObdSession(DemoTransport()).apply { start() }
        val scan = session.scan()
        assertEquals("DEM0CARHEALTH0001", scan.vin)
        assertEquals(listOf("P0301", "P0171"), scan.stored)
        assertEquals(listOf("P0420"), scan.pending)
        assertEquals(emptyList<String>(), scan.permanent)
        assertTrue(scan.status!!.warningLightOn)
        assertEquals(2, scan.status!!.codeCount)
        assertEquals(listOf("Catalyst"), scan.status!!.monitors.filterNot { it.complete }.map { it.name })
        assertEquals("P0301", scan.freeze!!.code)
        assertEquals(62.0, scan.freeze!!.readings[LivePid.SPEED]!!, 0.0)
        assertEquals(91.0, scan.freeze!!.readings[LivePid.COOLANT]!!, 0.0)
        assertEquals(2524, scan.kmSinceClear)
        assertEquals(14.1, session.read(LivePid.VOLTAGE)!!, 0.01)
        assertEquals(90.0, session.read(LivePid.COOLANT)!!, 0.0)
    }

    @Test fun `clearing needs the engine off`() = runTest {
        val running = ObdSession(DemoTransport()).apply { start() }
        assertTrue(runCatching { running.clearCodes() }.exceptionOrNull() is ObdException)
        assertEquals(2, running.scan().stored!!.size)
        val off = ObdSession(DemoTransport(engineOff = true)).apply { start() }
        off.clearCodes()
        assertEquals(emptyList<String>(), off.scan().stored)
    }

    @Test fun `clearing is refused when engine speed is unknown`() = runTest {
        val sent = mutableListOf<String>()
        val demo = DemoTransport(engineOff = true)
        val session = ObdSession(object : Transport by demo {
            private var blocked = false
            override fun write(text: String) { sent += text.trim(); blocked = text.trim() == "010C"; demo.write(text) }
            override fun readAvailable() = if (blocked) { blocked = false; demo.readAvailable(); "NO DATA\r>" } else demo.readAvailable()
        }).apply { start() }
        assertTrue(runCatching { session.clearCodes() }.exceptionOrNull() is ObdException)
        assertFalse("04" in sent)
    }

    @Test fun `silent adapter times out with a clear message`() = runTest {
        val session = ObdSession(object : Transport {
            override fun write(text: String) = Unit
            override fun readAvailable() = ""
            override fun close() = Unit
        })
        assertTrue(runCatching { session.start() }.exceptionOrNull()!!.message!!.contains("stopped answering"))
    }
}
