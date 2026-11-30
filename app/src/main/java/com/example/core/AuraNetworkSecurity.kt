package com.example.core

import java.net.ConnectException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.net.UnknownServiceException
import java.util.Locale

object AuraNetworkSecurity {

    fun isLocalOrLanHost(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.US).removePrefix("[").removeSuffix("]")
        if (clean.isBlank()) return false
        if (clean == "localhost" || clean == "127.0.0.1" || clean == "::1" || clean == "10.0.2.2" || clean == "10.0.3.2") {
            return true
        }
        if (clean.endsWith(".local")) return true

        val parts = clean.split(".")
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            if (a == 127) return true
            if (a == 10) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
        }

        return runCatching {
            val addr = InetAddress.getByName(clean)
            addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress
        }.getOrDefault(false)
    }

    fun validateEndpointUrl(rawUrl: String, allowLocalHttp: Boolean = true): Result<String> {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Endpoint URL cannot be blank."))
        }
        val uri = runCatching { URI(trimmed) }.getOrElse {
            return Result.failure(IllegalArgumentException("Invalid URL syntax: $trimmed"))
        }
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        val host = uri.host.orEmpty()
        if (host.isBlank()) {
            return Result.failure(IllegalArgumentException("Endpoint URL is missing a valid hostname or IP: $trimmed"))
        }
        return when (scheme) {
            "https" -> Result.success(trimmed)
            "http" -> {
                if (!allowLocalHttp) {
                    Result.failure(SecurityException("HTTPS is required for $host."))
                } else if (isLocalOrLanHost(host)) {
                    Result.success(trimmed)
                } else {
                    Result.failure(
                        SecurityException(
                            "Cleartext HTTP is blocked for remote host '$host'. Use https:// or a local/LAN IP (127.0.0.1, 10.0.2.2, 192.168.x.x)."
                        )
                    )
                }
            }
            else -> Result.failure(IllegalArgumentException("Unsupported URL scheme '$scheme'. Use https:// or local http://."))
        }
    }

    fun formatConnectivityError(url: String, error: Throwable): String {
        val msg = error.localizedMessage ?: error.message ?: error::class.java.simpleName
        return when {
            error is UnknownServiceException || msg.contains("CLEARTEXT", ignoreCase = true) ->
                "Cleartext HTTP blocked for $url. For Android Emulator use http://10.0.2.2:11434, for local device use http://127.0.0.1:11434, or configure an HTTPS reverse proxy for remote LAN access."
            error is SocketTimeoutException ->
                "Timed out connecting to $url ($msg). Check server load/model size or increase timeout."
            error is ConnectException ->
                "Connection refused at $url. Ensure the server is running and bound to 0.0.0.0 (e.g. OLLAMA_HOST=0.0.0.0)."
            error is UnknownHostException ->
                "Host not reachable for $url ($msg). Verify LAN IP and Wi-Fi network."
            else -> msg
        }
    }
}
