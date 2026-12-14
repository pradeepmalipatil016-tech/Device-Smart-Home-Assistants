# ScrollLess AI engine architecture

## Purpose

ScrollLess has exactly one AI entry point: `ScrollLessAssistant`. Features must submit requests to this domain contract rather than creating feature-specific assistants or calling a provider directly.

## Request flow

1. A feature creates an `AIRequest` containing a request ID, conversation ID, timestamp, text or structured content, metadata and optional prior context.
2. `DefaultScrollLessAssistant` rejects invalid content before any provider is consulted.
3. The assistant asks `AIRequestRouter` for a provider.
4. The router consults `AIProviderSettings`, device capabilities, `AIProviderRegistry` and `AIExecutionPolicy`.
5. Local-only policy is enforced before provider availability checks and before execution. Cloud providers cannot bypass it.
6. The selected `AIProvider` returns a typed success or failure. The assistant wraps it in an `AIResponse` and records the conversation context.

## Components

- `ScrollLessAssistant`: single application-facing AI contract.
- `AIProvider`: shared provider contract for availability and execution.
- `AIProviderRegistry`: explicit provider registration and lookup; duplicate IDs are rejected.
- `AIRequestRouter`: deterministic preference-aware provider selection.
- `AIExecutionPolicy`: privacy and routing guardrail, including Local-only Mode.
- `AIProviderSettings`: managed API, BYOK, local model and automatic-routing preferences.
- `AIConversationContext`: current in-memory context abstraction; persistence is deferred.

The provider extension interfaces are `ScrollLessManagedAIProvider`, `ByokAIProvider` and `LocalLlmProvider`. They do not contain network or model-loading code in this milestone.

## Registration and availability

Providers are registered through the Hilt-provided `AIProviderRegistry`. Registration is explicit so future implementations can declare capabilities and remain testable. A provider must report availability before it can be routed. The current registry is intentionally empty, so the app cannot accidentally make an unconfigured network request.

## Security boundaries

- No API key, Supabase secret, password or access token is stored in these contracts or written to logs.
- The assistant and router are the only path to an AI provider.
- Local-only Mode blocks cloud routing before availability checks and execution.
- Provider implementations must receive only policy-approved requests and must return typed failures instead of bypassing policy.
- BYOK secret persistence and cloud transport security will be implemented with the relevant provider, not in the central assistant.

## Future stages

1. Add a managed provider behind a server-side authenticated API.
2. Add secure BYOK secret storage and user-authorised provider selection.
3. Add a local model runtime and device capability detection.
4. Add persistent, user-authorised conversation history and memory.
5. Add streaming, intelligent routing and end-to-end provider tests.
