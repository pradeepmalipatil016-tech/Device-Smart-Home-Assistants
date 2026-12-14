# ScrollLess architecture

Milestone 1 provides a single Compose application module with packages ready for Clean Architecture:

- `core`: shared design system, models and platform utilities.
- `domain`: platform-independent assistant contracts, policies and use cases. `ScrollLessAssistant` is the sole entry point for assistant requests.
- `data`: Room, DataStore and provider implementations (introduced in Milestone 2).
- `feature`: screen UI and ViewModels. Screens must call use cases, never provider or platform code directly.

Navigation is deliberately limited to the five product destinations. Home and Assistant are implemented; other destinations make their unavailable status explicit rather than simulating functionality.

## Versions

Compile/target SDK 35, min SDK 26, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01 and Hilt 2.52 are pinned in `gradle/libs.versions.toml`. Room, DataStore, WorkManager, CameraX and ML Kit are deferred until their real Milestone 2+ implementations, to avoid unused dependencies.

## Central AI engine

`ScrollLessAssistant` is the single entry point for AI interactions. It accepts text or structured `AIRequest` values and returns structured `AIResponse` values containing request, conversation, provider and execution metadata. The assistant delegates provider selection to `AIRequestRouter`, which consults `AIProviderRegistry`, `AIProviderSettings`, device capabilities and `AIExecutionPolicy`.

`AIProvider` is the common provider boundary. Managed cloud, BYOK cloud and local LLM providers have dedicated extension interfaces but share the same request, response, availability and failure contract. No provider is enabled or contacted until its implementation is registered. Conversation context is currently an in-memory domain service and is intentionally not persisted yet.

Local-only mode is checked by the central execution policy before provider availability checks or execution. Cloud providers cannot bypass this policy. The n8n gateway remains an automation integration and is not a second assistant or an implicit AI provider.

## Android Intelligence Layer

Deterministic phone commands are handled by the Android capability module inside `DefaultScrollLessAssistant`. `AndroidCommandParser` recognises known command shapes and builds an ordered `AndroidCommand.MultiAction` plan when one utterance contains multiple app launches. `AndroidCommandRegistry` gates supported capabilities, `AndroidCapabilityProvider` checks device support, and `AndroidActionExecutor` performs Android API or Intent operations. A parsed command never calls an AI provider. Unrecognised input continues through the existing AI router.

The layer returns explicit success, permission, confirmation, unsupported and failure statuses. Alarm and timer setup require confirmation before the Android Intent is launched. Flashlight control requires runtime camera permission and a device flashlight. Application launching is limited to installed launcher activities and user-visible application/activity labels, with a small explicit alias set. Multi-app plans are preflighted for capability availability, launched sequentially, and explain that Android can show only one foreground app. Messaging remains a single confirmation-gated command even when the utterance begins with “open WhatsApp and …”, so no message is sent automatically.

## Future assistant pipeline

Supabase is an optional cloud backend behind repository interfaces. Room and DataStore remain local-first; cloud access is not required to open or use local assistant functionality. The single Hilt Supabase client is created lazily and authentication state is exposed through `AuthRepository.state`.

## n8n integration boundary

The central `ScrollLessAssistant` remains the only assistant. It may select an authorised n8n workflow after policy and confirmation checks. `N8nWorkflowGateway` is a domain abstraction implemented by the data layer. Its client calls an authenticated backend gateway; it never calls a public n8n webhook, stores n8n credentials, accepts an AI-generated URL, or executes Android actions.

The backend gateway authenticates the user, validates the workflow registry and payload, enforces idempotency, invokes private n8n, and returns structured execution status. See `N8N_INTEGRATION.md` and `N8N_BACKEND_SETUP.md`.

Supabase authentication supplies the user session used by the n8n gateway. Supabase does not replace the central assistant or execute native Android actions. See `SUPABASE_INTEGRATION.md` and `SUPABASE_DATABASE_SCHEMA.md`.

`input → intent recognition → policy → permission → confirmation → execution → verification → history`. Local-only mode will be enforced before provider routing, not as a fallback.

## Free API Integration Registry

External information integrations use a separate `IntegrationRegistry`; they are not AI providers and do not bypass `ScrollLessAssistant`:

`assistant text → IntegrationIntentParser → IntegrationRegistry → IntegrationPolicy → cache/quota → approved IntegrationProvider → IntegrationResult → assistant response`

The registry currently registers Open-Meteo, Frankfurter, Open Library and an optional NASA provider. The policy allowlist excludes unreviewed providers and NASA remains unavailable without protected key configuration. Local-only mode blocks before provider availability checks or network dispatch. The registry applies provider-specific cache TTLs, conservative local safety quotas, bounded retries and request timeouts. See `INTEGRATION_REGISTRY.md` and `FREE_API_POLICY.md`.

Provider adapters use HTTPS and a mockable transport. Open-Meteo geocoding is a separate client from forecast retrieval; weather accepts manual location or coordinates and does not assume location permission. Frankfurter returns dated reference rates. NASA APOD is optional. Open Library returns metadata and cover URLs only. Provider terms, quotas, attribution and availability are external configuration and subject to change.

## Adaptive Personalization Engine

Personalization is a local context service, not another assistant:

`assistant input → safe interaction tracking → existing Android/integration routing`

`integration request → explicit current parameters → learned non-sensitive suggestion → Integration Registry`

`PersonalizationEngine` stores explicit preferences and private coarse behavioral signals through `UserPreferenceRepository`. The current implementation uses `SharedPreferencesUserPreferenceRepository`; it stores only preference values plus internal category counts, source and timestamps. Raw commands, message contents, passwords, tokens, document contents and raw location history are not retained for learning. Sensitive action patterns are excluded, and the engine cannot execute actions or bypass permission/confirmation gates. Local-only Mode remains fully compatible because personalization has no cloud synchronization or provider-learning path. See `PERSONALIZATION_ENGINE.md`.

## Feature-gap feedback architecture

Known unsupported or partially supported requests are detected after the existing Android and Integration Registry paths and before external AI provider routing:

`request → existing recognition/execution paths → FeatureGapDetector → FeatureGapManager → SharedPreferencesFeatureGapRepository`

Only genuine `UNSUPPORTED` and `PARTIALLY_SUPPORTED` detections are recorded. Temporary provider failures, quota/network errors, permission requirements and confirmation requirements are not recorded as missing features. Feature-gap metadata is local, excludes full transcripts and sensitive terms, and has no automatic cloud/export path. See `FEATURE_GAP_SYSTEM.md`.

## Tap-to-Talk voice architecture

Voice is an input/output adapter around the existing assistant boundary:

`orb tap → RECORD_AUDIO permission → SpeechRecognizer → final recognized text → AssistantViewModel.send(Source.VOICE) → ScrollLessAssistant → existing routing/Android command engine/confirmation → AssistantViewModel message → TextToSpeech`.

`VoiceInteractionController` owns the single-session state machine (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `WAITING_FOR_USER`, `SUCCESS`, `ERROR`), ignores duplicate final results, prevents overlapping sessions, retries transient recognition failures at most twice with a short delay, and invalidates callbacks when stopped or released. `AndroidSpeechRecognizerClient` prefers `createOnDeviceSpeechRecognizer` when available and otherwise uses the standard Android recognizer. Partial results are display-only; only the final result enters the assistant pipeline. `AndroidSpeechSynthesizer` speaks only the final response, deduplicates repeated text, checks the TTS return status, and shuts down with the UI lifecycle. Reliable acoustic barge-in is not attempted because opening the microphone during TTS could recognize the assistant's own output; the existing orb and an explicit “Interrupt and listen” control stop TTS before starting recognition.

Continuous conversation extends the same controller with `WAITING_FOR_USER`, an explicitly user-started session, a configurable 1–60 minute inactivity timeout, automatic next-cycle recognition after TTS completion, and stop phrases such as “stop conversation” or “goodbye”. A pending confirmation or permission flow prevents automatic listening until the existing UI flow is resolved. The session is invalidated when stopped, expired or released; no microphone activity continues outside the active session.

The manifest declares `RECORD_AUDIO`; the permission is requested only from an orb tap. No background service, wake word, continuous listening outside a user-started session, raw audio storage or upload is introduced. Local-only Mode rejects a network-dependent recognizer when on-device recognition is unavailable and explains that typed/local commands remain available. Real microphone, recognition-service, voice, TTS and vendor behavior require physical-device or emulator testing; JVM tests use fakes for Android-dependent components.

## Voice reliability and navigation usability

Recognition errors are separated into recoverable service/network/no-match failures and permanent permission/cancellation failures. Recoverable failures use bounded retries and retain a manual Retry action; permanent failures leave typed input usable. Settings uses one scrollable root column so Account, Personalization and Feature Requests share one scroll context above the Scaffold bottom bar. The Home orb uses the existing navigation state to open Assistant without requesting microphone permission or starting recognition.
