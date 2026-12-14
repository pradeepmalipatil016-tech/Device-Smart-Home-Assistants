package com.scrollless.app.domain.android

interface AndroidActionExecutor {
    suspend fun execute(command: AndroidCommand, confirmed: Boolean = false): AndroidActionResult
}

interface AndroidCapabilityProvider {
    fun supports(command: AndroidCommand): Boolean
    fun unavailableReason(command: AndroidCommand): String?
}

fun interface AndroidCommandEngine {
    suspend fun handle(input: String): AndroidActionResult?

    suspend fun confirm(input: String, selectedPhoneNumber: String? = null): AndroidActionResult? = handle(input)
}
