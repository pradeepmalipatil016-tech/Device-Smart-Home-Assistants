package com.scrollless.app.domain.assistant

enum class AIProviderKind { MANAGED_CLOUD, BYOK_CLOUD, LOCAL_LLM }

enum class AIProviderCapability { TEXT, STRUCTURED, STREAMING, CONTEXT }

data class AIProviderDescriptor(
    val id: String,
    val kind: AIProviderKind,
    val capabilities: Set<AIProviderCapability>,
    val displayName: String
)

interface AIProvider {
    val descriptor: AIProviderDescriptor
    suspend fun isAvailable(): Boolean
    suspend fun execute(request: AIRequest): AIProviderResult
}

sealed interface AIProviderResult {
    data class Success(
        val content: AIResponseContent,
        val metadata: Map<String, String> = emptyMap()
    ) : AIProviderResult

    data class Failure(
        val message: String,
        val retryable: Boolean = false
    ) : AIProviderResult
}

interface ScrollLessManagedAIProvider : AIProvider

interface ByokAIProvider : AIProvider

interface LocalLlmProvider : AIProvider
