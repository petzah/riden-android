package uk.znik.ridenpsu.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import javax.net.ssl.HttpsURLConnection

sealed class DongleException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** No answer: wrong address, out of range, dongle without power. */
    class Unreachable(cause: Throwable) : DongleException(cause.message ?: "unreachable", cause)

    /** No password sent, or a wrong one. */
    class Unauthorized : DongleException("unauthorized")

    /** The dongle has no password or no network yet, so it refuses to control the PSU. */
    class SetupMode(message: String) : DongleException(message)

    /** The dongle refused the request and says why. */
    class Refused(val status: Int, message: String) : DongleException(message)

    /** The address now belongs to another dongle. */
    class OtherDongle(val name: String) : DongleException("this is $name")

    /** It doesn't have the certificate remembered for this PSU: after a factory reset, or it is an impostor. */
    class Untrusted(cause: Throwable) : DongleException("certificate changed", cause)

    /** Something answers there, but not a Riden dongle. */
    class NotADongle : DongleException("not a Riden dongle")
}

/** One point of the history. [time] is the dongle's own clock in seconds. */
data class Sample(
    val time: Double,
    val voltage: Double?,
    val current: Double?,
    val power: Double?,
    /** Lowest and highest of the averaged interval; null in the fine history. */
    val voltageRange: Pair<Double, Double>? = null,
    val currentRange: Pair<Double, Double>? = null,
    val powerRange: Pair<Double, Double>? = null,
)

/** [now] is the dongle's clock, [next] the number to continue after. */
data class History(val now: Double, val next: Long, val samples: List<Sample>)

class DongleClient(
    val address: Address,
    private val password: String?,
    /** For HTTPS. */
    val trust: Trust? = null,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    suspend fun status(): Status = get("status")
    suspend fun info(): Info = get("info")
    suspend fun presets(): List<Preset> = get("presets")
    suspend fun settings(): PsuSettings = get("settings")

    suspend fun setOutput(enabled: Boolean) = post("output", "enabled" to enabled)
    suspend fun setVoltage(volts: Double) = post("output", "voltage" to volts)
    suspend fun setCurrent(amps: Double) = post("output", "current" to amps)
    suspend fun setOvp(volts: Double) = post("output", "ovp" to volts)
    suspend fun setOcp(amps: Double) = post("output", "ocp" to amps)
    suspend fun setRemoteControl(enabled: Boolean) = post("remote", "enabled" to enabled)
    suspend fun recallPreset(slot: Int) = post("presets/$slot/recall")
    suspend fun savePreset(p: Preset) = post(
        "presets/${p.slot}", "voltage" to p.voltage, "current" to p.current, "ovp" to p.ovp, "ocp" to p.ocp,
    )

    suspend fun changeSetting(name: String, value: Any) = post("settings", name to value)
    suspend fun syncClock() = post("clock/sync")

    /** The history after sample number [after]. [coarse]: 5 min averages of the last 24 h. */
    suspend fun history(after: Long = 0, coarse: Boolean = false): History {
        val samples = mutableListOf<Sample>()
        var next = after
        var now: Double
        var pages = 0
        do {
            val page: HistoryPage = get("history?after=$next&limit=${if (coarse) "120&aggregate=1" else "240"}")
            now = page.nowMs / 1000.0
            page.samples.mapTo(samples) { row ->
                fun col(i: Int) = row.getOrNull(i)?.jsonPrimitive?.doubleOrNull
                fun range(i: Int) = col(i)?.let { low -> col(i + 1)?.let { high -> low to high } }
                Sample(now - (col(0) ?: 0.0), col(1), col(2), col(3), range(9), range(11), range(13))
            }
            val stuck = page.next == next
            next = page.next
        } while (page.more && !stuck && ++pages < 100)
        return History(now, next, samples)
    }

    private suspend inline fun <reified T> get(path: String): T {
        val body = request(path, null)
        return try {
            json.decodeFromString<T>(body)
        } catch (_: SerializationException) {
            throw DongleException.NotADongle()
        } catch (_: IllegalArgumentException) {
            throw DongleException.NotADongle()
        }
    }

    private suspend fun post(path: String, vararg fields: Pair<String, Any?>) {
        val body = buildJsonObject {
            for ((name, value) in fields) put(
                name,
                when (value) {
                    is Boolean -> JsonPrimitive(value)
                    is Number -> JsonPrimitive(value)
                    else -> throw IllegalArgumentException("$name: $value")
                },
            )
        }
        request(path, body)
    }

    private suspend fun request(path: String, body: JsonObject?): String = withContext(Dispatchers.IO) {
        val (status, text) = try {
            val c = open(URL(address.url + "api/v1/" + path))
            if (c is HttpsURLConnection) requireNotNull(trust).apply(c)
            c.connectTimeout = 4_000
            c.readTimeout = 5_000
            // A redirect could carry the password somewhere else. The dongle never sends one here.
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.setRequestProperty("Accept", "application/json")
            if (password != null) {
                val login = Base64.getEncoder().encodeToString("admin:$password".toByteArray())
                c.setRequestProperty("Authorization", "Basic $login")
            }
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = c.responseCode
            val stream = if (status >= 400) c.errorStream else c.inputStream
            // Reading to the end lets the connection be used again.
            status to (stream?.use { it.readLimited() } ?: "")
        } catch (e: IOException) {
            if (generateSequence<Throwable>(e) { it.cause }.any { it is Trust.Changed }) throw DongleException.Untrusted(e)
            throw DongleException.Unreachable(e)
        } catch (e: SecurityException) { // no local network permission (Android 17+)
            throw DongleException.Unreachable(e)
        }
        when (status) {
            200, 202 -> text
            401 -> throw DongleException.Unauthorized()
            else -> {
                val error = runCatching { json.decodeFromString<ErrorBody>(text).error }.getOrNull()
                    ?: throw DongleException.NotADongle()
                if (status == 403 && error.startsWith("setup mode")) throw DongleException.SetupMode(error)
                throw DongleException.Refused(status, error)
            }
        }
    }

    private companion object {
        const val MAX_BODY = 1 shl 20
        val json = Json { ignoreUnknownKeys = true }

        fun java.io.InputStream.readLimited(): String {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = read(buffer)
                if (n < 0) return out.toString("UTF-8")
                out.write(buffer, 0, n)
                if (out.size() > MAX_BODY) throw IOException("answer too long")
            }
        }
    }
}
