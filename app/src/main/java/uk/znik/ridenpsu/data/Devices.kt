package uk.znik.ridenpsu.data

import android.content.Context
import androidx.core.content.edit
import uk.znik.ridenpsu.net.Address
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A PSU the user has opened before. [name] is the dongle's host name, which doesn't change with its address. */
@Serializable
data class Device(
    val name: String,
    val label: String,
    val host: String,
    val port: Int = 80,
    /** The encrypted password; null if the dongle has none. */
    val secret: String? = null,
    /** Only over HTTPS. The app never goes back to HTTP by itself. */
    val secure: Boolean = false,
    /** The dongle's own certificate authority: SHA-256 of its public key ([uk.znik.ridenpsu.net.Trust]). */
    val authority: String? = null,
) {
    val address get() = Address(host, port, secure)
}

class Devices(context: Context) {
    private val prefs = context.getSharedPreferences("devices", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(load())
    val all: StateFlow<List<Device>> = state.asStateFlow()

    /** Ask before the output goes on, or before a preset changes a live output. */
    var confirm: Boolean
        get() = prefs.getBoolean("confirm", true)
        set(value) = prefs.edit { putBoolean("confirm", value) }

    fun find(name: String) = state.value.find { it.name == name }

    @Synchronized
    fun save(device: Device) = store(state.value.filter { it.name != device.name } + device)

    @Synchronized
    fun remove(name: String) = store(state.value.filter { it.name != name })

    /** Its router gave a known dongle another address. [address] is the one for HTTP, which is all that mDNS tells. */
    @Synchronized
    fun moved(name: String, address: Address) {
        val old = find(name) ?: return
        val new = if (old.secure) old.copy(host = address.host) else old.copy(host = address.host, port = address.port)
        if (new != old) store(state.value.map { if (it.name == name) new else it })
    }

    /** From now on over HTTPS, with this authority. */
    @Synchronized
    fun secured(name: String, address: Address, authority: String) = store(
        state.value.map { if (it.name == name) it.copy(host = address.host, port = address.port, secure = true, authority = authority) else it },
    )

    private fun store(list: List<Device>) {
        state.value = list.sortedBy { it.label.lowercase() }
        prefs.edit { putString("list", json.encodeToString(state.value)) }
    }

    private fun load(): List<Device> =
        prefs.getString("list", null)?.let { runCatching { json.decodeFromString<List<Device>>(it) }.getOrNull() }.orEmpty()
}
