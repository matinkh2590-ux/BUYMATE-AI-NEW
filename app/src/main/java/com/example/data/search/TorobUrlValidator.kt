package com.example.data.search

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object TorobUrlValidator {
    private const val TOROB_SEARCH_BASE = "https://torob.com/search/?query="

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

    fun ensureTrailingSlash(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun buildTorobWebSearchUrl(query: String): String {
        val cleaned = query.trim().ifEmpty { "محصول" }
        val encoded = URLEncoder.encode(cleaned, StandardCharsets.UTF_8.name())
        return "$TOROB_SEARCH_BASE$encoded"
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        return host == "localhost" ||
            host == "127.0.0.1" ||
            host == "::1" ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            host.startsWith("169.254.") ||
            host.endsWith(".local")
    }
}
