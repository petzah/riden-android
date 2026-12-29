package uk.znik.ridenpsu.net

import android.annotation.SuppressLint
import java.io.InputStream
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedTrustManager

/**
 * Decides whether an HTTPS connection reaches the right dongle.
 *
 * Every dongle has its own certificate authority, which signs its web server's certificate. The app remembers the
 * authority's key when a PSU is added ([pin]) and then only accepts that dongle. The first time there is nothing to
 * compare with, unless the authority is signed by the dongles' maker ([maker]), whose certificate comes with the app.
 *
 * A certificate's age doesn't matter: a dongle may not know the time. Nor does the address: only the dongle itself has the
 * key, whatever its address is today.
 */
@SuppressLint("CustomX509TrustManager") // the system's authorities can't vouch for a dongle, only its own can
class Trust(private val pin: String?, private val name: String?, private val maker: X509Certificate?) : X509ExtendedTrustManager() {
    /** The authority the last accepted connection came with. */
    @Volatile var seen: Authority? = null
        private set

    /** [key]: SHA-256 of its public key. [endorsed]: signed by the maker. */
    data class Authority(val key: String, val name: String, val endorsed: Boolean)

    class Changed : CertificateException("the dongle's certificate authority has changed")

    fun apply(connection: HttpsURLConnection) {
        connection.sslSocketFactory = sockets
        connection.hostnameVerifier = anyName
    }

    private val sockets by lazy {
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(this@Trust), null) }.socketFactory
    }

    // check() has already made sure that it is this dongle.
    @SuppressLint("BadHostnameVerifier")
    private val anyName = HostnameVerifier { _, _ -> seen != null }

    private fun check(chain: Array<out X509Certificate>?) {
        if (chain == null || chain.size != 2) throw CertificateException("not a dongle's certificate")
        val (server, authority) = chain
        try {
            server.verify(authority.publicKey)
        } catch (e: GeneralSecurityException) {
            throw CertificateException("not signed by its authority", e)
        }
        // The whole name, so nothing can be hidden in another part of it.
        val dongle = Regex("O=Riden dongle,CN=(riden[a-z0-9-]*) CA").matchEntire(authority.subjectX500Principal.name)?.groupValues?.get(1)
            ?: throw CertificateException("not a dongle's authority")
        if (authority.basicConstraints < 0) throw CertificateException("not an authority")
        val endorsed = maker != null && try {
            authority.verify(maker.publicKey)
            true
        } catch (_: GeneralSecurityException) {
            false
        }
        val key = MessageDigest.getInstance("SHA-256").digest(authority.publicKey.encoded).joinToString("") { "%02x".format(it) }
        // After a factory reset a dongle has a new authority. The maker's word that it is the same dongle is enough.
        if (pin != null && key != pin && !(endorsed && dongle == name)) throw Changed()
        seen = Authority(key, dongle, endorsed)
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = check(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = check(chain)

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException()
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = throw CertificateException()
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = throw CertificateException()
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    companion object {
        fun certificate(pem: InputStream): X509Certificate =
            pem.use { CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate }
    }
}
