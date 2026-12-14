package com.scrollless.app.di

import com.scrollless.app.BuildConfig
import com.scrollless.app.data.supabase.DefaultSupabaseClientProvider
import com.scrollless.app.data.supabase.SupabaseAuthRepository
import com.scrollless.app.data.supabase.SupabaseClientProvider
import com.scrollless.app.data.supabase.SupabaseConfig
import com.scrollless.app.domain.assistant.AuthSessionProvider
import com.scrollless.app.domain.auth.AuthRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SupabaseModule {
    @Provides @Singleton fun provideConfig() = SupabaseConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY)
    @Provides @Singleton fun provideClientProvider(config: SupabaseConfig): SupabaseClientProvider = DefaultSupabaseClientProvider(config)
    @Provides @Singleton fun provideAuthRepository(repository: SupabaseAuthRepository): AuthRepository = repository
    @Provides @Singleton fun provideAuthSessionProvider(repository: SupabaseAuthRepository): AuthSessionProvider = repository
}
