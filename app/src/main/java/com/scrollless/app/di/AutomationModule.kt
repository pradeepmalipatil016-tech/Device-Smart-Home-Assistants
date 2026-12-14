package com.scrollless.app.di

import com.scrollless.app.core.privacy.DefaultLocalOnlyMode
import com.scrollless.app.core.privacy.LocalOnlyMode
import com.scrollless.app.data.automation.BuildConfigAuthorizedWorkflowRegistry
import com.scrollless.app.data.automation.N8nGatewayClient
import com.scrollless.app.domain.automation.AuthorizedWorkflowRegistry
import com.scrollless.app.domain.automation.N8nWorkflowGateway
import com.scrollless.app.domain.assistant.AuthSessionProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AutomationModule {
    @Provides @Singleton fun provideLocalOnlyMode(): LocalOnlyMode = DefaultLocalOnlyMode()
    @Provides @Singleton fun provideWorkflowRegistry(): AuthorizedWorkflowRegistry = BuildConfigAuthorizedWorkflowRegistry()
    @Provides @Singleton fun provideN8nGateway(localOnlyMode: LocalOnlyMode, registry: AuthorizedWorkflowRegistry, auth: AuthSessionProvider): N8nWorkflowGateway =
        N8nGatewayClient(com.scrollless.app.BuildConfig.N8N_GATEWAY_BASE_URL, auth, registry, localOnlyMode)
}
