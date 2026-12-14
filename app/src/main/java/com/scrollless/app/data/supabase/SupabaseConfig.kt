package com.scrollless.app.data.supabase

data class SupabaseConfig(val url: String, val publishableKey: String) {
    fun validate(): String? = when {
        url.isBlank() -> "SUPABASE_URL is missing. Add it to local.properties."
        !url.startsWith("https://") -> "SUPABASE_URL must use HTTPS."
        publishableKey.isBlank() -> "SUPABASE_PUBLISHABLE_KEY is missing. Add it to local.properties."
        publishableKey.contains("service_role", ignoreCase = true) || publishableKey.contains("secret", ignoreCase = true) ->
            "A privileged Supabase key is not allowed in the Android app."
        else -> null
    }

    val isConfigured: Boolean get() = validate() == null
}
