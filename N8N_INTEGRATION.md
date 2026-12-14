# ScrollLess n8n integration

## Boundary

ScrollLess has one assistant. The assistant recognizes intent, plans work, applies permission and confirmation policy, and chooses between native Android execution and an external workflow. n8n is only an external orchestration system; it is not an assistant.

The Android call path is:

`ScrollLessAssistant -> policy/confirmation -> N8nWorkflowGateway -> authenticated backend gateway -> n8n -> external service`

The Android app must never call a public n8n webhook or contain an n8n credential. `N8nGatewayClient` calls only the configured backend gateway endpoint. The backend is the security boundary and must repeat all validation server-side.

## Android foundation

- `N8nWorkflowRequest` carries a workflow ID, bounded payload, confirmation state, and caller-generated idempotency key.
- `N8nWorkflowGateway` returns `N8nInvocationResult` and `WorkflowExecutionStatus`.
- `AuthorizedWorkflowRegistry` is an app-side early gate; the backend registry remains authoritative.
- `LocalOnlyMode` is checked before authentication and before network dispatch.
- Only retry-safe failures are retried, reusing the idempotency key.
- Timeouts and network failures never claim workflow success.

The current registry is empty unless `N8N_AUTHORIZED_WORKFLOW_IDS` is configured at build time. No production workflow is enabled by this repository.

## Configuration

Use Gradle properties or CI-injected configuration, never source-code secrets:

```properties
N8N_GATEWAY_BASE_URL=https://api.example.invalid
N8N_AUTHORIZED_WORKFLOW_IDS=daily_schedule_briefing,productivity_summary
```

The URL is an endpoint only; authentication is supplied at runtime by the app session provider. Replace the temporary Hilt session-provider binding with the real authenticated Supabase/session implementation before enabling cloud calls.

The model includes stable IDs for schedule briefings, calendar/task coordination, email summaries, study automation, document processing, knowledge synchronisation, provider orchestration, productivity summaries, external services, and user automations. These are extension points only until a backend registry entry, n8n workflow, payload contract, permission policy, and controlled end-to-end test exist.
