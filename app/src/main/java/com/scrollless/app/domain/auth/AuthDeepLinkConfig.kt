package com.scrollless.app.domain.auth

import java.net.URI

object AuthDeepLinkConfig {
    const val scheme = "scrollless"
    const val host = "auth-callback"
    const val callbackUri = "$scheme://$host"
}

sealed interface AuthDeepLinkValidation {
    data class Accepted(val kind: AuthDeepLinkKind) : AuthDeepLinkValidation
    data class Rejected(val message: String) : AuthDeepLinkValidation
}

enum class AuthDeepLinkKind {
    EMAIL_CONFIRMATION,
    PASSWORD_RECOVERY
}

object AuthDeepLinkParser {
    fun validate(uri: String): AuthDeepLinkValidation {
        val parsed = try {
            URI(uri)
        } catch (_: IllegalArgumentException) {
            return AuthDeepLinkValidation.Rejected("This confirmation link is invalid or expired. Please request a new one.")
        }

        if (parsed.scheme != AuthDeepLinkConfig.scheme || parsed.host != AuthDeepLinkConfig.host) {
            return AuthDeepLinkValidation.Rejected("This confirmation link is not for Lessly.")
        }

        val fragment = parsed.rawFragment.orEmpty()
        val query = parsed.rawQuery.orEmpty()
        if (fragment.isBlank() && query.isBlank()) {
            return AuthDeepLinkValidation.Rejected("This confirmation link is incomplete or expired. Please request a new one.")
        }

        if (fragment.contains("error=") || query.contains("error=")) {
            return AuthDeepLinkValidation.Rejected("This confirmation link is invalid or expired. Please request a new one.")
        }

        val parameters = (fragment + "&" + query).split('&')
        val kind = if (parameters.any { it == "type=recovery" }) {
            AuthDeepLinkKind.PASSWORD_RECOVERY
        } else {
            AuthDeepLinkKind.EMAIL_CONFIRMATION
        }
        return AuthDeepLinkValidation.Accepted(kind)
    }
}

class AuthDeepLinkDeduplicator {
    private val processedUris = mutableSetOf<String>()

    @Synchronized
    fun shouldProcess(uri: String): Boolean = processedUris.add(uri)
}
