package uk.znik.ridenpsu

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import uk.znik.ridenpsu.net.Address
import uk.znik.ridenpsu.net.DongleClient
import uk.znik.ridenpsu.net.DongleException
import uk.znik.ridenpsu.net.dongleFrom
import uk.znik.ridenpsu.net.samePrefix
import uk.znik.ridenpsu.ui.axis
import uk.znik.ridenpsu.ui.decimals
import uk.znik.ridenpsu.ui.parseNumber
import uk.znik.ridenpsu.ui.quantity
import uk.znik.ridenpsu.ui.roundTo
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64
import java.util.Locale

class AddressTest {
    @Test fun parses() {
        assertEquals(Address("192.168.1.5"), Address.parse(" 192.168.1.5 "))
        assertEquals(Address("riden-a1b2c3.local"), Address.parse("http://Riden-A1B2C3.local/psu/"))
        assertEquals(Address("10.0.2.2", 18080), Address.parse("10.0.2.2:18080"))
        assertEquals(Address("riden-a1b2c3.local", 443, true), Address.parse("HTTPS://riden-a1b2c3.local"))
        assertEquals("https://riden-a1b2c3.local/", Address("riden-a1b2c3.local").secured()!!.url)
        assertEquals("https://10.0.2.2:8443/", Address.parse("https://10.0.2.2:8443")!!.url)
        assertNull(Address("10.0.2.2", 18080).secured()) // no telling where its HTTPS is
        assertEquals(Address("fe80::1"), Address.parse("fe80::1"))
        assertEquals(Address("fd00::2", 81), Address.parse("[fd00::2]:81"))
    }

    @Test fun refuses() {
        for (bad in listOf("", "https://", "a b", "ftp://x", "user:pw@host", "host:99999", "http://")) assertNull(bad, Address.parse(bad))
    }

    @Test fun url() {
        assertEquals("http://192.168.1.5/", Address("192.168.1.5").url)
        assertEquals("http://[fd00::2]:81/", Address("fd00::2", 81).url)
    }
}

class DiscoveryTest {
    private val v4 = InetAddress.getByName("192.168.1.5")
    private val linkLocal = InetAddress.getByName("fe80::1")

    @Test fun onlyRidenDongles() {
        val txt = mapOf("project_name" to "petzah.esp32s3-riden", "project_version" to "2.6.2", "friendly_name" to "Riden PSU a1b2c3")
        val found = dongleFrom("riden-a1b2c3", txt, listOf(linkLocal, v4))!!
        assertEquals(Address("192.168.1.5"), found.address)
        assertEquals("Riden PSU a1b2c3", found.label)
        assertEquals("2.6.2", found.version)
        assertNull(dongleFrom("officelight", mapOf("friendly_name" to "officelight"), listOf(v4)))
        assertNull(dongleFrom("riden-a1b2c3", txt, listOf(linkLocal)))
    }

    @Test fun sameNetwork() {
        fun ip(s: String) = InetAddress.getByName(s).address
        assertTrue(samePrefix(ip("192.168.4.1"), ip("192.168.4.77"), 24))
        assertFalse(samePrefix(ip("192.168.4.1"), ip("192.168.5.1"), 24))
        assertTrue(samePrefix(ip("192.168.4.1"), ip("192.168.5.1"), 23))
        assertFalse(samePrefix(ip("192.168.4.1"), ip("fd00::1"), 0))
    }
}

class FormatTest {
    @Test fun numbers() {
        assertEquals(2, decimals(0.01))
        assertEquals(3, decimals(0.001))
        assertEquals(0, decimals(5.0))
        assertEquals("–", quantity(null, 2, "V"))
        assertEquals(12.5, parseNumber("12,5", 60.0)!!, 0.0)
        assertEquals(0.5, parseNumber(".5", 60.0)!!, 0.0)
        for (bad in listOf("", "-1", "61", "1e3", "NaN", "1.2.3", "0x10")) assertNull(bad, parseNumber(bad, 60.0))
        assertEquals("0.3", roundTo(0.1 + 0.2, 2).toString())
    }

    @Test fun pointInEveryLanguage() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("5.10\u00A0V", quantity(5.1, 2, "V"))
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("5.10\u00A0V", quantity(5.1, 2, "V"))
        } finally {
            Locale.setDefault(old)
        }
    }

    @Test fun chartAxis() {
        for ((low, high) in listOf(0.0 to 0.0, 5.0 to 5.0, 4.99 to 5.01, 0.0 to 61.2, 0.1 to 0.13, 12.0 to 1800.0)) {
            val (first, last, step) = axis(low, high)
            assertTrue("$low..$high: $first..$last", first <= low + 1e-6 && last >= high - 1e-6 && last > first)
            assertTrue("$low..$high: step $step", (last - first) / step in 0.9..6.1)
        }
    }
}

class DongleClientTest {
    private val requests = mutableListOf<String>()
    private var answer: (HttpExchange) -> Pair<Int, String> = { 200 to "{}" }
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            requests += "${x.requestMethod} ${x.requestURI} ${x.requestBody.readBytes().decodeToString()}".trim()
            val (status, body) = answer(x)
            val bytes = body.toByteArray()
            x.sendResponseHeaders(status, bytes.size.toLong())
            x.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val client = DongleClient(Address("127.0.0.1", server.address.port), "secret")

    @After fun stop() = server.stop(0)

    @Test fun readsStatus() = runBlocking {
        answer = {
            200 to """{"connected":true,"remote_control":true,"model":"RD6030","output":{"enabled":true,"mode":"CV","voltage":11.99,
                "current":1.20,"power":14.39},"setpoint":{"voltage":12.00,"current":1.50},"protection":{"ovp":62.00,"ocp":31.00,"tripped":null},
                "input_voltage":48.10,"temperature":{"internal":31,"probe":null},"energy":{"charge_ah":0.123,"energy_wh":1.480},
                "battery":{"mode":false,"voltage":0.00},"preset":0,"keypad_locked":false,"something_new":[1]}"""
        }
        val s = client.status()
        assertTrue(s.controllable)
        assertEquals(11.99, s.output.voltage!!, 0.0)
        assertNull(s.temperature.probe)
        assertEquals("GET /api/v1/status", requests.single())
    }

    @Test fun sendsPasswordAndCommands() = runBlocking {
        var login: String? = null
        answer = { login = it.requestHeaders.getFirst("Authorization"); 202 to """{"ok":true}""" }
        client.setVoltage(5.1)
        assertEquals("admin:secret", Base64.getDecoder().decode(login!!.removePrefix("Basic ")).decodeToString())
        client.setOutput(true)
        client.recallPreset(3)
        assertEquals(
            listOf("""POST /api/v1/output {"voltage":5.1}""", """POST /api/v1/output {"enabled":true}""", "POST /api/v1/presets/3/recall {}"),
            requests,
        )
    }

    @Test fun errors() {
        fun fails(status: Int, body: String) = assertThrows(DongleException::class.java) {
            answer = { status to body }
            runBlocking { client.status() }
        }
        assertTrue(fails(401, "") is DongleException.Unauthorized)
        assertTrue(fails(403, """{"ok":false,"error":"setup mode: choose a password on the dongle's web page first"}""") is DongleException.SetupMode)
        val refused = fails(409, """{"ok":false,"error":"PSU not connected"}""") as DongleException.Refused
        assertEquals("PSU not connected", refused.message)
        assertTrue(fails(404, "<html>not found</html>") is DongleException.NotADongle)
        assertTrue(fails(200, "<html>a printer</html>") is DongleException.NotADongle)
        assertTrue(fails(302, "") is DongleException.NotADongle)
        server.stop(0)
        assertTrue(fails(200, "{}") is DongleException.Unreachable)
    }

    @Test fun pagesThroughHistory() = runBlocking {
        answer = {
            200 to if ("after=0" in it.requestURI.query) {
                """{"now_ms":100000,"step_s":5,"size":3,"next":2,"more":true,"samples":[[10,5.0,0.1,0.5,0,0,30,null,48],[5,5.1,null,0.5,0,0,30,null,48]]}"""
            } else {
                """{"now_ms":101000,"step_s":5,"size":3,"next":3,"more":false,"samples":[[1,5.2,0.1,0.5,0,0,30,null,48,5.1,5.3,0,1,0,2,47,49]]}"""
            }
        }
        val h = client.history()
        assertEquals(listOf(90.0, 95.0, 100.0), h.samples.map { it.time })
        assertNull(h.samples[1].current)
        assertNull(h.samples[0].voltageRange)
        assertEquals(5.1 to 5.3, h.samples[2].voltageRange)
        assertEquals(3L, h.next)
        assertEquals(2, requests.size)
    }

    @Test fun historyThatNeverEnds() = runBlocking {
        answer = { 200 to """{"now_ms":1,"next":0,"more":true,"samples":[]}""" }
        client.history()
        assertEquals(1, requests.size)
    }
}
