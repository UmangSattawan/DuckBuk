package com.duckbuk.app.data

import com.duckbuk.app.BuildConfig

object AppConfig {
    /**
     * All server endpoints and credentials flow from `.env` (or `.env.example` template)
     * via the Secrets Gradle Plugin (`BuildConfig`).
     * Updating `.env` automatically updates the entire application.
     */
    val BASE_URL: String
        get() = BuildConfig.DUCKBUK_BASE_URL.trim().trimEnd('/')

    val WS_BASE_URL: String
        get() {
            val configured = BuildConfig.DUCKBUK_WS_BASE_URL.trim().trimEnd('/')
            if (configured.isNotEmpty()) return configured
            return when {
                BASE_URL.startsWith("https://", ignoreCase = true) ->
                    "wss://" + BASE_URL.removePrefix("https://").removePrefix("HTTPS://")
                BASE_URL.startsWith("http://", ignoreCase = true) ->
                    "ws://" + BASE_URL.removePrefix("http://").removePrefix("HTTP://")
                else -> "wss://$BASE_URL"
            }
        }

    val API_TOKEN: String
        get() = BuildConfig.DUCKBUK_API_TOKEN.trim()

    val APP_VERSION: String
        get() = BuildConfig.VERSION_NAME

    val STUN_SERVERS = listOf(
        "stun:stun.l.google.com:19302",
        "stun:stun1.l.google.com:19302"
    )

    fun normalizePrefix(rawPrefix: String?): String {
        val cleaned = rawPrefix.orEmpty().trim().trimEnd('/')
        return if (cleaned.isEmpty()) "" else if (cleaned.startsWith("/")) cleaned else "/$cleaned"
    }

    fun buildRestUrl(apiPrefix: String, path: String): String {
        val normPrefix = normalizePrefix(apiPrefix)
        val normPath = if (path.startsWith("/")) path else "/$path"
        return "$BASE_URL$normPrefix$normPath"
    }

    fun buildWsUrl(apiPrefix: String, path: String): String {
        val normPrefix = normalizePrefix(apiPrefix)
        val normPath = if (path.startsWith("/")) path else "/$path"
        return "$WS_BASE_URL$normPrefix$normPath?v=$APP_VERSION&token=$API_TOKEN"
    }

    fun resolveAvatarUrl(avatarUrl: String?): String? {
        if (avatarUrl.isNullOrBlank()) return null
        val trimmed = avatarUrl.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            val suffix = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
            "$BASE_URL$suffix"
        }
    }
}
