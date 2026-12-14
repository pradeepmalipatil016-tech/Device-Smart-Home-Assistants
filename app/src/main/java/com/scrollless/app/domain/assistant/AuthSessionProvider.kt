package com.scrollless.app.domain.assistant

fun interface AuthSessionProvider {
    suspend fun accessToken(): String?
}
