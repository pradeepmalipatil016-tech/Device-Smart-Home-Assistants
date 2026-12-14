package com.scrollless.app.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.scrollless.app.core.privacy.LocalOnlyMode
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING, WAITING_FOR_USER, SUCCESS, ERROR }

sealed interface SpeechStartResult {
    data object Started : SpeechStartResult
    data class Failed(val message: String) : SpeechStartResult
}

interface SpeechRecognizerClient {
    val isAvailable: Boolean
    val isOnDevice: Boolean
    fun start(locale: Locale, listener: SpeechRecognizerListener): SpeechStartResult
    fun stop()
    fun cancel()
    fun destroy()
}

interface SpeechRecognizerListener {
    fun onPartial(text: String)
    fun onFinal(text: String)
    fun onError(message: String)
    /** A vendor/network issue that is safe to retry without ending a user session. */
    fun onRecoverableError(message: String) = onError(message)
}

interface SpeechSynthesizer {
    val isReady: Boolean
    fun speak(text: String, onDone: () -> Unit = {}, onError: () -> Unit = {}): Boolean
    fun stop()
    fun shutdown()
}

interface VoiceSessionTimer {
    interface Cancellable { fun cancel() }
    fun schedule(delayMs: Long, task: () -> Unit): Cancellable
}

class AndroidVoiceSessionTimer : VoiceSessionTimer {
    private val handler = Handler(Looper.getMainLooper())
    override fun schedule(delayMs: Long, task: () -> Unit): VoiceSessionTimer.Cancellable {
        val runnable = Runnable(task)
        handler.postDelayed(runnable, delayMs)
        return object : VoiceSessionTimer.Cancellable { override fun cancel() { handler.removeCallbacks(runnable) } }
    }
}

private object NoOpVoiceSessionTimer : VoiceSessionTimer {
    override fun schedule(delayMs: Long, task: () -> Unit): VoiceSessionTimer.Cancellable = object : VoiceSessionTimer.Cancellable { override fun cancel() = Unit }
}

class VoiceInteractionController(
    private val recognizer: SpeechRecognizerClient,
    private val synthesizer: SpeechSynthesizer,
    private val localOnlyMode: LocalOnlyMode = LocalOnlyMode { false },
    private val recognitionLocale: () -> Locale = { Locale.getDefault() },
    private val sessionTimer: VoiceSessionTimer = NoOpVoiceSessionTimer,
    private val microphoneAvailable: () -> Boolean = { true },
    private val canContinueAfterResponse: () -> Boolean = { true },
    private val maxTransientRetries: Int = 2,
    private val retryDelayMs: Long = 300L
) {
    private val _state = MutableStateFlow(VoiceState.IDLE)
    val state: StateFlow<VoiceState> = _state.asStateFlow()
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()
    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()
    private var session = 0L
    private var continuousSessionToken = 0L
    private var lastFinal: String? = null
    private var activeContinuousSession = false
    private var sessionTimeout: VoiceSessionTimer.Cancellable? = null
    private var retryTask: VoiceSessionTimer.Cancellable? = null
    private var transientRetries = 0
    private var currentHandler: ((String, (String) -> Unit) -> Boolean)? = null

    companion object {
        const val DEFAULT_INACTIVITY_TIMEOUT_MS = 15 * 60_000L
    }

    fun start(onRecognized: (String, (String) -> Unit) -> Boolean) {
        begin(onRecognized, continuous = false, DEFAULT_INACTIVITY_TIMEOUT_MS)
    }

    fun startConversation(onRecognized: (String, (String) -> Unit) -> Boolean, inactivityTimeoutMs: Long = DEFAULT_INACTIVITY_TIMEOUT_MS) {
        begin(onRecognized, continuous = true, inactivityTimeoutMs)
    }

    private fun begin(onRecognized: (String, (String) -> Unit) -> Boolean, continuous: Boolean, inactivityTimeoutMs: Long) {
        if (_state.value == VoiceState.LISTENING || _state.value == VoiceState.THINKING || _state.value == VoiceState.SPEAKING || _state.value == VoiceState.WAITING_FOR_USER) return
        currentHandler = onRecognized
        activeContinuousSession = continuous
        retryTask?.cancel()
        retryTask = null
        transientRetries = 0
        if (!continuous) {
            continuousSessionToken++
            sessionTimeout?.cancel()
            sessionTimeout = null
        }
        if (continuous) {
            sessionTimeout?.cancel()
            val conversationToken = ++continuousSessionToken
            sessionTimeout = sessionTimer.schedule(inactivityTimeoutMs.coerceAtLeast(1L)) { expire(conversationToken) }
        }
        startListening(onRecognized, resetRetries = true)
    }

    private fun startListening(onRecognized: (String, (String) -> Unit) -> Boolean, resetRetries: Boolean) {
        if (!microphoneAvailable()) return error("Microphone permission is no longer available.")
        if (!recognizer.isAvailable) return error("Speech recognition is unavailable on this device.")
        if (localOnlyMode.isEnabled() && !recognizer.isOnDevice) {
            return error("Local-only Mode needs on-device speech recognition. You can continue with typed commands.")
        }
        val token = ++session
        if (resetRetries) transientRetries = 0
        lastFinal = null
        _errorMessage.value = null
        _partialText.value = ""
        _state.value = VoiceState.LISTENING
        when (val result = recognizer.start(recognitionLocale(), object : SpeechRecognizerListener {
            override fun onPartial(text: String) { if (token == session) _partialText.value = text }
            override fun onFinal(text: String) {
                if (token != session || _state.value != VoiceState.LISTENING) return
                val finalText = text.trim()
                if (finalText.isEmpty()) {
                    if (activeContinuousSession) recoverableError(token, "No speech was detected. Trying again.")
                    else error("No speech was detected. Try again.")
                    return
                }
                if (finalText == lastFinal) return
                lastFinal = finalText
                _partialText.value = finalText
                recognizer.stop()
                if (isStopCommand(finalText)) {
                    stop()
                    return
                }
                _state.value = VoiceState.THINKING
                if (!onRecognized(finalText) { response -> onAssistantResponse(token, response) }) {
                    error("The assistant is busy. Please try again.")
                }
            }
            override fun onError(message: String) {
                if (token == session && _state.value == VoiceState.LISTENING) error(message)
            }
            override fun onRecoverableError(message: String) {
                if (token == session && _state.value == VoiceState.LISTENING) recoverableError(token, message)
            }
        })) {
            is SpeechStartResult.Started -> Unit
            is SpeechStartResult.Failed -> error(result.message)
        }
    }

    fun stop() {
        session++
        continuousSessionToken++
        activeContinuousSession = false
        sessionTimeout?.cancel()
        sessionTimeout = null
        retryTask?.cancel()
        retryTask = null
        currentHandler = null
        recognizer.cancel()
        synthesizer.stop()
        _state.value = VoiceState.IDLE
        _partialText.value = ""
    }

    fun showError(message: String) = error(message)

    /** Retries the current voice turn after a recoverable or manually dismissed error. */
    fun retry() {
        if (_state.value != VoiceState.ERROR) return
        val handler = currentHandler ?: return
        retryTask?.cancel()
        retryTask = null
        transientRetries = 0
        startListening(handler, resetRetries = true)
    }

    /** Safe, user-initiated barge-in. TTS is stopped before the mic is opened. */
    fun interruptAndListen() {
        if (_state.value != VoiceState.SPEAKING || !activeContinuousSession) return
        synthesizer.stop()
        retryTask?.cancel()
        retryTask = null
        currentHandler?.let { startListening(it, resetRetries = true) }
    }

    fun onAssistantResponse(token: Long = session, response: String) {
        if (token != session || response.isBlank()) return
        if (!synthesizer.isReady) {
            finishResponse(token)
            return
        }
        _state.value = VoiceState.SPEAKING
        val started = synthesizer.speak(response, {
            if (token == session) finishResponse(token)
        }, { if (token == session) error("Text-to-speech is unavailable.") })
        if (!started && _state.value == VoiceState.SPEAKING) finishResponse(token)
    }

    private fun finishResponse(token: Long) {
        if (token != session) return
        if (!activeContinuousSession) {
            _state.value = VoiceState.SUCCESS
            return
        }
        if (!canContinueAfterResponse()) {
            _state.value = VoiceState.WAITING_FOR_USER
            return
        }
        _state.value = VoiceState.WAITING_FOR_USER
        currentHandler?.let { startListening(it, resetRetries = true) }
    }

    private fun recoverableError(token: Long, message: String) {
        if (token != session || _state.value != VoiceState.LISTENING) return
        recognizer.cancel()
        retryTask?.cancel()
        retryTask = null
        if (transientRetries >= maxTransientRetries) {
            _errorMessage.value = "$message Please tap Retry to try voice input again."
            _state.value = VoiceState.ERROR
            return
        }
        transientRetries++
        _errorMessage.value = "$message Retrying (${transientRetries}/$maxTransientRetries)…"
        retryTask = sessionTimer.schedule(retryDelayMs) {
            retryTask = null
            if (token == session && _state.value == VoiceState.LISTENING) {
                currentHandler?.let { startListening(it, resetRetries = false) }
            }
        }
    }

    private fun expire(token: Long) {
        if (token != continuousSessionToken || !activeContinuousSession) return
        activeContinuousSession = false
        sessionTimeout = null
        retryTask?.cancel()
        retryTask = null
        recognizer.cancel()
        _errorMessage.value = "Voice conversation ended after inactivity."
        _state.value = VoiceState.SUCCESS
    }

    private fun isStopCommand(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT).trim().replace(Regex("\\s+"), " ")
        return normalized in setOf("stop conversation", "end conversation", "stop listening", "cancel voice", "goodbye")
    }

    fun release() {
        session++
        continuousSessionToken++
        activeContinuousSession = false
        sessionTimeout?.cancel()
        sessionTimeout = null
        retryTask?.cancel()
        retryTask = null
        currentHandler = null
        recognizer.cancel()
        recognizer.destroy()
        synthesizer.stop()
        synthesizer.shutdown()
        _state.value = VoiceState.IDLE
        _partialText.value = ""
    }

    private fun error(message: String) {
        continuousSessionToken++
        activeContinuousSession = false
        sessionTimeout?.cancel()
        sessionTimeout = null
        retryTask?.cancel()
        retryTask = null
        recognizer.cancel()
        synthesizer.stop()
        _errorMessage.value = message
        _state.value = VoiceState.ERROR
    }
}

class AndroidSpeechRecognizerClient(context: Context) : SpeechRecognizerClient {
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    override val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(appContext)
    override val isOnDevice: Boolean get() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)

    override fun start(locale: Locale, listener: SpeechRecognizerListener): SpeechStartResult {
        if (!isAvailable) return SpeechStartResult.Failed("Speech recognition is unavailable on this device.")
        return try {
            recognizer?.destroy()
            recognizer = if (isOnDevice && Build.VERSION.SDK_INT >= 31) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else SpeechRecognizer.createSpeechRecognizer(appContext)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onResults(results: Bundle?) {
                    listener.onFinal(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    listener.onPartial(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onError(error: Int) {
                    val (message, recoverable) = errorMessage(error)
                    if (recoverable) listener.onRecoverableError(message) else listener.onError(message)
                }
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            }
            recognizer?.startListening(intent)
            SpeechStartResult.Started
        } catch (_: Exception) {
            SpeechStartResult.Failed("Speech recognition could not be started.")
        }
    }

    override fun stop() { recognizer?.stopListening() }
    override fun cancel() { recognizer?.cancel() }
    override fun destroy() { recognizer?.destroy(); recognizer = null }

    private fun errorMessage(error: Int): Pair<String, Boolean> = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech was detected. Try again." to true
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition needs a network connection on this device." to true
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_SERVER -> "The speech service is temporarily busy. Try again." to true
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission was denied. You can continue with typed commands." to false
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition was cancelled." to false
        else -> "Speech recognition failed. Please try again." to false
    }
}

class AndroidSpeechSynthesizer(context: Context) : SpeechSynthesizer, TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    override var isReady: Boolean = false
        private set
    private var lastSpoken: String? = null

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val languageStatus = tts?.setLanguage(Locale.getDefault())
            isReady = languageStatus != TextToSpeech.LANG_MISSING_DATA && languageStatus != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    override fun speak(text: String, onDone: () -> Unit, onError: () -> Unit): Boolean {
        if (!isReady || text.isBlank() || text == lastSpoken) return false
        lastSpoken = text
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { if (utteranceId == "scrollless-response") onDone() }
            override fun onError(utteranceId: String?) { if (utteranceId == "scrollless-response") onError() }
        })
        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "scrollless-response") ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) {
            lastSpoken = null
            return false
        }
        return true
    }

    override fun stop() { tts?.stop() }
    override fun shutdown() { tts?.shutdown(); tts = null; isReady = false }
}
