package uk.znik.ridenpsu

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.znik.ridenpsu.net.Address
import uk.znik.ridenpsu.net.DongleClient
import uk.znik.ridenpsu.net.DongleException
import uk.znik.ridenpsu.net.Trust
import java.io.InputStream
import java.net.InetSocketAddress
import java.security.KeyFactory
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * With certificates made by the firmware's own code: a and b are two different authorities for a dongle named
 * riden-a1b2c3 (as before and after a factory reset), each also endorsed by maker.pem. The keys are for this test only.
 */
class TrustTest {
    private fun file(name: String): InputStream = javaClass.getResourceAsStream("/$name")!!
    private fun chain(name: String) =
        file(name).use { CertificateFactory.getInstance("X.509").generateCertificates(it) }.map { it as X509Certificate }.toTypedArray()

    private val maker = Trust.certificate(file("maker.pem"))
    private fun key(name: String) = Trust(null, null, null).also { it.checkServerTrusted(chain(name), "ECDHE_ECDSA") }.seen!!.key

    private fun accepts(
        chain: Array<X509Certificate>, pin: String?, name: String? = "riden-a1b2c3", maker: X509Certificate? = this.maker,
    ): Trust.Authority? {
        val trust = Trust(pin, name, maker)
        return try {
            trust.checkServerTrusted(chain, "ECDHE_ECDSA")
            trust.seen
        } catch (_: CertificateException) {
            assertEquals(null, trust.seen)
            null
        }
    }

    @Test fun remembersTheAuthority() {
        val first = accepts(chain("a.pem"), null)!!
        assertEquals("riden-a1b2c3", first.name)
        assertFalse(first.endorsed)
        assertEquals(first, accepts(chain("a.pem"), first.key))
        assertEquals(null, accepts(chain("b.pem"), first.key))
    }

    @Test fun makersSignature() {
        val a = key("a.pem")
        val first = accepts(chain("a-endorsed.pem"), a)!! // the same key: endorsed after it was added
        assertTrue(first.endorsed && first.key == a)
        assertTrue(accepts(chain("b-endorsed.pem"), a)!!.key != a) // same name after a factory reset
        assertEquals(null, accepts(chain("b-endorsed.pem"), a, name = "riden-ffffff")) // another genuine dongle
        assertEquals(null, accepts(chain("b-endorsed.pem"), a, maker = chain("a.pem")[1]))
    }

    @Test fun refusesOtherChains() {
        val (server, authority) = chain("a.pem")
        val bad = listOf(arrayOf(), arrayOf(server), arrayOf(server, chain("b.pem")[1]), arrayOf(authority, server), arrayOf(server, server))
        for (chain in bad) assertEquals(null, accepts(chain, null))
        assertEquals(null, accepts(arrayOf(maker, maker), null)) // not a dongle's authority
    }

    private var server: HttpsServer? = null
    private val logins = mutableListOf<String?>()

    private fun serve(name: String): Address {
        val pem = file("$name.key").bufferedReader().readLines().filter { "-----" !in it }.joinToString("")
        val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)))
        val none = charArrayOf()
        val store = KeyStore.getInstance("PKCS12").apply { load(null); setKeyEntry("dongle", key, none, chain("$name.pem")) }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, none) }
        val context = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
        val https = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            httpsConfigurator = HttpsConfigurator(context)
            createContext("/") { x ->
                logins += x.requestHeaders.getFirst("Authorization")
                val bytes = """{"connected":true}""".toByteArray()
                x.sendResponseHeaders(200, bytes.size.toLong())
                x.responseBody.use { it.write(bytes) }
            }
            start()
        }
        server = https
        return Address("127.0.0.1", https.address.port, true)
    }

    @After fun stop() {
        server?.stop(0)
    }

    @Test fun connects() {
        val client = DongleClient(serve("a"), "secret", Trust(key("a.pem"), "riden-a1b2c3", maker))
        assertTrue(runBlocking { client.status() }.connected)
        assertEquals(1, logins.size)
    }

    @Test fun neverSendsThePasswordToAnother() {
        val client = DongleClient(serve("b"), "secret", Trust(key("a.pem"), "riden-a1b2c3", maker))
        assertThrows(DongleException.Untrusted::class.java) { runBlocking { client.status() } }
        assertTrue(logins.isEmpty())
    }
}
