package com.scrollless.app.domain.assistant

import com.scrollless.app.core.privacy.LocalOnlyMode
import com.scrollless.app.domain.integration.IntegrationCapability
import com.scrollless.app.domain.integration.IntegrationRegistry
import com.scrollless.app.domain.integration.IntegrationRequest
import com.scrollless.app.domain.integration.IntegrationResult
import com.scrollless.app.domain.featuregap.DefaultFeatureGapManager
import com.scrollless.app.domain.featuregap.FeatureGap
import com.scrollless.app.domain.featuregap.FeatureGapRepository
import com.scrollless.app.domain.personalization.AdaptivePersonalizationEngine
import com.scrollless.app.domain.personalization.LearnedPreference
import com.scrollless.app.domain.personalization.PersonalizationKey
import com.scrollless.app.domain.personalization.PersonalizationSettings
import com.scrollless.app.domain.personalization.PreferenceSource
import com.scrollless.app.domain.personalization.UserPreferenceRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AIEngineTest {
    @Test
    fun registryRegistersAndFindsProvidersWithoutDuplicates() {
        val registry = DefaultAIProviderRegistry()
        val provider = FakeProvider("managed", AIProviderKind.MANAGED_CLOUD)

        assertTrue(registry.register(provider))
        assertFalse(registry.register(provider))
        assertEquals(provider, registry.provider("managed"))
        assertFalse(registry.unregister("unknown"))
        assertTrue(registry.unregister("managed"))
    }

    @Test
    fun unknownProviderIsNotAvailable() {
        val registry = DefaultAIProviderRegistry()
        assertEquals(null, registry.provider("missing"))
    }

    @Test
    fun unavailableProviderIsRejected() = runBlocking {
        val provider = FakeProvider("managed", AIProviderKind.MANAGED_CLOUD, available = false)
        val router = router(provider)

        val result = router.route(textRequest(), AIProviderSettings())

        assertTrue(result is AIRouteDecision.Rejected)
        assertEquals(AIErrorCode.PROVIDER_UNAVAILABLE, (result as AIRouteDecision.Rejected).error.code)
    }

    @Test
    fun localOnlyModePreventsCloudProviderAvailabilityChecks() = runBlocking {
        val provider = FakeProvider("managed", AIProviderKind.MANAGED_CLOUD)
        val registry = DefaultAIProviderRegistry().also { it.register(provider) }
        val policy = DefaultAIExecutionPolicy(LocalOnlyMode { true })
        val router = DefaultAIRequestRouter(registry, policy, AIDeviceCapabilities(supportsLocalModel = false))

        val result = router.route(textRequest(), AIProviderSettings())

        assertTrue(result is AIRouteDecision.Rejected)
        assertEquals(0, provider.availabilityChecks)
    }

    @Test
    fun cloudOnlyPreferenceIsBlockedByLocalOnlyMode() = runBlocking {
        val policy = DefaultAIExecutionPolicy(LocalOnlyMode { true })
        val router = DefaultAIRequestRouter(DefaultAIProviderRegistry(), policy, AIDeviceCapabilities(false))

        val result = router.route(textRequest(), AIProviderSettings(routingPreference = AIRoutingPreference.CLOUD_ONLY))

        assertEquals(AIErrorCode.LOCAL_ONLY_BLOCKED, (result as AIRouteDecision.Rejected).error.code)
    }

    @Test
    fun assistantRejectsInvalidRequestsBeforeRouting() = runBlocking {
        val assistant = DefaultScrollLessAssistant(
            router(FakeProvider("managed", AIProviderKind.MANAGED_CLOUD)),
            AIProviderSettingsStore { AIProviderSettings() },
            InMemoryAIConversationContext()
        )

        val result = assistant.process(AIRequest(AIRequestContent.Text("   ")))

        assertEquals(AIErrorCode.INVALID_REQUEST, (result as AssistantResult.Failure).error.code)
    }

    @Test
    fun assistantRoutesIntegrationIntentThroughRegistry() = runBlocking {
        var called = false
        val registry = object : IntegrationRegistry {
            override fun register(provider: com.scrollless.app.domain.integration.IntegrationProvider) = true
            override fun unregister(providerId: String) = false
            override fun provider(providerId: String) = null
            override fun providers() = emptyList<com.scrollless.app.domain.integration.IntegrationProvider>()
            override suspend fun execute(request: IntegrationRequest): IntegrationResult {
                called = request.capability == IntegrationCapability.CURRENCY
                return IntegrationResult.Success("frankfurter", "reference rate")
            }
        }
        val assistant = DefaultScrollLessAssistant(router(FakeProvider("managed", AIProviderKind.MANAGED_CLOUD)), AIProviderSettingsStore { AIProviderSettings() }, InMemoryAIConversationContext(), integrationRegistry = registry)
        val result = assistant.process(AIRequest(AIRequestContent.Text("convert 100 USD to INR")))
        assertTrue(called)
        assertTrue(result is AssistantResult.Success)
        assertEquals("reference rate", ((result as AssistantResult.Success).response.content as AIResponseContent.Text).value)
    }

    @Test
    fun assistantRecordsKnownUnsupportedRequestWithoutRoutingToProvider() = runBlocking {
        val repository = object : FeatureGapRepository {
            val items = mutableListOf<FeatureGap>()
            override fun list() = items.toList()
            override fun save(featureGap: FeatureGap) { items.removeAll { it.id == featureGap.id }; items += featureGap }
            override fun delete(id: String) { items.removeAll { it.id == id } }
            override fun clear() = items.clear()
        }
        val provider = FakeProvider("managed", AIProviderKind.MANAGED_CLOUD)
        val assistant = DefaultScrollLessAssistant(
            router(provider),
            AIProviderSettingsStore { AIProviderSettings() },
            InMemoryAIConversationContext(),
            featureGapManager = DefaultFeatureGapManager(repository)
        )

        val result = assistant.process(AIRequest(AIRequestContent.Text("Book a train ticket")))

        assertEquals(0, provider.availabilityChecks)
        assertEquals("feature-gap", (result as AssistantResult.Success).response.providerId)
        assertEquals(1, repository.items.single().requestCount)
    }

    @Test
    fun assistantUsesLearnedWeatherLocationOnlyWhenRequestOmitsLocation() = runBlocking {
        var received: IntegrationRequest? = null
        val registry = object : IntegrationRegistry {
            override fun register(provider: com.scrollless.app.domain.integration.IntegrationProvider) = true
            override fun unregister(providerId: String) = false
            override fun provider(providerId: String) = null
            override fun providers() = emptyList<com.scrollless.app.domain.integration.IntegrationProvider>()
            override suspend fun execute(request: IntegrationRequest): IntegrationResult { received = request; return IntegrationResult.Success("open-meteo", "weather") }
        }
        val repository = object : UserPreferenceRepository {
            private val preference = LearnedPreference(PersonalizationKey.WEATHER_LOCATION, "Delhi", 1.0, PreferenceSource.EXPLICIT, 1L)
            override fun settings() = PersonalizationSettings(true)
            override fun setEnabled(enabled: Boolean) = Unit
            override fun preferences() = listOf(preference)
            override fun preference(key: PersonalizationKey) = if (key == PersonalizationKey.WEATHER_LOCATION) preference else null
            override fun savePreference(preference: LearnedPreference) = Unit
            override fun deletePreference(key: PersonalizationKey) = Unit
            override fun clearLearnedData() = Unit
            override fun commandPatterns() = emptyList<com.scrollless.app.domain.personalization.CommandPattern>()
            override fun recordCommand(pattern: com.scrollless.app.domain.personalization.CommandPattern) = Unit
            override fun fileReferences() = emptyList<com.scrollless.app.domain.personalization.FileAccessReference>()
            override fun recordFileReference(reference: com.scrollless.app.domain.personalization.FileAccessReference) = Unit
        }
        val assistant = DefaultScrollLessAssistant(router(FakeProvider("managed", AIProviderKind.MANAGED_CLOUD)), AIProviderSettingsStore { AIProviderSettings() }, InMemoryAIConversationContext(), integrationRegistry = registry, personalizationEngine = AdaptivePersonalizationEngine(repository))
        assistant.process(AIRequest(AIRequestContent.Text("What's the weather?")))
        assertEquals("Delhi", received?.parameters?.get("location"))
    }

    @Test
    fun assistantReturnsProviderFailure() = runBlocking {
        val provider = FakeProvider("managed", AIProviderKind.MANAGED_CLOUD, failure = AIProviderResult.Failure("provider failed"))
        val assistant = DefaultScrollLessAssistant(router(provider), AIProviderSettingsStore { AIProviderSettings() }, InMemoryAIConversationContext())

        val result = assistant.process(textRequest())

        assertEquals(AIErrorCode.PROVIDER_FAILURE, (result as AssistantResult.Failure).error.code)
    }

    @Test
    fun assistantMaintainsConversationContext() = runBlocking {
        val provider = FakeProvider("local", AIProviderKind.LOCAL_LLM)
        val context = InMemoryAIConversationContext()
        val assistant = DefaultScrollLessAssistant(
            DefaultAIRequestRouter(
                DefaultAIProviderRegistry().also { it.register(provider) },
                DefaultAIExecutionPolicy(LocalOnlyMode { true }),
                AIDeviceCapabilities(supportsLocalModel = true)
            ),
            AIProviderSettingsStore { AIProviderSettings(localModelEnabled = true, routingPreference = AIRoutingPreference.LOCAL_ONLY) },
            context
        )
        val request = textRequest(conversationId = "conversation-1")

        assertTrue(assistant.process(request) is AssistantResult.Success)
        assertEquals(2, context.messages("conversation-1").size)
        assertEquals("hello", context.messages("conversation-1").first().content)
    }

    private fun textRequest(conversationId: String = "conversation"): AIRequest = AIRequest(
        content = AIRequestContent.Text("hello"),
        conversationId = conversationId,
        requestId = "request"
    )

    private fun router(provider: FakeProvider): AIRequestRouter = DefaultAIRequestRouter(
        DefaultAIProviderRegistry().also { it.register(provider) },
        DefaultAIExecutionPolicy(LocalOnlyMode { false }),
        AIDeviceCapabilities(supportsLocalModel = true)
    )

    private class FakeProvider(
        id: String,
        kind: AIProviderKind,
        private val available: Boolean = true,
        private val failure: AIProviderResult? = null
    ) : AIProvider {
        var availabilityChecks: Int = 0
            private set

        override val descriptor = AIProviderDescriptor(id, kind, setOf(AIProviderCapability.TEXT, AIProviderCapability.CONTEXT), id)

        override suspend fun isAvailable(): Boolean {
            availabilityChecks++
            return available
        }

        override suspend fun execute(request: AIRequest): AIProviderResult = failure ?: AIProviderResult.Success(AIResponseContent.Text("response"))
    }
}
