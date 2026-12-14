package com.scrollless.app.domain.assistant

import com.scrollless.app.domain.android.AndroidActionResult
import com.scrollless.app.domain.android.AndroidActionStatus
import com.scrollless.app.domain.android.AndroidCommandEngine
import com.scrollless.app.domain.integration.IntegrationIntentParser
import com.scrollless.app.domain.integration.IntegrationRegistry
import com.scrollless.app.domain.integration.IntegrationResult
import com.scrollless.app.domain.personalization.PersonalizationEngine
import com.scrollless.app.domain.personalization.PersonalizationKey
import com.scrollless.app.domain.featuregap.FeatureAvailability
import com.scrollless.app.domain.featuregap.FeatureGapDetector
import com.scrollless.app.domain.featuregap.FeatureGapManager

class DefaultScrollLessAssistant(
    private val router: AIRequestRouter,
    private val settingsStore: AIProviderSettingsStore,
    private val context: AIConversationContext,
    private val androidCommandEngine: AndroidCommandEngine? = null,
    private val integrationRegistry: IntegrationRegistry? = null,
    private val integrationIntentParser: IntegrationIntentParser = IntegrationIntentParser(),
    private val personalizationEngine: PersonalizationEngine? = null,
    private val featureGapManager: FeatureGapManager? = null,
    private val featureGapDetector: FeatureGapDetector = FeatureGapDetector()
) : ScrollLessAssistant {
    override suspend fun confirm(input: AssistantInput, selectedPhoneNumber: String?): AssistantResult {
        val request = input.toRequest()
        val validationError = validate(request)
        if (validationError != null) return AssistantResult.Failure(validationError)
        val androidResult = androidCommandEngine?.confirm(input.text, selectedPhoneNumber)
        return if (androidResult != null) androidResult.toAssistantResult(request) else process(request)
    }

    override suspend fun process(request: AIRequest): AssistantResult {
        val validationError = validate(request)
        if (validationError != null) return AssistantResult.Failure(validationError)

        val text = (request.content as? AIRequestContent.Text)?.value
        if (text != null) {
            personalizationEngine?.recordCommand(text)
            val androidResult = androidCommandEngine?.handle(text)
            if (androidResult != null) return androidResult.toAssistantResult(request)
            val integrationRequest = integrationIntentParser.parse(text)
            if (integrationRequest != null && integrationRegistry != null) {
                val explicitLocation = integrationRequest.parameters["location"]
                val explicitCurrency = integrationRequest.parameters["quote"]
                if (!explicitLocation.isNullOrBlank()) personalizationEngine?.saveExplicitPreference(PersonalizationKey.WEATHER_LOCATION, explicitLocation)
                if (!explicitCurrency.isNullOrBlank()) personalizationEngine?.saveExplicitPreference(PersonalizationKey.CURRENCY, explicitCurrency)
                val personalizedRequest = personalizationEngine?.applySuggestions(integrationRequest)?.request ?: integrationRequest
                return when (val integration = integrationRegistry.execute(personalizedRequest)) {
                    is IntegrationResult.Success -> {
                        context.append(request.conversationId, listOf(
                            AIMessage(AIMessageRole.USER, text),
                            AIMessage(AIMessageRole.ASSISTANT, integration.text)
                        ))
                        AssistantResult.Success(AIResponse(
                            requestId = request.requestId,
                            conversationId = request.conversationId,
                            providerId = "integration:${integration.providerId}",
                            content = AIResponseContent.Text(integration.text),
                            status = AIExecutionStatus.COMPLETED,
                            metadata = integration.metadata
                        ))
                    }
                    is IntegrationResult.Failure -> AssistantResult.Failure(
                        AIError(
                            code = when (integration.status) {
                                com.scrollless.app.domain.integration.IntegrationStatus.BLOCKED_LOCAL_ONLY -> AIErrorCode.LOCAL_ONLY_BLOCKED
                                com.scrollless.app.domain.integration.IntegrationStatus.PROVIDER_UNAVAILABLE -> AIErrorCode.PROVIDER_UNAVAILABLE
                                else -> AIErrorCode.PROVIDER_FAILURE
                            },
                            message = integration.message,
                            retryable = integration.retryable
                        )
                    )
                }
            }
            val featureGap = featureGapDetector.detect(text)
            if (featureGap != null && (featureGap.availability == FeatureAvailability.UNSUPPORTED || featureGap.availability == FeatureAvailability.PARTIALLY_SUPPORTED)) {
                featureGapManager?.record(featureGap)
                val responseText = if (featureGap.availability == FeatureAvailability.PARTIALLY_SUPPORTED) {
                    "I can handle some related requests, but I can't ${featureGap.missingCapability.lowercase() } yet. I've noted it as a feature request."
                } else {
                    "I can't ${featureGap.description.lowercase()} yet. I've noted this capability as a feature request for future development."
                }
                context.append(request.conversationId, listOf(AIMessage(AIMessageRole.USER, text), AIMessage(AIMessageRole.ASSISTANT, responseText)))
                return AssistantResult.Success(AIResponse(request.requestId, request.conversationId, "feature-gap", AIResponseContent.Text(responseText), AIExecutionStatus.COMPLETED, metadata = mapOf("feature_gap" to "detected")))
            }
        }

        val conversationMessages = context.messages(request.conversationId)
        val routedRequest = request.copy(context = conversationMessages + request.context)
        return when (val route = router.route(routedRequest, settingsStore.current())) {
            is AIRouteDecision.Rejected -> AssistantResult.Failure(route.error)
            is AIRouteDecision.Routed -> when (val result = route.provider.execute(routedRequest)) {
                is AIProviderResult.Success -> {
                    context.append(
                        request.conversationId,
                        listOf(
                            AIMessage(AIMessageRole.USER, request.content.displayValue()),
                            AIMessage(AIMessageRole.ASSISTANT, result.content.displayValue())
                        )
                    )
                    AssistantResult.Success(
                        AIResponse(
                            requestId = request.requestId,
                            conversationId = request.conversationId,
                            providerId = route.provider.descriptor.id,
                            content = result.content,
                            status = AIExecutionStatus.COMPLETED,
                            metadata = result.metadata
                        )
                    )
                }
                is AIProviderResult.Failure -> AssistantResult.Failure(
                    AIError(AIErrorCode.PROVIDER_FAILURE, result.message, result.retryable)
                )
            }
        }
    }

    private fun validate(request: AIRequest): AIError? = when (val content = request.content) {
        is AIRequestContent.Text -> if (content.value.isBlank()) AIError(AIErrorCode.INVALID_REQUEST, "AI requests must contain text.") else null
        is AIRequestContent.Structured -> if (content.type.isBlank()) AIError(AIErrorCode.INVALID_REQUEST, "Structured AI requests require a type.") else null
    }

    private fun AIRequestContent.displayValue(): String = when (this) {
        is AIRequestContent.Text -> value
        is AIRequestContent.Structured -> "$type:${fields.keys.joinToString(",")}"
    }

    private fun AIResponseContent.displayValue(): String = when (this) {
        is AIResponseContent.Text -> value
        is AIResponseContent.Structured -> "$type:${fields.keys.joinToString(",")}"
    }

    private fun AndroidActionResult.toAssistantResult(request: AIRequest): AssistantResult {
        val responseStatus = when (status) {
            AndroidActionStatus.SUCCESS -> AIExecutionStatus.COMPLETED
            AndroidActionStatus.NEEDS_PERMISSION, AndroidActionStatus.NEEDS_CONFIRMATION,
            AndroidActionStatus.NEEDS_CONTACT_SELECTION, AndroidActionStatus.UNSUPPORTED -> AIExecutionStatus.BLOCKED
            AndroidActionStatus.NEEDS_FILE_SELECTION -> AIExecutionStatus.BLOCKED
            AndroidActionStatus.INVALID_REQUEST -> AIExecutionStatus.FAILED
            AndroidActionStatus.READY_FOR_USER -> AIExecutionStatus.COMPLETED
            AndroidActionStatus.FAILED -> AIExecutionStatus.FAILED
        }
        return AssistantResult.Success(
            AIResponse(
                requestId = request.requestId,
                conversationId = request.conversationId,
                providerId = "android-intelligence",
                content = AIResponseContent.Structured(
                    type = "android_action",
                    fields = mapOf("status" to status.name, "message" to message) + details
                ),
                status = responseStatus
            )
        )
    }
}
