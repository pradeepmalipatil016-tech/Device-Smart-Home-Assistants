package com.scrollless.app.data.automation

import com.scrollless.app.BuildConfig
import com.scrollless.app.core.privacy.LocalOnlyMode
import com.scrollless.app.domain.assistant.AuthSessionProvider
import com.scrollless.app.domain.automation.AuthorizedWorkflowRegistry
import com.scrollless.app.domain.automation.DefaultWorkflowRequestValidator
import com.scrollless.app.domain.automation.N8nInvocationResult
import com.scrollless.app.domain.automation.N8nWorkflowGateway
import com.scrollless.app.domain.automation.N8nWorkflowRequest
import com.scrollless.app.domain.automation.WorkflowExecutionState
import com.scrollless.app.domain.automation.WorkflowExecutionStatus
import com.scrollless.app.domain.automation.WorkflowRequestValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.min

class BuildConfigAuthorizedWorkflowRegistry : AuthorizedWorkflowRegistry {
    private val ids = BuildConfig.N8N_AUTHORIZED_WORKFLOW_IDS.split(',').map(String::trim).filter(String::isNotEmpty).toSet()
    override fun isAuthorized(workflowId: String): Boolean = workflowId in ids
}

/** Calls only the authenticated backend gateway. n8n credentials never enter this class or the APK. */
data class GatewayTransportResponse(val code: Int, val executionId: String? = null)

fun interface N8nGatewayTransport {
    suspend fun execute(request: N8nWorkflowRequest, accessToken: String): GatewayTransportResponse
}

class HttpN8nGatewayTransport(private val baseUrl: String, private val timeoutMs: Long) : N8nGatewayTransport {
    override suspend fun execute(request: N8nWorkflowRequest, accessToken: String): GatewayTransportResponse {
        val connection = (URL(baseUrl.trimEnd('/') + "/v1/workflows/execute").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = timeoutMs.toInt(); readTimeout = timeoutMs.toInt()
            doOutput = true; setRequestProperty("Authorization", "Bearer $accessToken"); setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Idempotency-Key", request.idempotencyKey)
        }
        val body = JSONObject().apply {
            put("workflowId", request.workflowId)
            put("payload", JSONObject(request.payload))
            put("requiresConfirmation", request.requiresConfirmation)
        }.toString()
        connection.outputStream.use { it.write(body.toByteArray()) }
        return GatewayTransportResponse(connection.responseCode, connection.getHeaderField("X-Execution-Id"))
    }
}

class N8nGatewayClient(
    private val baseUrl: String,
    private val authSession: AuthSessionProvider,
    private val registry: AuthorizedWorkflowRegistry,
    private val localOnlyMode: LocalOnlyMode,
    private val validator: WorkflowRequestValidator = DefaultWorkflowRequestValidator(),
    private val timeoutMs: Long = 15_000,
    private val maxAttempts: Int = 2,
    private val transport: N8nGatewayTransport = HttpN8nGatewayTransport(baseUrl, timeoutMs)
) : N8nWorkflowGateway {
    override suspend fun invoke(request: N8nWorkflowRequest): N8nInvocationResult {
        val invalid = validator.validate(request)
        if (invalid != null) return failure(request, WorkflowExecutionState.BLOCKED, invalid)
        if (localOnlyMode.isEnabled()) return failure(request, WorkflowExecutionState.BLOCKED, "Local-only Mode blocks cloud automations.")
        if (!registry.isAuthorized(request.workflowId)) return failure(request, WorkflowExecutionState.BLOCKED, "This automation is not authorised.")
        val token = authSession.accessToken() ?: return failure(request, WorkflowExecutionState.BLOCKED, "Please sign in before running an automation.")
        if (baseUrl.isBlank()) return failure(request, WorkflowExecutionState.FAILED, "Cloud automation is not configured.")

        var lastMessage = "The automation could not be completed."
        repeat(maxAttempts.coerceAtLeast(1)) { attempt ->
            try {
                val response = withTimeout(timeoutMs) { transport.execute(request, token) }
                if (response.code in 200..299) {
                    return N8nInvocationResult.Success(
                        WorkflowExecutionStatus(response.executionId, request.workflowId, WorkflowExecutionState.SUCCEEDED, "Automation completed."),
                        emptyMap()
                    )
                }
                lastMessage = "The automation service rejected the request (${response.code})."
                if (response.code in 400..499) return failure(request, WorkflowExecutionState.FAILED, lastMessage)
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                return failure(request, WorkflowExecutionState.TIMED_OUT, "The automation took too long to respond.", retryable = true)
            } catch (_: Exception) {
                lastMessage = "The automation service is temporarily unavailable."
            }
            if (attempt + 1 < maxAttempts) kotlinx.coroutines.delay(min(500L * (attempt + 1), 1_000L))
        }
        return failure(request, WorkflowExecutionState.FAILED, lastMessage, retryable = true)
    }

    private fun failure(request: N8nWorkflowRequest, state: WorkflowExecutionState, message: String, retryable: Boolean = false) =
        N8nInvocationResult.Failure(WorkflowExecutionStatus(null, request.workflowId, state, message, retryable))

    override fun observe(executionId: String): Flow<WorkflowExecutionStatus> = emptyFlow()
}
