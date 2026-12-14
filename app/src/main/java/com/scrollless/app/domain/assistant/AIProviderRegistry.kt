package com.scrollless.app.domain.assistant

interface AIProviderRegistry {
    fun register(provider: AIProvider): Boolean
    fun unregister(providerId: String): Boolean
    fun provider(providerId: String): AIProvider?
    fun providers(): List<AIProvider>
}

class DefaultAIProviderRegistry : AIProviderRegistry {
    private val providersById = linkedMapOf<String, AIProvider>()

    @Synchronized
    override fun register(provider: AIProvider): Boolean {
        if (providersById.containsKey(provider.descriptor.id)) return false
        providersById[provider.descriptor.id] = provider
        return true
    }

    @Synchronized
    override fun unregister(providerId: String): Boolean = providersById.remove(providerId) != null

    @Synchronized
    override fun provider(providerId: String): AIProvider? = providersById[providerId]

    @Synchronized
    override fun providers(): List<AIProvider> = providersById.values.toList()
}
