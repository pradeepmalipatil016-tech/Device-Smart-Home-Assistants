package com.scrollless.app.domain.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthDeepLinkTest {
    @Test
    fun acceptsConfirmationCallbackWithFragment() {
        assertEquals(
            AuthDeepLinkValidation.Accepted(AuthDeepLinkKind.EMAIL_CONFIRMATION),
            AuthDeepLinkParser.validate("scrollless://auth-callback#access_token=redacted&refresh_token=redacted")
        )
    }

    @Test
    fun identifiesPasswordRecoveryCallback() {
        assertEquals(
            AuthDeepLinkValidation.Accepted(AuthDeepLinkKind.PASSWORD_RECOVERY),
            AuthDeepLinkParser.validate("scrollless://auth-callback#access_token=redacted&type=recovery")
        )
    }

    @Test
    fun rejectsWrongHostAndMissingPayload() {
        assertTrue(AuthDeepLinkParser.validate("scrollless://other#code=redacted") is AuthDeepLinkValidation.Rejected)
        assertTrue(AuthDeepLinkParser.validate("scrollless://auth-callback") is AuthDeepLinkValidation.Rejected)
    }

    @Test
    fun rejectsProviderErrorWithoutDisplayingProviderDetails() {
        val result = AuthDeepLinkParser.validate("scrollless://auth-callback#error=access_denied&error_description=expired")
        assertEquals(
            AuthDeepLinkValidation.Rejected("This confirmation link is invalid or expired. Please request a new one."),
            result
        )
    }

    @Test
    fun processesTheSameCallbackOnlyOnce() {
        val deduplicator = AuthDeepLinkDeduplicator()
        val uri = "scrollless://auth-callback#code=redacted"
        assertTrue(deduplicator.shouldProcess(uri))
        assertFalse(deduplicator.shouldProcess(uri))
    }
}
