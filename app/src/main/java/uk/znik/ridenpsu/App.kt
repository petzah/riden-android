package uk.znik.ridenpsu

import android.app.Application
import uk.znik.ridenpsu.data.Device
import uk.znik.ridenpsu.data.Devices
import uk.znik.ridenpsu.data.Secrets
import uk.znik.ridenpsu.net.Address
import uk.znik.ridenpsu.net.Discovery
import uk.znik.ridenpsu.net.DongleClient
import uk.znik.ridenpsu.net.DongleException
import uk.znik.ridenpsu.net.LocalNetworks
import uk.znik.ridenpsu.net.Trust

class App : Application() {
    val devices by lazy { Devices(this) }
    val discovery by lazy { Discovery(this) }
    private val networks by lazy { LocalNetworks(this) }

    /** The dongles' maker. */
    private val maker by lazy { Trust.certificate(resources.openRawResource(R.raw.dongle_ca)) }

    fun client(device: Device) = client(device.address, device.secret?.let(Secrets::decrypt), device.name, device.authority)

    fun client(address: Address, password: String?, name: String? = null, authority: String? = null) =
        DongleClient(address, password, if (address.secure) Trust(authority, name, maker) else null, networks::open)

    /**
     * Where to reach a dongle over HTTPS, and its authority. Sends no password. null: it only speaks HTTP (firmware before
     * 2.7, or HTTPS is still starting).
     */
    suspend fun secure(address: Address): Pair<Address, Trust.Authority>? {
        val target = address.secured() ?: return null
        val client = client(target, null)
        try {
            client.info()
        } catch (e: DongleException) {
            if (e is DongleException.Unreachable && address.secure) throw e // asked for https://
        }
        return client.trust?.seen?.let { target to it }
    }
}
