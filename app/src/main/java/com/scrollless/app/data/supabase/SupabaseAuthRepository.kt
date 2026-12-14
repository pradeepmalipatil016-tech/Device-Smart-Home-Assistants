package com.scrollless.app.data.supabase

import com.scrollless.app.core.privacy.LocalOnlyMode
import com.scrollless.app.domain.assistant.AuthSessionProvider
import com.scrollless.app.domain.auth.AuthRepository
import com.scrollless.app.domain.auth.AuthResult
import com.scrollless.app.domain.auth.AuthState
import com.scrollless.app.domain.auth.AuthDeepLinkConfig
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SupabaseAuthRepository @Inject constructor(
    private val clientProvider: SupabaseClientProvider,
    private val localOnlyMode: LocalOnlyMode
) : AuthRepository, AuthSessionProvider {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    override val state: StateFlow<AuthState> = _state.asStateFlow()

    init {
        val client = clientProvider.getOrNull()
        if (client == null) {
            _state.value = AuthState.SignedOut
        } else {
            scope.launch {
                client.auth.sessionStatus.collect { status ->
                    _state.value = when (status) {
                        SessionStatus.Initializing -> AuthState.Loading
                        is SessionStatus.Authenticated -> AuthState.SignedIn(status.session.user?.id ?: "")
                        is SessionStatus.NotAuthenticated -> AuthState.SignedOut
                        is SessionStatus.RefreshFailure -> AuthState.Error("Your session expired. Please sign in again.")
                    }
                }
            }
        }
    }

    override suspend fun register(email: String, password: String): AuthResult = runAuthCall {
        if (localOnlyMode.isEnabled()) return@runAuthCall AuthResult.Failure("Local-only Mode blocks cloud authentication.")
        requireCredentials(email, password)
        val client = clientProvider.getOrNull()
        if (client == null) AuthResult.Failure("Supabase is not configured. Add local.properties values first.")
        else {
            client.auth.signUpWith(Email, AuthDeepLinkConfig.callbackUri) {
                this.email = email
                this.password = password
            }
            AuthResult.Success
        }
    }

    override suspend fun login(email: String, password: String): AuthResult = runAuthCall {
        if (localOnlyMode.isEnabled()) return@runAuthCall AuthResult.Failure("Local-only Mode blocks cloud authentication.")
        requireCredentials(email, password)
        val client = clientProvider.getOrNull()
        if (client == null) AuthResult.Failure("Supabase is not configured. Add local.properties values first.")
        else {
            client.auth.signInWith(Email) { this.email = email; this.password = password }
            AuthResult.Success
        }
    }

    override suspend fun logout(): AuthResult = runAuthCall {
        if (localOnlyMode.isEnabled()) return@runAuthCall AuthResult.Failure("Local-only Mode blocks cloud authentication.")
        val client = clientProvider.getOrNull()
        if (client == null) AuthResult.Failure("Supabase is not configured. Add local.properties values first.")
        else {
            client.auth.signOut()
            AuthResult.Success
        }
    }

    override suspend fun requestPasswordReset(email: String): AuthResult = runAuthCall {
        if (localOnlyMode.isEnabled()) return@runAuthCall AuthResult.Failure("Local-only Mode blocks cloud authentication.")
        requireValidEmail(email)
        val client = clientProvider.getOrNull()
        if (client == null) AuthResult.Failure("Supabase is not configured. Add local.properties values first.")
        else {
            client.auth.resetPasswordForEmail(email.trim(), AuthDeepLinkConfig.callbackUri)
            AuthResult.Success
        }
    }

    override suspend fun updatePassword(password: String): AuthResult = runAuthCall {
        if (localOnlyMode.isEnabled()) return@runAuthCall AuthResult.Failure("Local-only Mode blocks cloud authentication.")
        requireNewPassword(password)
        val client = clientProvider.getOrNull()
        if (client == null) AuthResult.Failure("Supabase is not configured. Add local.properties values first.")
        else {
            if (client.auth.currentSessionOrNull() == null) {
                AuthResult.Failure("This password reset link is invalid or expired. Please request a new one.")
            } else {
                client.auth.updateUser { this.password = password }
                AuthResult.Success
            }
        }
    }

    override fun currentUserId(): String? = clientProvider.getOrNull()?.auth?.currentUserOrNull()?.id

    override suspend fun accessToken(): String? = if (localOnlyMode.isEnabled()) null else clientProvider.getOrNull()?.auth?.currentSessionOrNull()?.accessToken

    private fun requireCredentials(email: String, password: String) {
        require(email.isNotBlank() && password.isNotBlank()) { "Email and password are required." }
    }

    private fun requireValidEmail(email: String) {
        require(EMAIL_PATTERN.matches(email.trim())) { "Enter a valid email address." }
    }

    private fun requireNewPassword(password: String) {
        require(password.length >= MIN_PASSWORD_LENGTH) { "Password must be at least $MIN_PASSWORD_LENGTH characters." }
    }

    private suspend fun runAuthCall(block: suspend () -> AuthResult): AuthResult = try {
        block()
    } catch (_: Exception) {
        AuthResult.Failure("Authentication could not be completed. Check your connection and credentials.")
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 8
        val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
