package com.scrollless.app.domain.integration

import com.scrollless.app.core.privacy.LocalOnlyMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationRegistryTest {
    private fun provider(providerId: String = "open-meteo", available: Boolean = true, result: IntegrationResult = IntegrationResult.Success(providerId, "ok")) = object : IntegrationProvider {
        override val id = providerId
        override val capabilities = setOf(IntegrationCapability.WEATHER)
        var calls = 0
        override suspend fun isAvailable() = available
        override suspend fun execute(request: IntegrationRequest): IntegrationResult { calls++; return result }
    }

    @Test fun registrationAndUnknownProviderRules() {
        val registry = DefaultIntegrationRegistry(IntegrationPolicy(setOf("approved"), LocalOnlyMode { false }))
        val p = provider("approved")
        assertTrue(registry.register(p)); assertFalse(registry.register(p)); assertEquals(p, registry.provider("approved")); assertEquals(null, registry.provider("missing"))
    }

    @Test fun unapprovedProviderIsRejected() = runBlocking {
        val registry = DefaultIntegrationRegistry(IntegrationPolicy(setOf("other"), LocalOnlyMode { false })).also { it.register(provider("paid-looking")) }
        val result = registry.execute(IntegrationRequest(IntegrationCapability.WEATHER, "forecast"))
        assertEquals(IntegrationStatus.PROVIDER_UNAVAILABLE, (result as IntegrationResult.Failure).status)
    }

    @Test fun localOnlyBlocksBeforeProviderOrRetry() = runBlocking {
        val p = provider("approved")
        val registry = DefaultIntegrationRegistry(IntegrationPolicy(setOf("approved"), LocalOnlyMode { true })).also { it.register(p) }
        val result = registry.execute(IntegrationRequest(IntegrationCapability.WEATHER, "forecast"))
        assertEquals(IntegrationStatus.BLOCKED_LOCAL_ONLY, (result as IntegrationResult.Failure).status)
        assertEquals(0, p.calls)
    }

    @Test fun cacheDeduplicatesAndExpires() = runBlocking {
        val p = provider("approved")
        val cache = InMemoryIntegrationCache()
        val registry = DefaultIntegrationRegistry(IntegrationPolicy(setOf("approved"), LocalOnlyMode { false }, mapOf(IntegrationCapability.WEATHER to 60_000L)), cache = cache).also { it.register(p) }
        val request = IntegrationRequest(IntegrationCapability.WEATHER, "forecast")
        registry.execute(request); registry.execute(request)
        assertEquals(1, p.calls)
        cache.clear(); registry.execute(request)
        assertEquals(2, p.calls)
    }

    @Test fun quotaExhaustionStopsRequests() = runBlocking {
        val p = provider("approved")
        val registry = DefaultIntegrationRegistry(IntegrationPolicy(setOf("approved"), LocalOnlyMode { false }), quotaManager = InMemoryIntegrationQuotaManager(mapOf("approved" to 1))).also { it.register(p) }
        val request = IntegrationRequest(IntegrationCapability.WEATHER, "forecast", mapOf("city" to "Delhi"))
        registry.execute(request)
        val result = registry.execute(request.copy(parameters = mapOf("city" to "Mumbai")))
        assertEquals(IntegrationStatus.QUOTA_EXHAUSTED, (result as IntegrationResult.Failure).status)
    }
}
