package com.scrollless.app.domain.automation

fun interface AuthorizedWorkflowRegistry {
    fun isAuthorized(workflowId: String): Boolean
}

interface WorkflowRequestValidator {
    fun validate(request: N8nWorkflowRequest): String?
}

class DefaultWorkflowRequestValidator : WorkflowRequestValidator {
    override fun validate(request: N8nWorkflowRequest): String? = when {
        N8nWorkflowId.from(request.workflowId) == null -> "This automation is not supported."
        request.idempotencyKey.isBlank() || request.idempotencyKey.length > 128 -> "A valid request key is required."
        request.payload.size > 50 -> "The workflow request is too large."
        else -> null
    }
}
