package com.scrollless.app.data.supabase

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.functions.Functions
import com.scrollless.app.domain.auth.AuthDeepLinkConfig
import javax.inject.Inject
import javax.inject.Singleton

interface SupabaseClientProvider {
    fun getOrNull(): SupabaseClient?
}

@Singleton
class DefaultSupabaseClientProvider @Inject constructor(private val config: SupabaseConfig) : SupabaseClientProvider {
    private val client: SupabaseClient? by lazy {
        if (!config.isConfigured) return@lazy null
        createSupabaseClient(config.url, config.publishableKey) {
            install(Auth) {
                alwaysAutoRefresh = true
                scheme = AuthDeepLinkConfig.scheme
                host = AuthDeepLinkConfig.host
            }
            install(Functions)
        }
    }

    override fun getOrNull(): SupabaseClient? = client
}
