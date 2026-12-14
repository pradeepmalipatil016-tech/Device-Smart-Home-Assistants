package com.scrollless.app.data.automation

import com.scrollless.app.core.privacy.LocalOnlyMode
import com.scrollless.app.domain.assistant.AuthSessionProvider
import com.scrollless.app.domain.automation.AuthorizedWorkflowRegistry
import com.scrollless.app.domain.automation.N8nInvocationResult
import com.scrollless.app.domain.automation.N8nWorkflowId
import com.scrollless.app.domain.automation.N8nWorkflowRequest
import com.scrollless.app.domain.automation.WorkflowExecutionState
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class N8nGatewayClientTest {
    private val request = N8nWorkflowRequest(N8nWorkflowId.DAILY_SCHEDULE_BRIEFING.value, emptyMap(), "request-1")
    private val auth = AuthSessionProvider { "session-token" }
    private val registry = AuthorizedWorkflowRegistry { true }

    @Test fun localOnlyModeBlocksBeforeTransport() = runBlocking {
        var called = false
        val result = client(localOnlyMode = LocalOnlyMode { true }, transport = N8nGatewayTransport { _, _ -> called = true; GatewayTransportResponse(200) }).invoke(request)
        assertTrue(result is N8nInvocationResult.Failure)
        assertEquals(WorkflowExecutionState.BLOCKED, (result as N8nInvocationResult.Failure).status.state)
        assertTrue(!called)
    }

    @Test fun missingAuthenticationBlocksBeforeTransport() = runBlocking {
        val result = client(auth = AuthSessionProvider { null }, transport = N8nGatewayTransport { _, _ -> error("must not call") }).invoke(request)
        assertEquals(WorkflowExecutionState.BLOCKED, (result as N8nInvocationResult.Failure).status.state)
    }

    @Test fun successfulResponseIsStructured() = runBlocking {
        val result = client(transport = N8nGatewayTransport { _, token -> assertEquals("session-token", token); GatewayTransportResponse(202, "exec-1") }).invoke(request)
        assertTrue(result is N8nInvocationResult.Success)
        assertEquals("exec-1", (result as N8nInvocationResult.Success).status.executionId)
    }

    @Test fun transientFailureIsRetriedAndMarkedRetryable() = runBlocking {
        var attempts = 0
        val result = client(transport = N8nGatewayTransport { _, _ -> attempts++; GatewayTransportResponse(503) }).invoke(request)
        assertEquals(2, attempts)
        assertTrue((result as N8nInvocationResult.Failure).status.retryable)
    }

    @Test fun invalidWorkflowIsRejectedBeforeAuthentication() = runBlocking {
        val invalid = request.copy(workflowId = "arbitrary-url-or-workflow")
        val result = client(auth = AuthSessionProvider { error("must not authenticate") }, transport = N8nGatewayTransport { _, _ -> error("must not call") }).invoke(invalid)
        assertEquals(WorkflowExecutionState.BLOCKED, (result as N8nInvocationResult.Failure).status.state)
    }

    @Test fun timeoutProducesTimedOutStatus() = runBlocking {
        val result = client(transport = N8nGatewayTransport { _, _ -> delay(500); GatewayTransportResponse(200) }).invoke(request)
        assertEquals(WorkflowExecutionState.TIMED_OUT, (result as N8nInvocationResult.Failure).status.state)
    }

    private fun client(
        localOnlyMode: LocalOnlyMode = LocalOnlyMode { false },
        auth: AuthSessionProvider = this.auth,
        transport: N8nGatewayTransport
    ) = N8nGatewayClient("https://gateway.example", auth, registry, localOnlyMode, timeoutMs = 100, transport = transport)
}
