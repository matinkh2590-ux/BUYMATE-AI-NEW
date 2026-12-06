package com.example.data.search

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object TorobUrlValidator {
    private const val TOROB_SEARCH_BASE = "https://torob.com/search/?query="
    private const val TOROB_HOME_URL = "https://torob.com"

    fun isSafeExternalProductUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            if (scheme != "https") return false
            if (host.isBlank() || isPrivateOrLocalHost(host)) return false
            // Do not treat Torob homepage alone as a valid product URL
            val normalizedPath = uri.path.orEmpty().trimEnd('/')
            if (isTorobHost(host) && normalizedPath.isEmpty() && uri.query.isNullOrBlank()) {
                return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isValidAuthorizedGatewayUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            scheme == "https" && host.isNotBlank() && !isPrivateOrLocalHost(host)
        } catch (_: Exception) {
            false
        }
    }

    fun isTorobHost(host: String?): Boolean {
        val h = host?.lowercase()?.trim().orEmpty()
        return h == "torob.com" || h.endsWith(".torob.com")
    }

    fun isSafeTorobOrExternalHttpsUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            scheme == "https" && host.isNotBlank() && !isPrivateOrLocalHost(host)
        } catch (_: Exception) {
            false
        }
    }

    fun ensureTrailingSlash(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun buildTorobWebSearchUrl(query: String): String {
        val cleaned = query.trim().ifEmpty { "محصول" }
        val encoded = URLEncoder.encode(cleaned, StandardCharsets.UTF_8.name())
        return "$TOROB_SEARCH_BASE$encoded"
    }

    fun resolveProductOrSearchUrl(productUrl: String?, fallbackSearchUrl: String): String {
        if (isSafeExternalProductUrl(productUrl)) {
            return productUrl!!.trim()
        }
        return if (isSafeTorobOrExternalHttpsUrl(fallbackSearchUrl)) {
            fallbackSearchUrl.trim()
        } else {
            buildTorobWebSearchUrl("محصول")
        }
    }

    fun canonicalizeForDedup(rawUrl: String?): String? {
        if (!isSafeExternalProductUrl(rawUrl)) return null
        return try {
            val uri = URI(rawUrl!!.trim())
            val host = uri.host?.lowercase().orEmpty()
            val path = uri.path.orEmpty().trimEnd('/')
            "$host$path"
        } catch (_: Exception) {
            null
        }
    }

    fun redactUrlForLogging(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "<empty>"
        return try {
            val uri = URI(rawUrl.trim())
            "${uri.scheme ?: "?"}://${uri.host ?: "?"}${uri.path ?: ""}"
        } catch (_: Exception) {
            "<invalid-url>"
        }
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        return host == "localhost" ||
            host == "127.0.0.1" ||
            host == "::1" ||
            host == "0.0.0.0" ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            host.startsWith("169.254.") ||
            is172PrivateRange(host) ||
            host.endsWith(".local")
    }

    private fun is172PrivateRange(host: String): Boolean {
        if (!host.startsWith("172.")) return false
        val secondOctet = host.removePrefix("172.").substringBefore('.').toIntOrNull() ?: return false
        return secondOctet in 16..31
    }
}
