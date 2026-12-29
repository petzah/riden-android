package uk.znik.ridenpsu.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import kotlin.coroutines.resume

/** A dongle that announces itself on the network. [name] is its host name, such as riden-a1b2c3. */
data class Found(val name: String, val label: String, val version: String?, val address: Address)

/**
 * Finds dongles over mDNS. They announce ESPHome's service (for Home Assistant), as every other ESPHome
 * device does; the project name in its TXT record tells them apart.
 */
class Discovery(private val context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)

    /**
     * The dongles seen so far; searches while it is collected.
     *
     * One question may stay unanswered: WiFi doesn't repeat lost multicast packets, and Android asks less
     * and less often. So the search starts again every few seconds, and a dongle only disappears
     * after several rounds without it.
     */
    fun dongles(): Flow<List<Found>> = channelFlow {
        val lock = context.applicationContext.getSystemService(WifiManager::class.java)
            ?.createMulticastLock("riden-discovery")?.apply { setReferenceCounted(false) }
        runCatching { lock?.acquire() }
        try {
            val found = sortedMapOf<String, Found>()
            val seen = HashMap<String, Int>()
            send(emptyList())
            for (round in generateSequence(1) { it + 1 }) {
                withTimeoutOrNull(if (round <= 3) 6_000 else 15_000) {
                    round().collect { dongle ->
                        found[dongle.name] = dongle
                        seen[dongle.name] = round
                        send(found.values.toList())
                    }
                    delay(5_000) // the search didn't start or broke off
                }
                if (found.keys.removeAll { round - seen.getValue(it) >= ROUNDS }) send(found.values.toList())
            }
        } finally {
            runCatching { lock?.release() }
        }
    }.flowOn(Dispatchers.Default)

    /** One search. Older Android versions look up one service at a time, so the names wait in a queue. */
    private fun round(): Flow<Found> = callbackFlow {
        val waiting = LinkedHashMap<String, NsdServiceInfo>()
        val wake = Channel<Unit>(Channel.CONFLATED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) {
                synchronized(waiting) { waiting[service.serviceName] = service }
                wake.trySend(Unit)
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                synchronized(waiting) { waiting.remove(service.serviceName) }
            }

            override fun onStartDiscoveryFailed(type: String, error: Int) {
                Log.w(TAG, "discovery failed: $error")
                close()
            }

            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
        }
        launch {
            for (signal in wake) {
                while (true) {
                    // Likely names go first: a home can have dozens of other ESPHome devices.
                    val service = synchronized(waiting) {
                        val name = waiting.keys.firstOrNull { it.startsWith("riden") } ?: waiting.keys.firstOrNull()
                        name?.let { waiting.remove(it) }
                    } ?: break
                    withTimeoutOrNull(3_000) { resolve(service) }?.toDongle()?.let { send(it) }
                }
            }
        }
        val started = runCatching { nsd.discoverServices(SERVICE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { Log.w(TAG, "discovery refused", it) }.isSuccess
        if (!started) close()
        awaitClose { if (started) runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    @Suppress("DEPRECATION") // the replacement needs Android 14
    private suspend fun resolve(service: NsdServiceInfo): NsdServiceInfo? = suspendCancellableCoroutine { result ->
        val listener = object : NsdManager.ResolveListener {
            override fun onServiceResolved(info: NsdServiceInfo) {
                if (result.isActive) result.resume(info)
            }

            override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                if (result.isActive) result.resume(null)
            }
        }
        if (Build.VERSION.SDK_INT >= 34) {
            result.invokeOnCancellation { runCatching { nsd.stopServiceResolution(listener) } }
        }
        runCatching { nsd.resolveService(service, listener) }.onFailure { if (result.isActive) result.resume(null) }
    }

    private fun NsdServiceInfo.toDongle(): Found? {
        val txt = attributes.mapValues { (_, value) -> value?.toString(Charsets.UTF_8).orEmpty() }
        @Suppress("DEPRECATION")
        val addresses = if (Build.VERSION.SDK_INT >= 34) hostAddresses else listOfNotNull(host)
        return dongleFrom(serviceName, txt, addresses)
    }

    private companion object {
        const val TAG = "Discovery"
        const val ROUNDS = 4
        const val SERVICE = "_esphomelib._tcp"
    }
}

/** null if the service isn't a Riden dongle. Forks keep "riden" in the project name. */
internal fun dongleFrom(name: String, txt: Map<String, String>, addresses: List<InetAddress>): Found? {
    if (!txt["project_name"].orEmpty().contains("riden", ignoreCase = true)) return null
    // The announced port is Home Assistant's; the web server is always on 80.
    val address = addresses.firstOrNull { it is Inet4Address }
        ?: addresses.firstOrNull { !it.isLinkLocalAddress } ?: return null
    val host = address.hostAddress?.substringBefore('%') ?: return null
    return Found(name, txt["friendly_name"]?.ifBlank { null } ?: name, txt["project_version"], Address(host))
}
