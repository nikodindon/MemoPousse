package com.nikodindon.memopousse.sync

import java.net.URI
import java.util.Locale

object SyncPolicy {
    fun normalizeUrl(value: String, debug: Boolean): String {
        require(value.length <= 2048 && value == value.trim() && '\\' !in value && '%' !in value)
        val uri = URI(value)
        val host = requireNotNull(uri.host).lowercase(Locale.ROOT)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null)
        require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/")
        require(uri.port == -1 || uri.port in 1..65535)
        require(host != "0.0.0.0" && host != "[::]" && host != "::")
        require(scheme == "https" || (debug && scheme == "http" && host == "127.0.0.1"))
        val port = if (uri.port == -1 || (scheme == "https" && uri.port == 443)) "" else ":${uri.port}"
        return "$scheme://$host$port"
    }

    fun validToken(value: String): Boolean = value.length in 32..512 && value.all { it.code in 33..126 }
    fun backoff(attempt: Int): Long = (30_000L * (1L shl attempt.coerceIn(0, 10))).coerceAtMost(21_600_000L)
}

enum class SyncFailure(val state: String) {
    RETRY("RETRY_WAIT"), AUTH("AUTH_REQUIRED"), CONFLICT("CONFLICT"),
    TLS("ERROR"), URL("ERROR"), INCOMPATIBLE("ERROR"), KEY("AUTH_REQUIRED"),
}

class Credentials(val url: String, val token: String) {
    override fun toString() = "Credentials(<redacted>)"
}
