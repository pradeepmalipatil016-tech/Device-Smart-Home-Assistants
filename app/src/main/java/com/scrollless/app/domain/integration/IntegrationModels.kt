package com.scrollless.app.domain.integration

import com.scrollless.app.core.privacy.LocalOnlyMode
import kotlinx.coroutines.withTimeout

enum class IntegrationCapability { WEATHER, CURRENCY, KNOWLEDGE }

data class IntegrationRequest(
    val capability: IntegrationCapability,
    val operation: String,
    val parameters: Map<String, String> = emptyMap()
) {
    fun cacheKey(): String = capability.name + ":" + operation + ":" + parameters.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
}

enum class IntegrationStatus { SUCCESS, INVALID_REQUEST, BLOCKED_LOCAL_ONLY, PROVIDER_UNAVAILABLE, QUOTA_EXHAUSTED, NETWORK_ERROR, TIMEOUT, INVALID_RESPONSE }

sealed interface IntegrationResult {
    data class Success(val providerId: String, val text: String, val metadata: Map<String, String> = emptyMap()) : IntegrationResult
    data class Failure(val status: IntegrationStatus, val message: String, val retryable: Boolean = false, val providerId: String? = null) : IntegrationResult
}

interface IntegrationProvider {
    val id: String
    val capabilities: Set<IntegrationCapability>
    fun supports(request: IntegrationRequest): Boolean = request.capability in capabilities
    suspend fun isAvailable(): Boolean
    suspend fun execute(request: IntegrationRequest): IntegrationResult
}

interface IntegrationCache {
    fun get(key: String, nowMs: Long = System.currentTimeMillis()): IntegrationResult.Success?
    fun put(key: String, result: IntegrationResult.Success, ttlMs: Long, nowMs: Long = System.currentTimeMillis())
    fun clear()
}

class InMemoryIntegrationCache : IntegrationCache {
    private data class Entry(val result: IntegrationResult.Success, val expiresAt: Long)
    private val values = mutableMapOf<String, Entry>()
    @Synchronized override fun get(key: String, nowMs: Long): IntegrationResult.Success? {
        val entry = values[key] ?: return null
        if (entry.expiresAt <= nowMs) { values.remove(key); return null }
        return entry.result
    }
    @Synchronized override fun put(key: String, result: IntegrationResult.Success, ttlMs: Long, nowMs: Long) {
        values[key] = Entry(result, nowMs + ttlMs.coerceAtLeast(0))
    }
    @Synchronized override fun clear() = values.clear()
}

interface IntegrationQuotaManager {
    fun canRequest(providerId: String, nowMs: Long = System.currentTimeMillis()): Boolean
    fun recordRequest(providerId: String, nowMs: Long = System.currentTimeMillis())
    fun reset(providerId: String)
}

class InMemoryIntegrationQuotaManager(
    private val limits: Map<String, Int> = emptyMap(),
    private val windowMs: Long = 86_400_000L
) : IntegrationQuotaManager {
    private data class Window(var startedAt: Long, var count: Int)
    private val windows = mutableMapOf<String, Window>()
    @Synchronized override fun canRequest(providerId: String, nowMs: Long): Boolean {
        val limit = limits[providerId] ?: return true
        val window = windows[providerId] ?: return true
        if (nowMs - window.startedAt >= windowMs) { windows.remove(providerId); return true }
        return window.count < limit
    }
    @Synchronized override fun recordRequest(providerId: String, nowMs: Long) {
        val limit = limits[providerId] ?: return
        val current = windows[providerId]
        if (current == null || nowMs - current.startedAt >= windowMs) windows[providerId] = Window(nowMs, 1)
        else if (current.count < limit) current.count++
    }
    @Synchronized override fun reset(providerId: String) { windows.remove(providerId) }
}

data class IntegrationPolicy(
    val approvedProviderIds: Set<String>,
    val localOnlyMode: LocalOnlyMode,
    val cacheTtlMs: Map<IntegrationCapability, Long> = mapOf(
        IntegrationCapability.WEATHER to 15 * 60_000L,
        IntegrationCapability.CURRENCY to 60 * 60_000L,
        IntegrationCapability.KNOWLEDGE to 6 * 60 * 60_000L
    )
)

interface IntegrationRegistry {
    fun register(provider: IntegrationProvider): Boolean
    fun unregister(providerId: String): Boolean
    fun provider(providerId: String): IntegrationProvider?
    fun providers(): List<IntegrationProvider>
    suspend fun execute(request: IntegrationRequest): IntegrationResult
}

class DefaultIntegrationRegistry(
    private val policy: IntegrationPolicy,
    private val cache: IntegrationCache = InMemoryIntegrationCache(),
    private val quotaManager: IntegrationQuotaManager = InMemoryIntegrationQuotaManager(),
    private val timeoutMs: Long = 15_000L,
    private val maxAttempts: Int = 2
) : IntegrationRegistry {
    private val providersById = linkedMapOf<String, IntegrationProvider>()

    @Synchronized override fun register(provider: IntegrationProvider): Boolean {
        if (providersById.containsKey(provider.id)) return false
        providersById[provider.id] = provider
        return true
    }
    @Synchronized override fun unregister(providerId: String): Boolean = providersById.remove(providerId) != null
    @Synchronized override fun provider(providerId: String): IntegrationProvider? = providersById[providerId]
    @Synchronized override fun providers(): List<IntegrationProvider> = providersById.values.toList()

    override suspend fun execute(request: IntegrationRequest): IntegrationResult {
        if (policy.localOnlyMode.isEnabled()) return IntegrationResult.Failure(IntegrationStatus.BLOCKED_LOCAL_ONLY, "Local-only Mode blocks external integrations.")
        val provider = providers().firstOrNull { it.supports(request) }
            ?: return IntegrationResult.Failure(IntegrationStatus.PROVIDER_UNAVAILABLE, "No integration is available for ${request.capability.name.lowercase()}.")
        if (provider.id !in policy.approvedProviderIds) return IntegrationResult.Failure(IntegrationStatus.PROVIDER_UNAVAILABLE, "This integration provider is not approved.", providerId = provider.id)
        cache.get(request.cacheKey())?.let { return it }
        if (!quotaManager.canRequest(provider.id)) return IntegrationResult.Failure(IntegrationStatus.QUOTA_EXHAUSTED, "The free ${provider.id} request limit has been reached. Please try again later.", providerId = provider.id)
        if (!provider.isAvailable()) return IntegrationResult.Failure(IntegrationStatus.PROVIDER_UNAVAILABLE, "${provider.id} is unavailable.", retryable = true, providerId = provider.id)

        var last: IntegrationResult.Failure = IntegrationResult.Failure(IntegrationStatus.NETWORK_ERROR, "The integration service is temporarily unavailable.", retryable = true, providerId = provider.id)
        repeat(maxAttempts.coerceAtLeast(1)) { attempt ->
            val result = try { withTimeout(timeoutMs) { provider.execute(request) } }
            catch (_: kotlinx.coroutines.TimeoutCancellationException) { IntegrationResult.Failure(IntegrationStatus.TIMEOUT, "${provider.id} took too long to respond.", retryable = true, providerId = provider.id) }
            catch (_: Exception) { IntegrationResult.Failure(IntegrationStatus.NETWORK_ERROR, "The integration service is temporarily unavailable.", retryable = true, providerId = provider.id) }
            when (result) {
                is IntegrationResult.Success -> {
                    quotaManager.recordRequest(provider.id)
                    cache.put(request.cacheKey(), result, policy.cacheTtlMs[request.capability] ?: 0L)
                    return result
                }
                is IntegrationResult.Failure -> {
                    last = result
                    if (!result.retryable || attempt + 1 >= maxAttempts) return result
                }
            }
        }
        return last
    }
}
