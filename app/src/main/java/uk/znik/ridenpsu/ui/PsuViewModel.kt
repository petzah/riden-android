package uk.znik.ridenpsu.ui

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import uk.znik.ridenpsu.App
import uk.znik.ridenpsu.data.Secrets
import uk.znik.ridenpsu.net.Address
import uk.znik.ridenpsu.net.DongleClient
import uk.znik.ridenpsu.net.DongleException
import uk.znik.ridenpsu.net.Info
import uk.znik.ridenpsu.net.Preset
import uk.znik.ridenpsu.net.PsuSettings
import uk.znik.ridenpsu.net.Sample
import uk.znik.ridenpsu.net.Status
import uk.znik.ridenpsu.net.Trust
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PsuState(
    val name: String,
    val label: String,
    val url: String,
    /** The last answer. Old if [problem] is set: the screen then shows it greyed out, without controls. */
    val status: Status? = null,
    val info: Info? = null,
    val presets: List<Preset>? = null,
    val settings: PsuSettings? = null,
    val problem: DongleException? = null,
    /** Back on the screen, but nothing read since. */
    val stale: Boolean = true,
    /** A command that the PSU hasn't confirmed yet. */
    val busy: Boolean = false,
    /** Over HTTPS: the dongle's certificate authority. */
    val authority: Trust.Authority? = null,
    /** Why the last command was refused. */
    val refused: DongleException? = null,
) {
    val live get() = problem == null && !stale && status != null
    val controllable get() = live && status?.controllable == true
}

data class ChartData(val now: Double = 0.0, val samples: List<Sample> = emptyList(), val loaded: Boolean = false, val off: Boolean = false)

class PsuViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    private lateinit var client: DongleClient
    private val mutable = MutableStateFlow(PsuState("", "", ""))
    val state = mutable.asStateFlow()

    private val fineState = MutableStateFlow(ChartData())
    private val coarseState = MutableStateFlow(ChartData())
    val fine = fineState.asStateFlow()
    val coarse = coarseState.asStateFlow()
    private var fineNext = 0L
    private var coarseNext = 0L

    /** Counts commands: an answer that was asked for before the newest one is out of date. */
    private var commands = 0

    var confirm: Boolean
        get() = app.devices.confirm
        set(value) { app.devices.confirm = value }

    /** false if the PSU isn't saved (any more). */
    fun open(name: String): Boolean {
        val device = app.devices.find(name) ?: return false
        if (state.value.name == name) return true
        client = app.client(device)
        mutable.value = PsuState(device.name, device.label, device.address.url)
        fineState.value = ChartData()
        coarseState.value = ChartData()
        fineNext = 0
        coarseNext = 0
        return true
    }

    fun changePassword(password: String) {
        val device = app.devices.find(state.value.name) ?: return
        device.copy(secret = Secrets.encrypt(password)).let {
            app.devices.save(it)
            client = app.client(it)
        }
    }

    fun forget() = app.devices.remove(state.value.name)

    /** Reads the PSU until it is cancelled (when the screen goes away). */
    suspend fun poll() {
        var infoAt = 0L
        var checked = false
        mutable.update { it.copy(stale = true) }
        while (true) {
            val before = commands
            try {
                // After a break, the address may belong to another dongle: never control the wrong PSU.
                if (!checked) {
                    val info = readInfo()
                    infoAt = SystemClock.elapsedRealtime()
                    mutable.update { it.copy(info = info) }
                    checked = true
                }
                val status = client.status()
                if (before == commands) mutable.update { it.copy(status = status, problem = null, stale = false) }
                // The model, and with it the limits, is only known once the dongle has talked to the PSU.
                if ((status.connected && state.value.info?.psu?.model != status.model) ||
                    SystemClock.elapsedRealtime() - infoAt > 30_000
                ) {
                    val info = readInfo()
                    infoAt = SystemClock.elapsedRealtime()
                    mutable.update { it.copy(info = info) }
                }
            } catch (e: DongleException) {
                Log.i(TAG, "reading failed", e)
                checked = false
                mutable.update { it.copy(problem = e) }
                follow()
                // Trying a wrong password over and over helps nobody.
                delay(if (e is DongleException.Unreachable) 1_500 else 4_000)
            }
            delay(POLL_MS)
        }
    }

    private suspend fun readInfo(): Info {
        val info = client.info()
        if (info.dongle.name != state.value.name) throw DongleException.OtherDongle(info.dongle.name)
        val authority = client.trust?.seen
        when {
            // Added before its firmware had HTTPS, or before the dongle was ready for it.
            authority == null && info.dongle.https?.running == true -> app.secure(client.address)?.let { (address, new) -> use(address, new) }
            // A new authority, but with the maker's signature.
            authority != null && authority.key != app.devices.find(info.dongle.name)?.authority -> use(client.address, authority)
        }
        if (authority != null) mutable.update { it.copy(authority = authority) }
        return info
    }

    private fun use(address: Address, authority: Trust.Authority) {
        app.devices.secured(state.value.name, address, authority.key)
        client = app.client(app.devices.find(state.value.name) ?: return)
        mutable.update { it.copy(url = address.url, authority = authority) }
    }

    /** While there's no connection: looks for the dongle, which may have a new address. */
    suspend fun search() = app.discovery.dongles().collect { list -> list.forEach { app.devices.moved(it.name, it.address) } }

    /** Discovery noticed another address. */
    private fun follow() {
        val device = app.devices.find(state.value.name) ?: return
        if (device.address != client.address) {
            client = app.client(device)
            mutable.update { it.copy(url = device.address.url) }
        }
    }

    suspend fun pollPresets() = repeatReading(3_000) { client.presets().let { p -> mutable.update { it.copy(presets = p) } } }

    suspend fun pollSettings() = repeatReading(3_000) { client.settings().let { s -> mutable.update { it.copy(settings = s) } } }

    suspend fun pollChart(coarse: Boolean) = repeatReading(if (coarse) 60_000 else 2_000) {
        val target = if (coarse) coarseState else fineState
        try {
            val page = client.history(if (coarse) coarseNext else fineNext, coarse)
            // The dongle's clock starts again at 0 when it restarts, and so does its history.
            val restarted = page.now < target.value.now
            if (coarse) coarseNext = page.next else fineNext = page.next
            if (restarted) {
                if (coarse) coarseNext = 0 else fineNext = 0
                target.value = ChartData(now = page.now)
            } else {
                val keep = if (coarse) 24 * 3600.0 else 3600.0
                target.update { old ->
                    ChartData(page.now, (old.samples + page.samples).filter { page.now - it.time <= keep }, loaded = true)
                }
            }
        } catch (e: DongleException.Refused) {
            if (e.status == 404) target.value = ChartData(loaded = true, off = true)
        }
    }

    private suspend fun repeatReading(everyMs: Long, read: suspend () -> Unit) {
        while (true) {
            // Problems show on the screen through poll().
            val ok = try { read(); true } catch (_: DongleException) { false }
            delay(if (ok) everyMs else 2_000)
        }
    }

    fun setOutput(on: Boolean) = command({ it.output.enabled == on || (on && it.protection.tripped != null) }) { setOutput(on) }
    fun setVoltage(v: Double) = command({ it.setpoint.voltage.near(v) }) { setVoltage(v) }
    fun setCurrent(a: Double) = command({ it.setpoint.current.near(a) }) { setCurrent(a) }
    fun setOvp(v: Double) = command({ it.protection.ovp.near(v) }) { setOvp(v) }
    fun setOcp(a: Double) = command({ it.protection.ocp.near(a) }) { setOcp(a) }
    fun takeOver() = command({ it.controllable }) { setRemoteControl(true) }
    fun release() = command({ !it.remoteControl }) { setRemoteControl(false) }
    fun recall(slot: Int) = command({ it.preset == slot }) { recallPreset(slot) }
    fun savePreset(p: Preset) = command({ true }) { savePreset(p); refreshPresets() }
    fun changeSetting(name: String, value: Any) = command({ true }) { changeSetting(name, value); refreshSettings() }
    fun syncClock() = command({ true }) { syncClock() }

    fun clearRefused() = mutable.update { it.copy(refused = null) }

    private suspend fun DongleClient.refreshPresets() {
        delay(CONFIRM_MS)
        presets().let { p -> mutable.update { it.copy(presets = p) } }
    }

    private suspend fun DongleClient.refreshSettings() {
        delay(CONFIRM_MS)
        settings().let { s -> mutable.update { it.copy(settings = s) } }
    }

    /** Sends a command and reads the status until it shows the result (the dongle only queues commands). */
    private fun command(done: (Status) -> Boolean, send: suspend DongleClient.() -> Unit) {
        val number = ++commands
        val client = client
        mutable.update { it.copy(busy = true, refused = null) }
        viewModelScope.launch {
            try {
                client.send()
                for (attempt in 1..8) {
                    delay(CONFIRM_MS)
                    val status = client.status()
                    if (number != commands) return@launch
                    mutable.update { it.copy(status = status) }
                    if (done(status)) break
                }
            } catch (e: DongleException) {
                Log.i(TAG, "command failed", e)
                mutable.update { it.copy(refused = e) }
            } finally {
                if (number == commands) mutable.update { it.copy(busy = false) }
            }
        }
    }

    private companion object {
        const val TAG = "Psu"
        const val POLL_MS = 500L
        const val CONFIRM_MS = 350L
    }
}

private fun Double?.near(other: Double) = this != null && kotlin.math.abs(this - other) < 0.0006
