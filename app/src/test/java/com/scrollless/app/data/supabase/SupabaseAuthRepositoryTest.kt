package com.scrollless.app.data.supabase

import com.scrollless.app.domain.auth.AuthResult
import com.scrollless.app.domain.auth.AuthState
import com.scrollless.app.core.privacy.LocalOnlyMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseAuthRepositoryTest {
    private val repository = SupabaseAuthRepository(object : SupabaseClientProvider {
        override fun getOrNull() = null
    }, LocalOnlyMode { false })

    @Test fun missingConfigurationStartsSignedOut() {
        assertEquals(AuthState.SignedOut, repository.state.value)
    }

    @Test fun missingConfigurationDoesNotClaimSuccessfulLogin() = runBlocking {
        val result = repository.login("user@example.com", "password")
        assertTrue(result is AuthResult.Failure)
    }

    @Test fun missingConfigurationDoesNotClaimSuccessfulLogout() = runBlocking {
        val result = repository.logout()
        assertTrue(result is AuthResult.Failure)
    }

    @Test fun missingConfigurationDoesNotClaimSuccessfulPasswordResetRequest() = runBlocking {
        val result = repository.requestPasswordReset("user@example.com")
        assertTrue(result is AuthResult.Failure)
    }

    @Test fun invalidPasswordResetEmailIsRejectedBeforeClientUse() = runBlocking {
        val result = repository.requestPasswordReset("not-an-email")
        assertEquals(AuthResult.Failure("Authentication could not be completed. Check your connection and credentials."), result)
    }

    @Test fun missingConfigurationDoesNotClaimSuccessfulPasswordUpdate() = runBlocking {
        val result = repository.updatePassword("new-password")
        assertTrue(result is AuthResult.Failure)
    }

    @Test fun localOnlyModeBlocksAuthentication() = runBlocking {
        val localRepository = SupabaseAuthRepository(object : SupabaseClientProvider {
            override fun getOrNull() = null
        }, LocalOnlyMode { true })
        val result = localRepository.login("user@example.com", "password")
        assertEquals(AuthResult.Failure("Local-only Mode blocks cloud authentication."), result)
    }
}
