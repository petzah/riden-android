package uk.znik.ridenpsu.net

import java.net.URI

/** Where a dongle's web server is. */
data class Address(val host: String, val port: Int = HTTP, val secure: Boolean = false) {
    private val authority: String
        get() {
            val h = if (':' in host) "[$host]" else host
            return if (port == if (secure) HTTPS else HTTP) h else "$h:$port"
        }
    val url get() = "${if (secure) "https" else "http"}://$authority/"
    override fun toString() = authority

    /** Where the same dongle speaks HTTPS; null if that can't be known (another port, set up by the user). */
    fun secured(): Address? = if (secure) this else if (port == HTTP) Address(host, HTTPS, true) else null

    companion object {
        const val HTTP = 80
        const val HTTPS = 443

        /** What someone types: a name or IP address, with or without http:// or https://, port and path. */
        fun parse(text: String): Address? {
            val s = text.trim()
            if (s.isEmpty()) return null
            // A bare IPv6 address has several colons and no brackets.
            val bare = if (s.count { it == ':' } > 1 && "://" !in s && '[' !in s) "[$s]" else s
            val uri = runCatching { URI(if ("://" in bare) bare else "http://$bare") }.getOrNull() ?: return null
            val secure = uri.scheme.equals("https", ignoreCase = true)
            if (!secure && !uri.scheme.equals("http", ignoreCase = true) || uri.userInfo != null) return null
            val host = uri.host?.removeSurrounding("[", "]") ?: return null
            if (host.isEmpty() || uri.port == 0 || uri.port > 65535) return null
            return Address(host.lowercase(), if (uri.port >= 0) uri.port else if (secure) HTTPS else HTTP, secure)
        }
    }
}
