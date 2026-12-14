package com.scrollless.app.domain.android

import com.scrollless.app.data.android.DefaultAndroidCommandEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidIntelligenceTest {
    private val parser = DefaultAndroidCommandParser()

    @Test
    fun parserRecognisesOfflineInformationCommands() {
        assertEquals(AndroidCommand.BatteryInformation, parser.parse("what is my battery percentage"))
        assertEquals(AndroidCommand.BatteryInformation, parser.parse("What is my battery percentage?"))
        assertEquals(AndroidCommand.DeviceInformation, parser.parse("show device details"))
        assertEquals(AndroidCommand.InternetConnectivity, parser.parse("check internet status"))
        assertEquals(AndroidCommand.CurrentDateTime, parser.parse("what's the current time"))
    }

    @Test
    fun parserExtractsAlarmAndTimerArguments() {
        assertEquals(AndroidCommand.SetAlarm(18, 30), parser.parse("set an alarm at 6:30 pm"))
        assertEquals(AndroidCommand.CreateTimer(300), parser.parse("start a timer for 5 minutes"))
    }

    @Test
    fun parserRecognisesApplicationsAndSettings() {
        assertEquals(AndroidCommand.OpenSettings, parser.parse("launch phone settings"))
        assertEquals(AndroidCommand.OpenApplication("Maps"), parser.parse("open Maps"))
        assertEquals(AndroidCommand.OpenSystemSettings(SystemSetting.WIFI), parser.parse("open Wi-Fi settings"))
        assertEquals(AndroidCommand.Flashlight(true), parser.parse("turn on the flashlight"))
        assertEquals(AndroidCommand.OpenApplication("WhatsApp"), parser.parse("Start WhatsApp"))
    }

    @Test
    fun parserBuildsOrderedPlansForMultiActionVoiceRequests() {
        assertEquals(
            AndroidCommand.Messaging("Mom", "Hi", MessagingPlatform.WHATSAPP),
            parser.parse("Open WhatsApp and send Hi to Mom.")
        )
        assertEquals(
            AndroidCommand.MultiAction(
                listOf(AndroidCommand.OpenApplication("Maps"), AndroidCommand.OpenApplication("ChatGPT"))
            ),
            parser.parse("Open Maps app and ChatGPT at a time.")
        )
    }

    @Test
    fun parserRecognisesSplitScreenRequestsWithoutIncludingTheModeInAppNames() {
        assertEquals(
            AndroidCommand.OpenSplitScreen("WhatsApp", "Maps"),
            parser.parse("Open WhatsApp and Maps in split screen")
        )
        assertEquals(
            AndroidCommand.OpenSplitScreen("WhatsApp", "Google Maps"),
            parser.parse("Launch WhatsApp and Google Maps in split-screen mode.")
        )
    }

    @Test
    fun parserHandlesSplitScreenVoiceVariations() {
        assertEquals(
            AndroidCommand.OpenSplitScreen("WhatsApp", "Google Maps"),
            parser.parse("Lessly, put WhatsApp and Google Maps into split-screen mode")
        )
        assertEquals(
            AndroidCommand.OpenSplitScreen("WhatsApp", "Maps"),
            parser.parse("Open WhatsApp, and Maps on split screen")
        )
    }

    @Test
    fun parserRecognisesCameraPhotoRequestsAndCommonVoiceSpelling() {
        assertEquals(AndroidCommand.OpenCamera, parser.parse("Open camera and take photo"))
        assertEquals(AndroidCommand.OpenCamera, parser.parse("Open camera, then take a picture"))
        assertEquals(AndroidCommand.OpenCamera, parser.parse("take a photo"))
        assertEquals(AndroidCommand.OpenCamera, parser.parse("open camara and take photo"))
        assertEquals(AndroidCommand.OpenCamera, parser.parse("Lessly, open camera and take a photo"))
    }

    @Test
    fun unknownCommandsAreNotExecuted() = runBlocking {
        val executor = RecordingExecutor()
        val engine = DefaultAndroidCommandEngine(parser, DefaultAndroidCommandRegistry(), AlwaysAvailable(), executor)

        assertNull(engine.handle("tell me a joke"))
        assertEquals(0, executor.calls)
    }

    @Test
    fun registryReportsSupportedCommands() {
        val registry = DefaultAndroidCommandRegistry()
        assertTrue(registry.isSupported(AndroidCommand.BatteryInformation))
        assertTrue(registry.isSupported(AndroidCommand.SetAlarm(8, 0)))
        assertTrue(registry.commands().contains("flashlight"))
    }

    @Test
    fun engineReturnsUnsupportedCapabilityWithoutExecuting() = runBlocking {
        val executor = RecordingExecutor()
        val engine = DefaultAndroidCommandEngine(parser, DefaultAndroidCommandRegistry(),
            object : AndroidCapabilityProvider {
                override fun supports(command: AndroidCommand) = false
                override fun unavailableReason(command: AndroidCommand) = "Unavailable in test"
            }, executor)

        val result = engine.handle("open camera")

        assertEquals(AndroidActionStatus.UNSUPPORTED, result?.status)
        assertEquals(0, executor.calls)
    }

    @Test
    fun executorStatusIsPreserved() = runBlocking {
        val executor = RecordingExecutor(AndroidActionStatus.NEEDS_PERMISSION)
        val engine = DefaultAndroidCommandEngine(parser, DefaultAndroidCommandRegistry(), AlwaysAvailable(), executor)

        assertEquals(AndroidActionStatus.NEEDS_PERMISSION, engine.handle("turn on flashlight")?.status)
    }

    @Test
    fun multiActionPlanStaysOnTheCentralExecutionPath() = runBlocking {
        val executor = RecordingExecutor()
        val engine = DefaultAndroidCommandEngine(parser, DefaultAndroidCommandRegistry(), AlwaysAvailable(), executor)

        val result = engine.handle("Open Maps and then open ChatGPT")

        assertEquals(AndroidActionStatus.SUCCESS, result?.status)
        assertEquals(
            AndroidCommand.MultiAction(
                listOf(AndroidCommand.OpenApplication("Maps"), AndroidCommand.OpenApplication("ChatGPT"))
            ),
            executor.commands.single()
        )
    }

    @Test
    fun splitScreenRequestStaysOnTheCentralExecutionPath() = runBlocking {
        val executor = RecordingExecutor()
        val engine = DefaultAndroidCommandEngine(parser, DefaultAndroidCommandRegistry(), AlwaysAvailable(), executor)

        val result = engine.handle("Open WhatsApp and Maps in split screen")

        val expected = AndroidCommand.OpenSplitScreen("WhatsApp", "Maps")
        assertEquals(AndroidActionStatus.SUCCESS, result?.status)
        assertEquals(expected, executor.commands.single())
        assertEquals(expected, result?.command)
    }

    private class AlwaysAvailable : AndroidCapabilityProvider {
        override fun supports(command: AndroidCommand) = true
        override fun unavailableReason(command: AndroidCommand) = null
    }

    private class RecordingExecutor(private val status: AndroidActionStatus = AndroidActionStatus.SUCCESS) : AndroidActionExecutor {
        var calls = 0
        val commands = mutableListOf<AndroidCommand>()
        override suspend fun execute(command: AndroidCommand, confirmed: Boolean): AndroidActionResult {
            calls++
            commands += command
            return AndroidActionResult(status, "test", command)
        }
    }
}
