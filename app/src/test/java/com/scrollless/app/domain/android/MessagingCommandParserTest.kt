package com.scrollless.app.domain.android

import com.scrollless.app.data.android.DefaultAndroidCommandEngine
import com.scrollless.app.data.android.ContactMatch
import com.scrollless.app.data.android.ContactResolution
import com.scrollless.app.data.android.resolveContactMatches
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessagingCommandParserTest {
    private val parser = DefaultAndroidCommandParser()

    @Test
    fun parsesWhatsAppMessageAndArguments() {
        assertEquals(
            AndroidCommand.Messaging("Mom", "Hi", MessagingPlatform.WHATSAPP),
            parser.parse("Send Hi to Mom on WhatsApp")
        )
    }

    @Test
    fun parsesSmsAndSayingSyntax() {
        assertEquals(
            AndroidCommand.Messaging("Rahul", null, MessagingPlatform.SMS),
            parser.parse("Send an SMS to Rahul")
        )
        assertEquals(
            AndroidCommand.Messaging("Dad", "I will be late", MessagingPlatform.WHATSAPP),
            parser.parse("Message Dad saying I will be late")
        )
    }

    @Test
    fun parsesOpenChatAndMissingArguments() {
        assertEquals(
            AndroidCommand.Messaging("Mom", null, MessagingPlatform.WHATSAPP, openChatOnly = true),
            parser.parse("Open WhatsApp chat with Mom")
        )
        assertEquals(
            AndroidCommand.Messaging("someone", null, MessagingPlatform.WHATSAPP),
            parser.parse("Send a message to someone")
        )
        assertNull(parser.parse("tell me a joke"))
    }

    @Test
    fun messagingRequiresConfirmationBeforeExecution() = runBlocking {
        val executor = RecordingMessagingExecutor()
        val engine = DefaultAndroidCommandEngine(
            DefaultAndroidCommandParser(),
            DefaultAndroidCommandRegistry(),
            object : AndroidCapabilityProvider {
                override fun supports(command: AndroidCommand) = true
                override fun unavailableReason(command: AndroidCommand) = null
            },
            executor
        )

        assertEquals(AndroidActionStatus.NEEDS_CONFIRMATION, engine.handle("Send Hi to Mom")?.status)
        assertEquals(AndroidActionStatus.READY_FOR_USER, engine.confirm("Send Hi to Mom", "+15551234567")?.status)
        assertEquals(2, executor.calls)
    }

    @Test
    fun contactResolutionHandlesMissingAndDuplicateNames() {
        assertEquals(ContactResolution.Missing, resolveContactMatches("Mom", emptyList()))
        val result = resolveContactMatches("mom", listOf(ContactMatch("Mom", "111"), ContactMatch("MOM", "222")))
        assertEquals(2, (result as ContactResolution.Ambiguous).contacts.size)
    }

    private class RecordingMessagingExecutor : AndroidActionExecutor, com.scrollless.app.data.android.MessagingAndroidActionExecutor {
        var calls = 0
        override suspend fun execute(command: AndroidCommand, confirmed: Boolean): AndroidActionResult = AndroidActionResult(AndroidActionStatus.FAILED, "unused", command)
        override suspend fun executeMessaging(command: AndroidCommand.Messaging, confirmed: Boolean): AndroidActionResult {
            calls++
            return AndroidActionResult(if (confirmed) AndroidActionStatus.READY_FOR_USER else AndroidActionStatus.NEEDS_CONFIRMATION, "test", command)
        }
    }
}
