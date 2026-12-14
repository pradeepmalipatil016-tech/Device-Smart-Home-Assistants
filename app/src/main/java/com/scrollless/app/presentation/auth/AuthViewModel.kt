package com.scrollless.app.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scrollless.app.domain.auth.AuthRepository
import com.scrollless.app.domain.auth.AuthResult
import com.scrollless.app.domain.auth.AuthState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class AuthViewModel @Inject constructor(private val repository: AuthRepository) : ViewModel() {
    val state: StateFlow<AuthState> = repository.state
    fun register(email: String, password: String, onResult: (AuthResult) -> Unit = {}) = viewModelScope.launch {
        onResult(repository.register(email, password))
    }
    fun login(email: String, password: String, onResult: (AuthResult) -> Unit = {}) = viewModelScope.launch {
        onResult(repository.login(email, password))
    }
    fun logout(onResult: (AuthResult) -> Unit = {}) = viewModelScope.launch { onResult(repository.logout()) }
    fun requestPasswordReset(email: String, onResult: (AuthResult) -> Unit = {}) = viewModelScope.launch {
        onResult(repository.requestPasswordReset(email))
    }
    fun updatePassword(password: String, onResult: (AuthResult) -> Unit = {}) = viewModelScope.launch {
        onResult(repository.updatePassword(password))
    }
}
