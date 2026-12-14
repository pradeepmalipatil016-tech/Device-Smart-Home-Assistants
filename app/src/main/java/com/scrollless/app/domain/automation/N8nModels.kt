package com.scrollless.app.domain.automation

import kotlinx.coroutines.flow.Flow

enum class N8nWorkflowId(val value: String) {
    DAILY_SCHEDULE_BRIEFING("daily_schedule_briefing"),
    CALENDAR_TASK_COORDINATION("calendar_task_coordination"),
    EMAIL_NOTIFICATION_SUMMARY("email_notification_summary"),
    STUDY_AUTOMATION("study_automation"),
    DOCUMENT_PROCESSING("document_processing"),
    KNOWLEDGE_SYNCHRONISATION("knowledge_synchronisation"),
    AI_PROVIDER_ORCHESTRATION("ai_provider_orchestration"),
    PRODUCTIVITY_SUMMARY("productivity_summary"),
    EXTERNAL_SERVICE_INTEGRATION("external_service_integration"),
    USER_AUTOMATION("user_automation");

    companion object { fun from(value: String) = entries.firstOrNull { it.value == value } }
}

data class N8nWorkflowRequest(
    val workflowId: String,
    val payload: Map<String, Any?>,
    val idempotencyKey: String,
    val requiresConfirmation: Boolean = true
)

enum class WorkflowExecutionState { ACCEPTED, RUNNING, SUCCEEDED, FAILED, TIMED_OUT, BLOCKED }

data class WorkflowExecutionStatus(
    val executionId: String?,
    val workflowId: String,
    val state: WorkflowExecutionState,
    val message: String,
    val retryable: Boolean = false
)

sealed interface N8nInvocationResult {
    data class Success(val status: WorkflowExecutionStatus, val output: Map<String, Any?>) : N8nInvocationResult
    data class Failure(val status: WorkflowExecutionStatus) : N8nInvocationResult
}

interface N8nWorkflowGateway {
    suspend fun invoke(request: N8nWorkflowRequest): N8nInvocationResult
    fun observe(executionId: String): Flow<WorkflowExecutionStatus>
}
