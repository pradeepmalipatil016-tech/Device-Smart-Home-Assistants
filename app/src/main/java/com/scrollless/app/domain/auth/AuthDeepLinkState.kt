package com.scrollless.app.domain.auth

sealed interface AuthDeepLinkState {
    data object Idle : AuthDeepLinkState
    data object Success : AuthDeepLinkState
    data object RecoveryReady : AuthDeepLinkState
    data class Error(val message: String) : AuthDeepLinkState
}
