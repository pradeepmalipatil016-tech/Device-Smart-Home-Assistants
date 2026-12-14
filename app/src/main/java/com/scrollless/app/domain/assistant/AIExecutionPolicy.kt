package com.scrollless.app.domain.assistant

import com.scrollless.app.core.privacy.LocalOnlyMode

sealed interface AIPolicyDecision {
    data object Allowed : AIPolicyDecision
    data class Blocked(val error: AIError) : AIPolicyDecision
}

interface AIExecutionPolicy {
    fun evaluateRequest(settings: AIProviderSettings): AIPolicyDecision
    fun allowsCloud(settings: AIProviderSettings): Boolean
    fun evaluate(provider: AIProvider, settings: AIProviderSettings): AIPolicyDecision
}

class DefaultAIExecutionPolicy(private val localOnlyMode: LocalOnlyMode) : AIExecutionPolicy {
    override fun allowsCloud(settings: AIProviderSettings): Boolean = !localOnlyMode.isEnabled()

    override fun evaluateRequest(settings: AIProviderSettings): AIPolicyDecision =
        if (localOnlyMode.isEnabled() && settings.routingPreference == AIRoutingPreference.CLOUD_ONLY) {
            AIPolicyDecision.Blocked(AIError(AIErrorCode.LOCAL_ONLY_BLOCKED, "Local-only Mode blocks cloud AI requests."))
        } else {
            AIPolicyDecision.Allowed
        }

    override fun evaluate(provider: AIProvider, settings: AIProviderSettings): AIPolicyDecision {
        if (localOnlyMode.isEnabled() && provider.descriptor.kind != AIProviderKind.LOCAL_LLM) {
            return AIPolicyDecision.Blocked(
                AIError(AIErrorCode.LOCAL_ONLY_BLOCKED, "Local-only Mode blocks cloud AI requests.")
            )
        }
        if (settings.routingPreference == AIRoutingPreference.LOCAL_ONLY && provider.descriptor.kind != AIProviderKind.LOCAL_LLM) {
            return AIPolicyDecision.Blocked(
                AIError(AIErrorCode.LOCAL_ONLY_BLOCKED, "The current AI preference allows local AI only.")
            )
        }
        if (settings.routingPreference == AIRoutingPreference.CLOUD_ONLY && provider.descriptor.kind == AIProviderKind.LOCAL_LLM) {
            return AIPolicyDecision.Blocked(
                AIError(AIErrorCode.NO_PROVIDER, "The current AI preference requires a cloud provider.")
            )
        }
        return AIPolicyDecision.Allowed
    }
}
