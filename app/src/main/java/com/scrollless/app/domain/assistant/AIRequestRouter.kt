package com.scrollless.app.domain.assistant

sealed interface AIRouteDecision {
    data class Routed(val provider: AIProvider) : AIRouteDecision
    data class Rejected(val error: AIError) : AIRouteDecision
}

interface AIRequestRouter {
    suspend fun route(request: AIRequest, settings: AIProviderSettings): AIRouteDecision
}

class DefaultAIRequestRouter(
    private val registry: AIProviderRegistry,
    private val policy: AIExecutionPolicy,
    private val deviceCapabilities: AIDeviceCapabilities
) : AIRequestRouter {
    override suspend fun route(request: AIRequest, settings: AIProviderSettings): AIRouteDecision {
        when (val requestDecision = policy.evaluateRequest(settings)) {
            is AIPolicyDecision.Blocked -> return AIRouteDecision.Rejected(requestDecision.error)
            AIPolicyDecision.Allowed -> Unit
        }
        val candidates = eligibleProviders(settings)
        if (candidates.isEmpty()) {
            return AIRouteDecision.Rejected(
                AIError(AIErrorCode.NO_PROVIDER, "No AI provider is configured for the current preferences.")
            )
        }

        for (provider in candidates) {
            when (val decision = policy.evaluate(provider, settings)) {
                is AIPolicyDecision.Blocked -> if (settings.routingPreference == AIRoutingPreference.LOCAL_ONLY || provider.descriptor.kind != AIProviderKind.LOCAL_LLM) return AIRouteDecision.Rejected(decision.error)
                AIPolicyDecision.Allowed -> if (provider.isAvailable()) return AIRouteDecision.Routed(provider)
            }
        }
        return AIRouteDecision.Rejected(
            AIError(AIErrorCode.PROVIDER_UNAVAILABLE, "No configured AI provider is currently available.", retryable = true)
        )
    }

    private fun eligibleProviders(settings: AIProviderSettings): List<AIProvider> {
        val all = registry.providers()
        val preferred = settings.preferredProviderId?.let { id -> all.filter { it.descriptor.id == id } }.orEmpty()
        val remaining = all.filterNot { it in preferred }
        val ordered = preferred + remaining
        return when (settings.routingPreference) {
            AIRoutingPreference.LOCAL_ONLY -> ordered.filter { it.descriptor.kind == AIProviderKind.LOCAL_LLM && deviceCapabilities.supportsLocalModel }
            AIRoutingPreference.CLOUD_ONLY -> ordered.filter { it.descriptor.kind != AIProviderKind.LOCAL_LLM && isEnabled(it, settings) }
            AIRoutingPreference.AUTOMATIC -> {
                val local = if (settings.localModelEnabled && deviceCapabilities.supportsLocalModel) ordered.filter { it.descriptor.kind == AIProviderKind.LOCAL_LLM } else emptyList()
                val cloud = if (policy.allowsCloud(settings)) ordered.filter { it.descriptor.kind != AIProviderKind.LOCAL_LLM && isEnabled(it, settings) } else emptyList()
                local + cloud
            }
        }
    }

    private fun isEnabled(provider: AIProvider, settings: AIProviderSettings): Boolean = when (provider.descriptor.kind) {
        AIProviderKind.MANAGED_CLOUD -> settings.managedApiEnabled
        AIProviderKind.BYOK_CLOUD -> settings.byokEnabled
        AIProviderKind.LOCAL_LLM -> settings.localModelEnabled
    }
}
