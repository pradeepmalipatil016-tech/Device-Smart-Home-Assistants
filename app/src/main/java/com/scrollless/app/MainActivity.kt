package com.scrollless.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import com.scrollless.app.data.supabase.SupabaseClientProvider
import com.scrollless.app.ui.ScrollLessApp
import com.scrollless.app.core.design.ScrollLessTheme
import com.scrollless.app.domain.auth.AuthDeepLinkDeduplicator
import com.scrollless.app.domain.auth.AuthDeepLinkParser
import com.scrollless.app.domain.auth.AuthDeepLinkKind
import com.scrollless.app.domain.auth.AuthDeepLinkState
import com.scrollless.app.domain.auth.AuthDeepLinkValidation
import io.github.jan.supabase.auth.handleDeeplinks
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var clientProvider: SupabaseClientProvider

    private val deepLinkState = MutableStateFlow<AuthDeepLinkState>(AuthDeepLinkState.Idle)
    private val deepLinkDeduplicator = AuthDeepLinkDeduplicator()
    private var darkTheme by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        darkTheme = getSharedPreferences("lessly_preferences", MODE_PRIVATE)
            .getBoolean("dark_theme", true)
        enableEdgeToEdge()
        setContent {
            val callbackState by deepLinkState.collectAsState()
            val selectedDarkTheme = darkTheme
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !selectedDarkTheme
                    isAppearanceLightNavigationBars = !selectedDarkTheme
                }
            }
            ScrollLessTheme(darkTheme = selectedDarkTheme) {
                ScrollLessApp(
                    authDeepLinkState = callbackState,
                    darkTheme = selectedDarkTheme,
                    onThemeChange = { useDarkTheme ->
                        darkTheme = useDarkTheme
                        getSharedPreferences("lessly_preferences", MODE_PRIVATE)
                            .edit()
                            .putBoolean("dark_theme", useDarkTheme)
                            .apply()
                    }
                )
            }
        }
        handleAuthDeepLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthDeepLink(intent)
    }

    private fun handleAuthDeepLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.dataString ?: return
        when (val validation = AuthDeepLinkParser.validate(uri)) {
            is AuthDeepLinkValidation.Accepted -> {
                if (!deepLinkDeduplicator.shouldProcess(uri)) return
                val kind = validation.kind
                val client = clientProvider.getOrNull()
                if (client == null) {
                    deepLinkState.value = AuthDeepLinkState.Error("Confirmation could not be completed because Supabase is not configured.")
                    return
                }
                try {
                    client.handleDeeplinks(intent) {
                        deepLinkState.value = if (kind == AuthDeepLinkKind.PASSWORD_RECOVERY) {
                            AuthDeepLinkState.RecoveryReady
                        } else {
                            AuthDeepLinkState.Success
                        }
                        Unit
                    }
                } catch (_: Exception) {
                    deepLinkState.value = AuthDeepLinkState.Error("This confirmation link is invalid or expired. Please request a new one.")
                }
            }
            is AuthDeepLinkValidation.Rejected -> deepLinkState.value = AuthDeepLinkState.Error(validation.message)
        }
    }
}
