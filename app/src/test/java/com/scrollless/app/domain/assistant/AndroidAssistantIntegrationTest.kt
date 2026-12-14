package com.scrollless.app.domain.assistant

import com.scrollless.app.domain.android.AndroidActionResult
import com.scrollless.app.domain.android.AndroidActionStatus
import com.scrollless.app.domain.android.AndroidCommand
import com.scrollless.app.domain.android.AndroidCommandEngine
import com.scrollless.app.domain.android.DefaultAndroidCommandParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidAssistantIntegrationTest {
    @Test
    fun recognisedAndroidCommandIsHandledBeforeProviderRouting() = runBlocking {
        val assistant = DefaultScrollLessAssistant(
            router = object : AIRequestRouter {
                override suspend fun route(request: AIRequest, settings: AIProviderSettings): AIRouteDecision {
                    throw AssertionError("Cloud/local provider routing must not run for deterministic Android commands")
                }
            },
            settingsStore = AIProviderSettingsStore { AIProviderSettings() },
            context = InMemoryAIConversationContext(),
            androidCommandEngine = AndroidCommandEngine {
                AndroidActionResult(AndroidActionStatus.SUCCESS, "Battery information retrieved.", AndroidCommand.BatteryInformation)
            }
        )

        val result = assistant.process(AssistantInput("show my battery", AssistantInput.Source.TEXT))

        assertTrue(result is AssistantResult.Success)
        val response = (result as AssistantResult.Success).response
        assertEquals("android-intelligence", response.providerId)
        assertEquals(AIExecutionStatus.COMPLETED, response.status)
        assertEquals("SUCCESS", (response.content as AIResponseContent.Structured).fields["status"])
    }

    @Test
    fun splitScreenCommandDoesNotRequireAnAiProvider() = runBlocking {
        val parser = DefaultAndroidCommandParser()
        var handledCommand: AndroidCommand? = null
        val assistant = DefaultScrollLessAssistant(
            router = object : AIRequestRouter {
                override suspend fun route(request: AIRequest, settings: AIProviderSettings): AIRouteDecision {
                    throw AssertionError("Split-screen commands must be handled without an AI provider")
                }
            },
            settingsStore = AIProviderSettingsStore { AIProviderSettings() },
            context = InMemoryAIConversationContext(),
            androidCommandEngine = AndroidCommandEngine { input ->
                parser.parse(input)?.let { command ->
                    handledCommand = command
                    AndroidActionResult(AndroidActionStatus.SUCCESS, "Split-screen request handled.", command)
                }
            }
        )

        val result = assistant.process(
            AssistantInput("Lessly, put WhatsApp and Maps into split-screen mode", AssistantInput.Source.TEXT)
        )

        assertTrue(result is AssistantResult.Success)
        val response = (result as AssistantResult.Success).response
        assertEquals("android-intelligence", response.providerId)
        assertEquals(AndroidCommand.OpenSplitScreen("WhatsApp", "Maps"), handledCommand)
        assertEquals("SUCCESS", (response.content as AIResponseContent.Structured).fields["status"])
    }
}

