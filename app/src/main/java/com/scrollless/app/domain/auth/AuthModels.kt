package com.scrollless.app.domain.auth

import kotlinx.coroutines.flow.StateFlow

sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val userId: String) : AuthState
    data class Error(val message: String) : AuthState
}

sealed interface AuthResult {
    data object Success : AuthResult
    data class Failure(val message: String) : AuthResult
}

interface AuthRepository {
    val state: StateFlow<AuthState>
    suspend fun register(email: String, password: String): AuthResult
    suspend fun login(email: String, password: String): AuthResult
    suspend fun logout(): AuthResult
    suspend fun requestPasswordReset(email: String): AuthResult
    suspend fun updatePassword(password: String): AuthResult
    fun currentUserId(): String?
}
