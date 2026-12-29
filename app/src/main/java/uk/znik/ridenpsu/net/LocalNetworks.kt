package uk.znik.ridenpsu.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Opens connections on the network the dongle is on. Android sends everything over mobile data while WiFi
 * has no internet, as on the dongle's own hotspot, so the default network may not reach it.
 */
class LocalNetworks(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    fun open(url: URL): HttpURLConnection =
        (networkFor(url.host.removeSurrounding("[", "]"))?.openConnection(url) ?: url.openConnection()) as HttpURLConnection

    /** null: the default network, which also covers a VPN and other subnets behind the router. */
    @Suppress("DEPRECATION") // allNetworks: a callback would only keep the same list for us
    private fun networkFor(host: String): Network? {
        val networks = manager.allNetworks.filter {
            val c = manager.getNetworkCapabilities(it) ?: return@filter false
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }.filter { manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == false }
        if (host.endsWith(".local")) return networks.firstOrNull()
        if (!isNumeric(host)) return null
        val target = InetAddress.getByName(host).address
        return networks.firstOrNull { network ->
            manager.getLinkProperties(network)?.linkAddresses.orEmpty()
                .any { samePrefix(it.address.address, target, it.prefixLength) }
        }
    }
}

internal fun isNumeric(host: String) = ':' in host || host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))

internal fun samePrefix(a: ByteArray, b: ByteArray, bits: Int): Boolean {
    if (a.size != b.size) return false
    return (0 until bits).all { i ->
        val mask = 0x80 shr (i % 8)
        (a[i / 8].toInt() and mask) == (b[i / 8].toInt() and mask)
    }
}
