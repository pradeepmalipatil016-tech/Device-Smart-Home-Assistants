package com.scrollless.app.di

import com.scrollless.app.core.privacy.LocalOnlyMode
import android.content.Context
import com.scrollless.app.data.android.DefaultAndroidActionExecutor
import com.scrollless.app.data.android.DefaultAndroidCapabilityProvider
import com.scrollless.app.data.android.DefaultAndroidCommandEngine
import com.scrollless.app.data.android.AndroidFileAccessStore
import com.scrollless.app.data.android.AndroidFileManager
import com.scrollless.app.domain.android.AndroidActionExecutor
import com.scrollless.app.domain.android.AndroidCapabilityProvider
import com.scrollless.app.domain.android.AndroidCommandEngine
import com.scrollless.app.domain.android.AndroidCommandParser
import com.scrollless.app.domain.android.AndroidCommandRegistry
import com.scrollless.app.domain.android.DefaultAndroidCommandParser
import com.scrollless.app.domain.android.DefaultAndroidCommandRegistry
import com.scrollless.app.domain.assistant.AIConversationContext
import com.scrollless.app.domain.assistant.AIDeviceCapabilities
import com.scrollless.app.domain.assistant.AIExecutionPolicy
import com.scrollless.app.domain.assistant.AIProviderRegistry
import com.scrollless.app.domain.assistant.AIProviderSettingsStore
import com.scrollless.app.domain.assistant.AIRequestRouter
import com.scrollless.app.domain.assistant.DefaultAIExecutionPolicy
import com.scrollless.app.domain.assistant.DefaultAIProviderRegistry
import com.scrollless.app.domain.assistant.DefaultAIProviderSettingsStore
import com.scrollless.app.domain.assistant.DefaultAIRequestRouter
import com.scrollless.app.domain.assistant.DefaultScrollLessAssistant
import com.scrollless.app.domain.assistant.InMemoryAIConversationContext
import com.scrollless.app.domain.assistant.ScrollLessAssistant
import com.scrollless.app.data.integration.FrankfurterProvider
import com.scrollless.app.data.integration.IntegrationHttpTransport
import com.scrollless.app.data.integration.JavaNetIntegrationHttpTransport
import com.scrollless.app.data.integration.NasaProvider
import com.scrollless.app.data.integration.OpenLibraryProvider
import com.scrollless.app.data.integration.OpenMeteoProvider
import com.scrollless.app.domain.integration.DefaultIntegrationRegistry
import com.scrollless.app.domain.integration.InMemoryIntegrationCache
import com.scrollless.app.domain.integration.InMemoryIntegrationQuotaManager
import com.scrollless.app.domain.integration.IntegrationPolicy
import com.scrollless.app.domain.integration.IntegrationRegistry
import com.scrollless.app.data.personalization.SharedPreferencesUserPreferenceRepository
import com.scrollless.app.domain.personalization.AdaptivePersonalizationEngine
import com.scrollless.app.domain.personalization.PersonalizationEngine
import com.scrollless.app.domain.personalization.UserPreferenceRepository
import com.scrollless.app.data.featuregap.SharedPreferencesFeatureGapRepository
import com.scrollless.app.domain.featuregap.DefaultFeatureGapManager
import com.scrollless.app.domain.featuregap.FeatureGapManager
import com.scrollless.app.domain.featuregap.FeatureGapRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AIEngineModule {
    @Provides
    @Singleton
    fun provideAndroidCommandParser(): AndroidCommandParser = DefaultAndroidCommandParser()

    @Provides
    @Singleton
    fun provideAndroidCommandRegistry(): AndroidCommandRegistry = DefaultAndroidCommandRegistry()

    @Provides
    @Singleton
    fun provideAndroidCapabilities(@ApplicationContext context: Context): DefaultAndroidCapabilityProvider = DefaultAndroidCapabilityProvider(context)

    @Provides
    @Singleton
    fun provideAndroidCapabilityProvider(capabilities: DefaultAndroidCapabilityProvider): AndroidCapabilityProvider = capabilities

    @Provides
    @Singleton
    fun provideAndroidFileAccessStore(@ApplicationContext context: Context): AndroidFileAccessStore = AndroidFileAccessStore(context)

    @Provides
    @Singleton
    fun provideAndroidFileManager(
        @ApplicationContext context: Context,
        accessStore: AndroidFileAccessStore
    ): AndroidFileManager = AndroidFileManager(context, accessStore)

    @Provides
    @Singleton
    fun provideAndroidActionExecutor(
        @ApplicationContext context: Context,
        capabilities: DefaultAndroidCapabilityProvider,
        fileManager: AndroidFileManager
    ): AndroidActionExecutor = DefaultAndroidActionExecutor(context, capabilities, fileManager)

    @Provides
    @Singleton
    fun provideAndroidCommandEngine(
        parser: AndroidCommandParser,
        registry: AndroidCommandRegistry,
        capabilities: AndroidCapabilityProvider,
        executor: AndroidActionExecutor
    ): AndroidCommandEngine = DefaultAndroidCommandEngine(parser, registry, capabilities, executor)

    @Provides
    @Singleton
    fun provideAIProviderRegistry(): AIProviderRegistry = DefaultAIProviderRegistry()

    @Provides
    @Singleton
    fun provideAIProviderSettingsStore(): AIProviderSettingsStore = DefaultAIProviderSettingsStore()

    @Provides
    @Singleton
    fun provideAIDeviceCapabilities(): AIDeviceCapabilities = AIDeviceCapabilities(supportsLocalModel = false)

    @Provides
    @Singleton
    fun provideAIExecutionPolicy(localOnlyMode: LocalOnlyMode): AIExecutionPolicy = DefaultAIExecutionPolicy(localOnlyMode)

    @Provides
    @Singleton
    fun provideAIRequestRouter(
        registry: AIProviderRegistry,
        policy: AIExecutionPolicy,
        capabilities: AIDeviceCapabilities
    ): AIRequestRouter = DefaultAIRequestRouter(registry, policy, capabilities)

    @Provides
    @Singleton
    fun provideAIConversationContext(): AIConversationContext = InMemoryAIConversationContext()

    @Provides
    @Singleton
    fun provideIntegrationTransport(): IntegrationHttpTransport = JavaNetIntegrationHttpTransport()

    @Provides
    @Singleton
    fun provideUserPreferenceRepository(@ApplicationContext context: Context): UserPreferenceRepository = SharedPreferencesUserPreferenceRepository(context)

    @Provides
    @Singleton
    fun providePersonalizationEngine(repository: UserPreferenceRepository): PersonalizationEngine = AdaptivePersonalizationEngine(repository)

    @Provides
    @Singleton
    fun provideFeatureGapRepository(@ApplicationContext context: Context): FeatureGapRepository = SharedPreferencesFeatureGapRepository(context)

    @Provides
    @Singleton
    fun provideFeatureGapManager(repository: FeatureGapRepository): FeatureGapManager = DefaultFeatureGapManager(repository)

    @Provides
    @Singleton
    fun provideIntegrationRegistry(localOnlyMode: LocalOnlyMode, transport: IntegrationHttpTransport): IntegrationRegistry =
        DefaultIntegrationRegistry(
            IntegrationPolicy(setOf("open-meteo", "frankfurter", "open-library"), localOnlyMode),
            InMemoryIntegrationCache(),
            InMemoryIntegrationQuotaManager(mapOf("open-meteo" to 500, "frankfurter" to 500, "open-library" to 500))
        ).also {
            it.register(OpenMeteoProvider(transport))
            it.register(FrankfurterProvider(transport))
            it.register(OpenLibraryProvider(transport))
            it.register(NasaProvider(transport))
        }

    @Provides
    @Singleton
    fun provideScrollLessAssistant(
        router: AIRequestRouter,
        settingsStore: AIProviderSettingsStore,
        context: AIConversationContext,
        androidCommandEngine: AndroidCommandEngine,
        integrationRegistry: IntegrationRegistry,
        personalizationEngine: PersonalizationEngine,
        featureGapManager: FeatureGapManager
    ): ScrollLessAssistant = DefaultScrollLessAssistant(router, settingsStore, context, androidCommandEngine, integrationRegistry, personalizationEngine = personalizationEngine, featureGapManager = featureGapManager)
}
