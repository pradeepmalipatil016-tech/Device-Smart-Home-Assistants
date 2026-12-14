package com.scrollless.app.domain.assistant

import java.util.UUID

interface ScrollLessAssistant {
    suspend fun process(request: AIRequest): AssistantResult

    suspend fun confirm(input: AssistantInput, selectedPhoneNumber: String? = null): AssistantResult = process(input)

    suspend fun process(input: AssistantInput): AssistantResult = process(input.toRequest())
}

data class AssistantInput(
    val text: String,
    val source: Source,
    val conversationId: String? = null,
    val metadata: Map<String, String> = emptyMap()
) {
    enum class Source { TEXT, VOICE }

    fun toRequest(): AIRequest = AIRequest(
        content = AIRequestContent.Text(text),
        conversationId = conversationId ?: UUID.randomUUID().toString(),
        metadata = metadata + ("input_source" to source.name.lowercase())
    )
}

data class AIRequest(
    val content: AIRequestContent,
    val requestId: String = UUID.randomUUID().toString(),
    val conversationId: String = UUID.randomUUID().toString(),
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val metadata: Map<String, String> = emptyMap(),
    val context: List<AIMessage> = emptyList(),
    val streaming: AIStreamingMode = AIStreamingMode.NotRequested
)

sealed interface AIRequestContent {
    data class Text(val value: String) : AIRequestContent
    data class Structured(val type: String, val fields: Map<String, Any?>) : AIRequestContent
}

data class AIMessage(
    val role: AIMessageRole,
    val content: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

enum class AIMessageRole { USER, ASSISTANT, SYSTEM }

enum class AIStreamingMode { NotRequested, Future }

data class AIResponse(
    val requestId: String,
    val conversationId: String,
    val providerId: String,
    val content: AIResponseContent,
    val status: AIExecutionStatus,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val metadata: Map<String, String> = emptyMap()
)

sealed interface AIResponseContent {
    data class Text(val value: String) : AIResponseContent
    data class Structured(val type: String, val fields: Map<String, Any?>) : AIResponseContent
}

enum class AIExecutionStatus { COMPLETED, FAILED, BLOCKED, UNAVAILABLE }

enum class AIErrorCode {
    INVALID_REQUEST,
    LOCAL_ONLY_BLOCKED,
    NO_PROVIDER,
    PROVIDER_UNAVAILABLE,
    PROVIDER_FAILURE
}

data class AIError(val code: AIErrorCode, val message: String, val retryable: Boolean = false)

sealed interface AssistantResult {
    data class Success(val response: AIResponse) : AssistantResult
    data class Failure(val error: AIError) : AssistantResult
    data class Unsupported(val message: String) : AssistantResult
}
