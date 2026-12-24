package com.example.resolver

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

sealed class ValidationResult {
    data class ValidHttp(val normalizedUrl: String, val host: String) : ValidationResult()
    data class ValidMagnet(val normalizedUri: String) : ValidationResult()
    data class Invalid(val errorCode: String, val reason: String) : ValidationResult()
}

/**
 * Strictly validates user-supplied URLs and redirect targets.
 * Blocks dangerous schemes and prevents SSRF against loopback, private RFC1918,
 * link-local, multicast, and cloud metadata IP ranges.
 */
class UrlValidator(
    private val allowPrivateHostsForTesting: Boolean = false
) {
    private val blockedSchemes = setOf("javascript", "file", "content", "intent", "data", "about", "blob", "ftp")
    private val maxUrlLength = 4096

    fun validate(rawInput: String): ValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ValidationResult.Invalid("EMPTY_URL", "Please enter a URL or magnet link.")
        }
        if (trimmed.length > maxUrlLength) {
            return ValidationResult.Invalid("URL_TOO_LONG", "The URL exceeds the maximum allowed length.")
        }
        if (trimmed.startsWith("magnet:", ignoreCase = true)) {
            return if (trimmed.contains("xt=urn:btih:", ignoreCase = true) ||
                trimmed.contains("xt=urn:btmh:", ignoreCase = true)
            ) {
                ValidationResult.ValidMagnet(trimmed)
            } else {
                ValidationResult.Invalid("INVALID_MAGNET", "Magnet link is missing a valid info-hash (xt=urn:btih:).")
            }
        }

        val candidate = if (!trimmed.contains("://") && trimmed.contains('.') && !trimmed.contains(' ')) {
            val schemeGuess = trimmed.substringBefore(':').lowercase()
            if (trimmed.contains(':') && schemeGuess in blockedSchemes) {
                return ValidationResult.Invalid("BLOCKED_SCHEME", "Scheme '$schemeGuess:' is not supported for security reasons.")
            }
            "https://$trimmed"
        } else {
            trimmed
        }

        val scheme = candidate.substringBefore(':').lowercase()
        if (scheme in blockedSchemes) {
            return ValidationResult.Invalid("BLOCKED_SCHEME", "Scheme '$scheme:' is not supported for security reasons.")
        }
        if (scheme != "http" && scheme != "https") {
            return ValidationResult.Invalid("UNSUPPORTED_SCHEME", "Only http://, https://, and magnet: links are supported.")
        }

        val parsed = candidate.toHttpUrlOrNull()
            ?: return ValidationResult.Invalid("MALFORMED_URL", "The URL format is invalid.")

        val host = parsed.host.lowercase()
        if (host.isBlank()) {
            return ValidationResult.Invalid("MISSING_HOST", "The URL is missing a valid host.")
        }

        if (!allowPrivateHostsForTesting && isBlockedHostLiteral(host)) {
            return ValidationResult.Invalid(
                "SSRF_BLOCKED",
                "Local, loopback, and private network addresses are blocked for security."
            )
        }

        return ValidationResult.ValidHttp(parsed.toString(), host)
    }

    /**
     * Resolves DNS and verifies every returned IP address is publicly routable.
     * Must be invoked on a background dispatcher for both initial hosts and redirect hops.
     */
    fun validateResolvedAddresses(host: String): ValidationResult? {
        if (allowPrivateHostsForTesting) return null
        if (isBlockedHostLiteral(host)) {
            return ValidationResult.Invalid("SSRF_BLOCKED", "Blocked private or loopback destination.")
        }
        val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull()
            ?: return null // Let HTTP client report DNS resolution error cleanly.
        for (addr in addresses) {
            if (isNonPublicAddress(addr)) {
                return ValidationResult.Invalid(
                    "SSRF_BLOCKED",
                    "Destination resolves to a private, loopback, or metadata address and was blocked."
                )
            }
        }
        return null
    }

    internal fun isBlockedHostLiteral(host: String): Boolean {
        val h = host.lowercase().trim('[', ']')
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local")) return true
        if (h == "metadata.google.internal" || h == "metadata") return true
        if (h == "0.0.0.0" || h == "::1" || h == "127.0.0.1") return true
        val numericIpv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(h)
        if (numericIpv4) {
            val parts = h.split('.').mapNotNull { it.toIntOrNull() }
            if (parts.size == 4) {
                val (a, b) = parts[0] to parts[1]
                if (a == 0 || a == 10 || a == 127) return true
                if (a == 169 && b == 254) return true
                if (a == 172 && b in 16..31) return true
                if (a == 192 && b == 168) return true
                if (a == 100 && b in 64..127) return true
                if (a >= 224) return true
            }
        }
        return false
    }

    internal fun isNonPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        if (address is Inet4Address) {
            val b = address.address
            val first = b[0].toInt() and 0xFF
            val second = b[1].toInt() and 0xFF
            if (first == 100 && second in 64..127) return true // Carrier-grade NAT
            if (first == 169 && second == 254) return true // Cloud metadata
            if (first == 198 && second in 18..19) return true // Benchmarking
        }
        if (address is Inet6Address) {
            val first = address.address[0].toInt() and 0xFF
            if ((first and 0xFE) == 0xFC) return true // Unique local fc00::/7
        }
        return false
    }
}
