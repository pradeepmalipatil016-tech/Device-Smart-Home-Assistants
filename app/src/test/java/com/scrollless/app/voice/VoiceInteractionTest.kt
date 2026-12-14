package com.scrollless.app.voice

import com.scrollless.app.core.privacy.LocalOnlyMode
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceInteractionTest {
    @Test fun finalRecognitionSubmitsOnceAndSpeaksFinalResponse() {
        val recognizer = FakeRecognizer()
        val tts = FakeTts()
        val controller = VoiceInteractionController(recognizer, tts)
        val submitted = mutableListOf<String>()
        controller.start { text, complete -> submitted += text; complete("The answer") ; true }

        recognizer.listener!!.onPartial("set a")
        recognizer.listener!!.onFinal("set a timer")
        recognizer.listener!!.onFinal("set a timer")

        assertEquals(listOf("set a timer"), submitted)
        assertEquals(VoiceState.SPEAKING, controller.state.value)
        assertEquals("The answer", tts.lastText)
        tts.finish()
        assertEquals(VoiceState.SUCCESS, controller.state.value)
    }

    @Test fun emptyFinalResultAndRecognitionErrorsBecomeErrorState() {
        val recognizer = FakeRecognizer()
        val controller = VoiceInteractionController(recognizer, FakeTts())
        controller.start { _, _ -> true }
        recognizer.listener!!.onFinal("  ")
        assertEquals(VoiceState.ERROR, controller.state.value)
        assertTrue(controller.errorMessage.value!!.contains("No speech"))

        controller.start { _, _ -> true }
        recognizer.listener!!.onError("network")
        assertEquals(VoiceState.ERROR, controller.state.value)
    }

    @Test fun permissionAndLocalOnlyLimitationsAreReportedWithoutStarting() {
        val unavailable = FakeRecognizer(isAvailable = false)
        val controller = VoiceInteractionController(unavailable, FakeTts())
        controller.start { _, _ -> true }
        assertEquals(VoiceState.ERROR, controller.state.value)
        assertFalse(unavailable.started)

        val networkOnly = FakeRecognizer(isOnDevice = false)
        val localController = VoiceInteractionController(networkOnly, FakeTts(), LocalOnlyMode { true })
        localController.start { _, _ -> true }
        assertEquals(VoiceState.ERROR, localController.state.value)
        assertTrue(localController.errorMessage.value!!.contains("on-device"))
    }

    @Test fun repeatedStartDoesNotOverlapAndStopCancelsLateResults() {
        val recognizer = FakeRecognizer()
        val controller = VoiceInteractionController(recognizer, FakeTts())
        var submissions = 0
        controller.start { _, _ -> submissions++; true }
        controller.start { _, _ -> submissions++; true }
        assertEquals(1, recognizer.startCount)
        controller.stop()
        recognizer.listener!!.onFinal("late command")
        assertEquals(0, submissions)
        assertEquals(VoiceState.IDLE, controller.state.value)
    }

    @Test fun unavailableTtsStillCompletesTextResponse() {
        val recognizer = FakeRecognizer()
        val controllerWithFake = VoiceInteractionController(recognizer, FakeTts(isReady = false))
        controllerWithFake.start { _, complete -> complete("Response"); true }
        recognizer.listener!!.onFinal("hello")
        controllerState(controllerWithFake)
        assertEquals(VoiceState.SUCCESS, controllerWithFake.state.value)
    }

    @Test fun continuousConversationAutomaticallyStartsNextListeningCycle() {
        val recognizer = FakeRecognizer()
        val tts = FakeTts()
        val controller = VoiceInteractionController(recognizer, tts, sessionTimer = FakeTimer())
        val submitted = mutableListOf<String>()

        controller.startConversation({ text, complete -> submitted += text; complete("Response"); true })
        recognizer.listener!!.onFinal("First question")
        assertEquals(VoiceState.SPEAKING, controller.state.value)
        tts.finish()

        assertEquals(VoiceState.LISTENING, controller.state.value)
        assertEquals(2, recognizer.startCount)
        recognizer.listener!!.onFinal("Second question")
        assertEquals(listOf("First question", "Second question"), submitted)
    }

    @Test fun stopCommandEndsSessionWithoutSendingToAssistant() {
        val recognizer = FakeRecognizer()
        val controller = VoiceInteractionController(recognizer, FakeTts(), sessionTimer = FakeTimer())
        var submissions = 0
        controller.startConversation({ _, _ -> submissions++; true })

        recognizer.listener!!.onFinal("stop conversation")

        assertEquals(0, submissions)
        assertEquals(VoiceState.IDLE, controller.state.value)
    }

    @Test fun inactivityTimeoutEndsContinuousSession() {
        val timer = FakeTimer()
        val recognizer = FakeRecognizer()
        val controller = VoiceInteractionController(recognizer, FakeTts(), sessionTimer = timer)
        controller.startConversation({ _, _ -> true }, inactivityTimeoutMs = 1_000L)

        assertEquals(1_000L, timer.delayMs)
        timer.run()

        assertEquals(VoiceState.SUCCESS, controller.state.value)
    }

    @Test fun inactivityTimeoutRemainsValidAcrossConversationTurns() {
        val timer = FakeTimer()
        val recognizer = FakeRecognizer()
        val tts = FakeTts()
        val controller = VoiceInteractionController(recognizer, tts, sessionTimer = timer)
        controller.startConversation({ _, complete -> complete("Response"); true }, inactivityTimeoutMs = 1_000L)
        recognizer.listener!!.onFinal("First question")
        tts.finish()

        timer.run()

        assertEquals(VoiceState.SUCCESS, controller.state.value)
    }

    @Test fun pendingConfirmationPreventsAutomaticNextListeningCycle() {
        val recognizer = FakeRecognizer()
        val tts = FakeTts()
        val controller = VoiceInteractionController(recognizer, tts, sessionTimer = FakeTimer(), canContinueAfterResponse = { false })
        controller.startConversation({ _, complete -> complete("Please confirm"); true })
        recognizer.listener!!.onFinal("Open the protected action")
        tts.finish()

        assertEquals(VoiceState.WAITING_FOR_USER, controller.state.value)
        assertEquals(1, recognizer.startCount)
    }

    @Test fun transientRecognitionErrorRetriesWithABoundedDelay() {
        val timer = FakeTimer()
        val recognizer = FakeRecognizer()
        val controller = VoiceInteractionController(recognizer, FakeTts(), sessionTimer = timer)
        controller.start { _, _ -> true }

        recognizer.listener!!.onRecoverableError("Speech service is temporarily busy")
        assertEquals(VoiceState.LISTENING, controller.state.value)
        assertEquals(1, recognizer.startCount)
        timer.runNext()

        assertEquals(VoiceState.LISTENING, controller.state.value)
        assertEquals(2, recognizer.startCount)
    }

    @Test fun speakingCanBeInterruptedBeforeTheNextTurn() {
        val recognizer = FakeRecognizer()
        val tts = FakeTts()
        val controller = VoiceInteractionController(recognizer, tts, sessionTimer = FakeTimer())
        controller.startConversation({ _, complete -> complete("A long answer"); true })
        recognizer.listener!!.onFinal("First question")

        controller.interruptAndListen()

        assertTrue(tts.stopCount > 0)
        assertEquals(VoiceState.LISTENING, controller.state.value)
        assertEquals(2, recognizer.startCount)
    }

    @Test fun transientRecognitionRetriesStopAtTheLimitAndManualRetryWorks() {
        val timer = FakeTimer()
        val recognizer = FakeRecognizer()
        val controller = VoiceInteractionController(recognizer, FakeTts(), sessionTimer = timer, maxTransientRetries = 2)
        controller.start { _, _ -> true }

        repeat(3) {
            recognizer.listener!!.onRecoverableError("Temporary speech failure")
            if (controller.state.value == VoiceState.LISTENING) timer.runNext()
        }

        assertEquals(VoiceState.ERROR, controller.state.value)
        assertEquals(3, recognizer.startCount)
        controller.retry()
        assertEquals(VoiceState.LISTENING, controller.state.value)
        assertEquals(4, recognizer.startCount)
    }

    @Test fun missingMicrophonePermissionIsReportedWithoutStartingRecognition() {
        val recognizer = FakeRecognizer()
        val controller = VoiceInteractionController(recognizer, FakeTts(), microphoneAvailable = { false })

        controller.start { _, _ -> true }

        assertEquals(VoiceState.ERROR, controller.state.value)
        assertEquals("Microphone permission is no longer available.", controller.errorMessage.value)
        assertEquals(0, recognizer.startCount)
    }

    private fun controllerState(controller: VoiceInteractionController) {
        // The callback runs synchronously in this fake; this keeps the test independent of Android TTS.
        assertTrue(controller.state.value == VoiceState.SUCCESS || controller.state.value == VoiceState.SPEAKING)
    }

    private class FakeRecognizer(
        override val isAvailable: Boolean = true,
        override val isOnDevice: Boolean = true
    ) : SpeechRecognizerClient {
        var listener: SpeechRecognizerListener? = null
        var started = false
        var startCount = 0
        override fun start(locale: Locale, listener: SpeechRecognizerListener): SpeechStartResult {
            this.listener = listener; started = true; startCount++; return SpeechStartResult.Started
        }
        override fun stop() = Unit
        override fun cancel() = Unit
        override fun destroy() = Unit
    }

    private class FakeTts(override val isReady: Boolean = true) : SpeechSynthesizer {
        var lastText: String? = null
        var stopCount = 0
        private var done: (() -> Unit)? = null
        override fun speak(text: String, onDone: () -> Unit, onError: () -> Unit): Boolean {
            lastText = text; done = onDone; return isReady
        }
        fun finish() { done?.invoke() }
        override fun stop() { stopCount++ }
        override fun shutdown() = Unit
    }

    private class FakeTimer : VoiceSessionTimer {
        var delayMs: Long = 0L
        private data class Pending(val task: () -> Unit)
        private val pending = mutableListOf<Pending>()
        override fun schedule(delayMs: Long, task: () -> Unit): VoiceSessionTimer.Cancellable {
            this.delayMs = delayMs
            val item = Pending(task)
            pending += item
            return object : VoiceSessionTimer.Cancellable { override fun cancel() { pending.remove(item) } }
        }
        fun run() { runNext() }
        fun runNext() {
            if (pending.isNotEmpty()) pending.removeAt(0).task()
        }
    }
}
