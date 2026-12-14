package com.scrollless.app.domain.assistant

enum class AIRoutingPreference { AUTOMATIC, LOCAL_ONLY, CLOUD_ONLY }

data class AIDeviceCapabilities(val supportsLocalModel: Boolean)

data class AIProviderSettings(
    val managedApiEnabled: Boolean = true,
    val byokEnabled: Boolean = false,
    val localModelEnabled: Boolean = false,
    val routingPreference: AIRoutingPreference = AIRoutingPreference.AUTOMATIC,
    val preferredProviderId: String? = null
)

fun interface AIProviderSettingsStore {
    fun current(): AIProviderSettings
}

class DefaultAIProviderSettingsStore : AIProviderSettingsStore {
    override fun current(): AIProviderSettings = AIProviderSettings()
}
