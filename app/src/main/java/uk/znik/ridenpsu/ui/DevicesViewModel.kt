package uk.znik.ridenpsu.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import uk.znik.ridenpsu.App
import uk.znik.ridenpsu.data.Device
import uk.znik.ridenpsu.data.Secrets
import uk.znik.ridenpsu.net.Address
import uk.znik.ridenpsu.net.DongleException
import uk.znik.ridenpsu.net.Found
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Adding a PSU: which one, and what happened so far. */
data class Adding(
    val address: Address,
    val label: String?,
    val busy: Boolean = true,
    val askPassword: Boolean = false,
    val wrongPassword: Boolean = false,
    val problem: DongleException? = null,
    /** The dongle's certificate authority; null over HTTP. */
    val authority: String? = null,
)

class DevicesViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    val saved = app.devices.all

    private val foundState = MutableStateFlow<List<Found>>(emptyList())
    val found = foundState.asStateFlow()

    private val addingState = MutableStateFlow<Adding?>(null)
    val adding = addingState.asStateFlow()
    private var job: Job? = null

    /** Searches until it is cancelled (when the screen goes away). */
    suspend fun discover() {
        app.discovery.dongles().collect { list ->
            foundState.value = list
            list.forEach { app.devices.moved(it.name, it.address) }
        }
    }

    /** Connects without a password first: an old dongle may have none, and it tells what else is wrong. */
    fun add(address: Address, label: String?, done: (String) -> Unit) = connect(Adding(address, label), null, done)

    fun login(password: String, done: (String) -> Unit) {
        addingState.value?.let { connect(it.copy(busy = true, wrongPassword = false, problem = null), password, done) }
    }

    fun cancel() {
        job?.cancel()
        addingState.value = null
    }

    fun remove(device: Device) = app.devices.remove(device.name)

    private fun connect(start: Adding, password: String?, done: (String) -> Unit) {
        job?.cancel()
        addingState.value = start
        job = viewModelScope.launch {
            try {
                var to = start
                if (to.authority == null) app.secure(to.address)?.let { (address, authority) ->
                    to = to.copy(address = address, authority = authority.key)
                    addingState.value = to
                }
                val info = app.client(to.address, password, authority = to.authority).info()
                if (info.dongle.name.isEmpty()) throw DongleException.NotADongle()
                val name = info.dongle.name
                app.devices.save(
                    Device(
                        name, to.label ?: name, to.address.host, to.address.port, password?.let(Secrets::encrypt), to.address.secure, to.authority,
                    ),
                )
                addingState.value = null
                done(name)
            } catch (_: DongleException.Unauthorized) {
                addingState.update { it?.copy(busy = false, askPassword = true, wrongPassword = password != null) }
            } catch (e: DongleException) {
                addingState.update { it?.copy(busy = false, problem = e) }
            }
        }
    }
}
