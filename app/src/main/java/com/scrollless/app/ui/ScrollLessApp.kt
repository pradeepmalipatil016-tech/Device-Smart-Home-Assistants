package com.scrollless.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.DocumentsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.scrollless.app.domain.auth.AuthResult
import com.scrollless.app.domain.auth.AuthState
import com.scrollless.app.domain.auth.AuthDeepLinkState
import com.scrollless.app.presentation.auth.AuthViewModel
import com.scrollless.app.presentation.assistant.AssistantViewModel
import com.scrollless.app.presentation.personalization.PersonalizationViewModel
import com.scrollless.app.presentation.featuregap.FeatureGapViewModel
import com.scrollless.app.domain.personalization.PersonalizationKey
import com.scrollless.app.domain.featuregap.FeatureGap
import java.text.DateFormat
import java.util.Date
import com.scrollless.app.domain.assistant.AssistantInput
import com.scrollless.app.voice.AndroidSpeechRecognizerClient
import com.scrollless.app.voice.AndroidSpeechSynthesizer
import com.scrollless.app.voice.AndroidVoiceSessionTimer
import com.scrollless.app.voice.VoiceInteractionController
import com.scrollless.app.voice.VoiceState

private enum class Destination(val label: String, val glyph: String) {
    HOME("Home", "⌂"), ASSISTANT("Assistant", "✦"), DISCOVER("Discover", "◇"), WELLBEING("Wellbeing", "◌"), SETTINGS("Settings", "⚙")
}

private enum class AuthScreen {
    LOGIN,
    FORGOT_PASSWORD,
    RESET_PASSWORD
}

@Composable
fun ScrollLessApp(
    authDeepLinkState: AuthDeepLinkState = AuthDeepLinkState.Idle,
    darkTheme: Boolean = true,
    onThemeChange: (Boolean) -> Unit = {}
) {
    var destination by remember { mutableStateOf(Destination.HOME) }
    var authScreen by remember { mutableStateOf(AuthScreen.LOGIN) }
    val authViewModel: AuthViewModel = hiltViewModel()
    val personalizationViewModel: PersonalizationViewModel = hiltViewModel()
    val featureGapViewModel: FeatureGapViewModel = hiltViewModel()
    val authState by authViewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(authDeepLinkState) {
        when (authDeepLinkState) {
            AuthDeepLinkState.Idle -> Unit
            AuthDeepLinkState.Success -> {
                destination = Destination.HOME
                snackbarHostState.showSnackbar("Email confirmed. You are signed in.")
            }
            AuthDeepLinkState.RecoveryReady -> {
                destination = Destination.SETTINGS
                authScreen = AuthScreen.RESET_PASSWORD
                snackbarHostState.showSnackbar("Reset link accepted. Choose a new password.")
            }
            is AuthDeepLinkState.Error -> snackbarHostState.showSnackbar(authDeepLinkState.message)
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { BottomNavigation(destination, onSelect = { destination = it }) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when (destination) {
            Destination.HOME -> HomeScreen(Modifier.padding(padding), onAsk = { destination = Destination.ASSISTANT })
            Destination.ASSISTANT -> AssistantScreen(Modifier.padding(padding))
            Destination.SETTINGS -> SettingsScreen(
                Modifier.padding(padding), authState, authViewModel, authScreen,
                personalizationViewModel, featureGapViewModel, darkTheme, onThemeChange
            ) { authScreen = it }
            else -> PlaceholderScreen(destination, Modifier.padding(padding))
        }
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier,
    state: AuthState,
    viewModel: AuthViewModel,
    authScreen: AuthScreen,
    personalizationViewModel: PersonalizationViewModel,
    featureGapViewModel: FeatureGapViewModel,
    darkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit,
    onAuthScreenChange: (AuthScreen) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var isRegistering by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AppearanceSection(darkTheme, onThemeChange)
        Text("Account", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        when {
            authScreen == AuthScreen.FORGOT_PASSWORD -> {
                Text("Reset your password", style = MaterialTheme.typography.headlineSmall)
                Text("Enter your email and we will send a reset link. For privacy, the same message is shown whether or not an account exists.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextField(email, { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true)
                Button(onClick = {
                    if (!isValidEmail(email)) {
                        message = "Enter a valid email address."
                    } else {
                        message = "Sending reset link…"
                        viewModel.requestPasswordReset(email) { result ->
                            message = when (result) {
                                AuthResult.Success -> "If an account exists for that email, a password reset link has been sent."
                                is AuthResult.Failure -> result.message
                            }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Send Reset Link") }
                OutlinedButton(onClick = { message = null; onAuthScreenChange(AuthScreen.LOGIN) }, modifier = Modifier.fillMaxWidth()) { Text("Back to Sign in") }
            }
            authScreen == AuthScreen.RESET_PASSWORD -> {
                Text("Choose a new password", style = MaterialTheme.typography.headlineSmall)
                Text("Use at least 8 characters, then confirm the same password.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("New Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                TextField(confirmPassword, { confirmPassword = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Confirm Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Button(onClick = {
                    message = when {
                        password.length < 8 -> "Password must be at least 8 characters."
                        password != confirmPassword -> "Passwords do not match."
                        else -> {
                            viewModel.updatePassword(password) { result ->
                                when (result) {
                                    AuthResult.Success -> {
                                        message = "Password updated. You can now sign in with your new password."
                                        onAuthScreenChange(AuthScreen.LOGIN)
                                        viewModel.logout()
                                    }
                                    is AuthResult.Failure -> message = result.message
                                }
                            }
                            "Updating password…"
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Save New Password") }
                if (message != null) Text(message!!, color = if (message!!.contains("updated", true) || message!!.contains("Updating", true)) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
            }
            state is AuthState.SignedIn -> {
                Text("Signed in", color = MaterialTheme.colorScheme.secondary)
                Text("Your local data remains available offline.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { viewModel.logout { result -> message = result.messageOrNull() ?: "Signed out." } }) { Text("Sign out") }
            }
            state == AuthState.Loading -> Text("Restoring session…", color = MaterialTheme.colorScheme.secondary)
            else -> {
                Text(if (isRegistering) "Create an account to enable optional cloud sync." else "Sign in to enable optional cloud sync.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextField(email, { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true)
                TextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Button(onClick = {
                    val action: ((AuthResult) -> Unit) -> Unit = if (isRegistering) ({ callback -> viewModel.register(email, password, callback) }) else ({ callback -> viewModel.login(email, password, callback) })
                    action { result -> message = result.messageOrNull() ?: "Request completed." }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (isRegistering) "Register" else "Sign in") }
                if (!isRegistering) {
                    Text(
                        "Forgot Password?",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { message = null; onAuthScreenChange(AuthScreen.FORGOT_PASSWORD) }
                    )
                }
                OutlinedButton(onClick = { isRegistering = !isRegistering; message = null }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isRegistering) "Already have an account? Sign in" else "Need an account? Register")
                }
                if (state is AuthState.Error) Text(state.message, color = MaterialTheme.colorScheme.error)
            }
        }
        message?.let { Text(it, color = if (it.contains("could not", ignoreCase = true) || it.contains("blocks", ignoreCase = true)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary) }
        PersonalizationSection(personalizationViewModel)
        FeatureRequestsSection(featureGapViewModel)
    }
}

@Composable
private fun AppearanceSection(darkTheme: Boolean, onThemeChange: (Boolean) -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Appearance", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Choose Light or Dark theme.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (darkTheme) {
                OutlinedButton(onClick = { onThemeChange(false) }, modifier = Modifier.weight(1f)) { Text("Light") }
                Button(onClick = { onThemeChange(true) }, modifier = Modifier.weight(1f)) { Text("Dark") }
            } else {
                Button(onClick = { onThemeChange(false) }, modifier = Modifier.weight(1f)) { Text("Light") }
                OutlinedButton(onClick = { onThemeChange(true) }, modifier = Modifier.weight(1f)) { Text("Dark") }
            }
        }
    }
}

@Composable
private fun PersonalizationSection(viewModel: PersonalizationViewModel) {
    val state by viewModel.state.collectAsState()
    var location by remember(state.preferences) { mutableStateOf(state.preferences.firstOrNull { it.key == PersonalizationKey.WEATHER_LOCATION }?.value.orEmpty()) }
    var currency by remember(state.preferences) { mutableStateOf(state.preferences.firstOrNull { it.key == PersonalizationKey.CURRENCY }?.value.orEmpty()) }
    var language by remember(state.preferences) { mutableStateOf(state.preferences.firstOrNull { it.key == PersonalizationKey.LANGUAGE }?.value.orEmpty()) }
    var responseStyle by remember(state.preferences) { mutableStateOf(state.preferences.firstOrNull { it.key == PersonalizationKey.RESPONSE_STYLE }?.value.orEmpty()) }
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Personalization", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Learned preferences stay on this device and can be cleared independently.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.enabled) "Personalization enabled" else "Personalization disabled")
            Switch(checked = state.enabled, onCheckedChange = viewModel::setEnabled)
        }
        if (state.enabled) {
            PreferenceEditor("Weather location", location, { location = it }, { viewModel.save(PersonalizationKey.WEATHER_LOCATION, location) }, { viewModel.delete(PersonalizationKey.WEATHER_LOCATION); location = "" })
            PreferenceEditor("Preferred currency", currency, { currency = it }, { viewModel.save(PersonalizationKey.CURRENCY, currency.uppercase()) }, { viewModel.delete(PersonalizationKey.CURRENCY); currency = "" })
            PreferenceEditor("Response language", language, { language = it }, { viewModel.save(PersonalizationKey.LANGUAGE, language) }, { viewModel.delete(PersonalizationKey.LANGUAGE); language = "" })
            PreferenceEditor("Response style", responseStyle, { responseStyle = it }, { viewModel.save(PersonalizationKey.RESPONSE_STYLE, responseStyle) }, { viewModel.delete(PersonalizationKey.RESPONSE_STYLE); responseStyle = "" })
            OutlinedButton(onClick = viewModel::clearAll, modifier = Modifier.fillMaxWidth()) { Text("Clear learned personalization") }
        }
    }
}

@Composable
private fun PreferenceEditor(label: String, value: String, onValueChange: (String) -> Unit, onSave: () -> Unit, onDelete: () -> Unit) {
    TextField(value, onValueChange, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onSave, enabled = value.isNotBlank()) { Text("Save") }
        OutlinedButton(onClick = onDelete, enabled = value.isNotBlank()) { Text("Delete") }
    }
}

@Composable
private fun FeatureRequestsSection(viewModel: FeatureGapViewModel) {
    val state by viewModel.state.collectAsState()
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Feature Requests", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("Lessly keeps these requests on this device. No conversation transcript is stored here or sent automatically.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        if (state.featureGaps.isEmpty()) {
            Text("No automatically detected requests yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            state.featureGaps.forEach { gap -> FeatureGapCard(gap, viewModel) }
            OutlinedButton(onClick = viewModel::clear, modifier = Modifier.fillMaxWidth()) { Text("Clear all feedback") }
        }
    }
}

@Composable
private fun FeatureGapCard(gap: FeatureGap, viewModel: FeatureGapViewModel) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(gap.featureName, fontWeight = FontWeight.SemiBold)
        Text("${gap.category.label} · ${gap.requestCount} request${if (gap.requestCount == 1) "" else "s"}", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp)
        Text("Status: ${gap.status.name.replace('_', ' ')}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Text("First requested: ${formatFeatureGapDate(gap.firstRequestedAtEpochMs)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Text("Last requested: ${formatFeatureGapDate(gap.lastRequestedAtEpochMs)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        if (gap.userMarkedUnwanted) Text("Marked as not useful", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.markUnwanted(gap.id) }, enabled = !gap.userMarkedUnwanted) { Text("Not useful") }
            OutlinedButton(onClick = { viewModel.delete(gap.id) }) { Text("Delete") }
        }
    }
}

private fun formatFeatureGapDate(epochMs: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))

private fun isValidEmail(email: String): Boolean = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email.trim())

private fun AuthResult.messageOrNull(): String? = when (this) {
    AuthResult.Success -> "Success"
    is AuthResult.Failure -> message
}

@Composable private fun HomeScreen(modifier: Modifier, onAsk: () -> Unit) = Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
) {
    Orb(Modifier.size(174.dp).clickable(onClick = onAsk))
    Spacer(Modifier.height(30.dp))
    Text("Good evening", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    Text("Your AI. Your Phone. Your Control.", color = MaterialTheme.colorScheme.secondary)
    Spacer(Modifier.height(36.dp))
    GlassCard(Modifier.fillMaxWidth().clickable(onClick = onAsk)) {
        Text("Ask Lessly", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
        Text("Try “start a focus session”", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}

@Composable private fun AssistantScreen(modifier: Modifier, viewModel: AssistantViewModel = hiltViewModel()) {
    var prompt by remember { mutableStateOf("") }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var continuousConversation by remember { mutableStateOf(true) }
    var inactivityTimeoutMinutes by remember { mutableStateOf("15") }
    val state by viewModel.state.collectAsState()
    val assistantScrollState = rememberScrollState()
    var followLatestMessage by remember { mutableStateOf(true) }
    LaunchedEffect(assistantScrollState.value, assistantScrollState.maxValue) {
        followLatestMessage = assistantScrollState.maxValue - assistantScrollState.value <= 64
    }
    LaunchedEffect(state.messages.size) {
        if (followLatestMessage) {
            androidx.compose.runtime.withFrameNanos { }
            assistantScrollState.animateScrollTo(assistantScrollState.maxValue)
        }
    }
    val context = LocalContext.current
    val voiceController = remember(context, viewModel) {
        VoiceInteractionController(
            AndroidSpeechRecognizerClient(context),
            AndroidSpeechSynthesizer(context),
            sessionTimer = AndroidVoiceSessionTimer(),
            microphoneAvailable = { ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED },
            canContinueAfterResponse = {
                val latest = viewModel.state.value
                latest.pendingAction == null && !latest.requestContactsPermission && !latest.requestFileTree && latest.requestMediaPermission == null
            }
        )
    }
    val voiceState by voiceController.state.collectAsState()
    val voiceError by voiceController.errorMessage.collectAsState()
    val partialText by voiceController.partialText.collectAsState()
    val startVoice = {
        val submit = { text: String, onResponse: (String) -> Unit -> viewModel.send(text, AssistantInput.Source.VOICE, onResponse) }
        val timeoutMs = (inactivityTimeoutMinutes.toLongOrNull()?.coerceIn(1L, 60L) ?: 15L) * 60_000L
        if (continuousConversation) voiceController.startConversation(submit, timeoutMs) else voiceController.start(submit)
    }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoice()
        else {
            permissionMessage = "Microphone access is needed to turn your spoken request into text. Typed commands remain available."
            voiceController.showError("Microphone permission was denied.")
        }
    }
    DisposableEffect(voiceController) { onDispose { voiceController.release() } }
    val contactsPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.onContactsPermissionResult(granted)
    }
    val fileTreeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        viewModel.onFileTreeResult(uri)
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.onMediaPermissionResult(granted)
    }
    LaunchedEffect(state.requestContactsPermission) {
        if (state.requestContactsPermission) contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
    }
    LaunchedEffect(state.requestFileTree) {
        if (state.requestFileTree) {
            fileTreeLauncher.launch(DocumentsContract.buildRootUri("com.android.providers.downloads.documents", "downloads"))
        }
    }
    LaunchedEffect(state.requestMediaPermission) {
        state.requestMediaPermission?.let(mediaPermissionLauncher::launch)
    }
    Column(modifier.fillMaxSize().verticalScroll(assistantScrollState).padding(24.dp)) {
        Text("Assistant", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("Local-first assistance", color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Orb(Modifier.size(112.dp).clickable {
                when (voiceState) {
                    VoiceState.SPEAKING -> voiceController.interruptAndListen()
                    VoiceState.LISTENING, VoiceState.THINKING, VoiceState.WAITING_FOR_USER -> voiceController.stop()
                    VoiceState.IDLE, VoiceState.SUCCESS, VoiceState.ERROR -> {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startVoice()
                        else {
                            permissionMessage = "Microphone access is needed for a voice conversation. Lessly does not record or upload audio."
                            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }
            })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Continuous conversation")
            Switch(checked = continuousConversation, onCheckedChange = { continuousConversation = it }, enabled = voiceState == VoiceState.IDLE || voiceState == VoiceState.SUCCESS || voiceState == VoiceState.ERROR)
        }
        if (continuousConversation) {
            TextField(
                value = inactivityTimeoutMinutes,
                onValueChange = { value -> inactivityTimeoutMinutes = value.filter(Char::isDigit).take(2) },
                label = { Text("Inactivity timeout (minutes, 1–60)") },
                singleLine = true,
                enabled = voiceState == VoiceState.IDLE || voiceState == VoiceState.SUCCESS || voiceState == VoiceState.ERROR,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            when (voiceState) {
                VoiceState.IDLE -> "Tap the orb to start"
                VoiceState.LISTENING -> "Listening… tap to stop"
                VoiceState.THINKING -> "Thinking… tap to cancel voice"
                VoiceState.SPEAKING -> "Speaking… tap to stop"
                VoiceState.WAITING_FOR_USER -> "Waiting for your next request"
                VoiceState.SUCCESS -> "Done"
                VoiceState.ERROR -> voiceError ?: "Voice input failed"
            },
            color = if (voiceState == VoiceState.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)
        )
        if (voiceState == VoiceState.LISTENING || voiceState == VoiceState.THINKING || voiceState == VoiceState.SPEAKING || voiceState == VoiceState.WAITING_FOR_USER) {
            OutlinedButton(onClick = voiceController::stop, modifier = Modifier.fillMaxWidth()) { Text("Stop conversation") }
        }
        if (voiceState == VoiceState.SPEAKING) {
            OutlinedButton(onClick = voiceController::interruptAndListen, modifier = Modifier.fillMaxWidth()) {
                Text("Interrupt and listen")
            }
        }
        if (voiceState == VoiceState.ERROR) {
            OutlinedButton(onClick = voiceController::retry, modifier = Modifier.fillMaxWidth()) { Text("Retry voice") }
        }
        if (partialText.isNotBlank() && voiceState == VoiceState.LISTENING) {
            Text("Recognizing: $partialText", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        permissionMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.messages.isEmpty()) {
                GlassCard(Modifier.fillMaxWidth()) { Text("Ready when you are", color = MaterialTheme.colorScheme.onSurface) }
            } else {
                state.messages.forEach { message ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(if (message.fromUser) "You" else "Lessly", color = MaterialTheme.colorScheme.secondary, fontSize = 12.sp)
                        Text(message.text, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        state.pendingAction?.let { pending ->
            GlassCard(Modifier.fillMaxWidth()) {
                if (state.requestContactsPermission) {
                    Text("Contacts permission is required to continue.", color = MaterialTheme.colorScheme.secondary)
                } else if (state.requestFileTree) {
                    Text("Choose a folder to grant read-only access. Lessly will not modify or upload files.", color = MaterialTheme.colorScheme.secondary)
                } else if (state.requestMediaPermission != null) {
                    Text("Media permission is required to search this category. Only files exposed by Android will be searched.", color = MaterialTheme.colorScheme.secondary)
                } else if (pending.contactOptions.isNotEmpty()) {
                    Text("Select the contact to message:", color = MaterialTheme.colorScheme.secondary)
                    pending.contactOptions.forEach { option ->
                        Button(onClick = { viewModel.confirmPending(option.phoneNumber) }, modifier = Modifier.fillMaxWidth()) {
                            Text(option.label)
                        }
                    }
                } else if (pending.requiresFileSelection && pending.fileOptions.isNotEmpty()) {
                    Text("Select a file:", color = MaterialTheme.colorScheme.secondary)
                    pending.fileOptions.forEach { option ->
                        Button(onClick = { viewModel.selectFile(option.uri) }, modifier = Modifier.fillMaxWidth()) {
                            Text(option.label)
                        }
                    }
                } else if (pending.fileOptions.isNotEmpty()) {
                    Text("Confirm opening file", color = MaterialTheme.colorScheme.secondary)
                    Text("File: ${pending.fileOptions.first().label}")
                    Button(onClick = { viewModel.confirmPending(pending.fileOptions.first().uri) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Open file")
                    }
                } else {
                    Text("Confirm action", color = MaterialTheme.colorScheme.secondary)
                    Text("Recipient: ${pending.recipient}")
                    Text("Platform: ${pending.platform}")
                    Text("Message: ${pending.message.ifBlank { "Open chat" }}")
                    Button(onClick = { viewModel.confirmPending() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Open and prepare message")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(16.dp))
        TextField(prompt, { prompt = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Ask anything") }, singleLine = true,
            colors = TextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant))
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { viewModel.send(prompt); prompt = "" },
            enabled = prompt.isNotBlank() && !state.isProcessing,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (state.isProcessing) "Working…" else "Send") }
    }
}

@Composable private fun PlaceholderScreen(destination: Destination, modifier: Modifier) = Column(
    modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
) { Text(destination.label, style = MaterialTheme.typography.headlineLarge); Spacer(Modifier.height(8.dp)); Text("Available in a future milestone.", color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable private fun BottomNavigation(selected: Destination, onSelect: (Destination) -> Unit) = NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
    Destination.entries.forEach { destination ->
        NavigationBarItem(selected = destination == selected, onClick = { onSelect(destination) }, icon = { Text(destination.glyph, fontSize = 20.sp) }, label = { Text(destination.label) }, colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.secondaryContainer))
    }
}

@Composable private fun Orb(modifier: Modifier = Modifier) = Box(modifier.clip(CircleShape).background(Brush.radialGradient(listOf(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer))))
@Composable private fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
