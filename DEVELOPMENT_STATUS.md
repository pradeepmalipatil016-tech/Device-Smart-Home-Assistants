# Development status

## Milestone 1

## n8n integration foundation

## Supabase integration foundation

Implemented: secure local configuration loading; lazy singleton Supabase client through Hilt; stable supabase-kt 3.x authentication/functions modules; email/password auth repository; session restoration and expiry state; forgot-password request and recovery-password flow; Android auth callback deep-link handling; auth ViewModel; n8n access-token bridge; configuration, unavailable-client, and deep-link tests; initial user-profile RLS migration proposal and schema/setup documentation.

Pending: Dashboard redirect URL verification, live reset-email delivery and emulator recovery-link testing, migration review/application, Room entity mapping, sync conflict rules, and Supabase Edge Function deployment.

Implemented: domain request/result models; backend gateway client abstraction; configurable endpoint; runtime auth contract; workflow allowlist gate; payload validation; idempotency header; bounded retry and timeout handling; Local-only Mode pre-dispatch block; unit tests for blocked, successful and retry paths; architecture and backend setup documentation.

Not implemented: a Supabase Edge Function, server-side workflow registry, production n8n credentials, or any configured/tested production workflow. Cloud execution remains subject to Local-only Mode, endpoint allowlisting, and authenticated session availability.

## Central AI engine foundation

Implemented: the single `ScrollLessAssistant` request boundary; structured AI requests, responses, errors and execution status; common provider contracts for managed cloud, BYOK cloud and local LLM providers; provider registration and availability lookup; settings and device-capability contracts; central policy enforcement; local/cloud routing; in-memory conversation context; and unit tests for routing, provider registration, invalid requests, unavailable providers, provider failures and Local-only Mode.

No provider implementation is registered yet. Paid APIs, BYOK storage, model downloads, streaming, persistent conversation history, automatic device capability detection and preference UI remain future work. The central Hilt wiring is deliberately safe: requests fail with a structured no-provider result until an authorised provider is added.

## Android Intelligence Layer

Implemented: deterministic offline command parsing and central-assistant integration; Android command registry; capability checks; structured action statuses; local Android execution for Settings, Camera, supported installed applications, Wi-Fi/Bluetooth/Display/Sound settings, battery, device information, connectivity, date/time, flashlight, alarm setup and timer setup. Unrecognised input continues to the existing AI routing path. Alarm and timer actions require confirmation; flashlight control requires runtime camera permission.

Limitations: Android system UI controls are subject to device/vendor restrictions; alarm and timer setup opens the system approval UI rather than silently modifying system state; application matching currently uses an exact visible application label; flashlight verification reports that the system accepted the torch request; runtime permission prompting must be initiated by a future Activity/UI permission coordinator. No network, Gemini, OpenAI or downloaded model is required for these commands.

## Typed messaging integration

Implemented: typed WhatsApp and SMS intent recognition through the central Android command engine; recipient and message extraction; Android ContactsContract lookup; runtime `READ_CONTACTS` permission flow; duplicate-contact selection; explicit confirmation UI showing recipient, platform and message; WhatsApp conversation deep links; SMS compose intents; and `READY_FOR_USER` results that clearly require the user to press Send. No `SEND_SMS` permission is requested and no message is sent automatically.

Remaining limitations: WhatsApp must be installed and expose a compatible launch/deep-link handler; SMS behavior depends on the installed messaging application; contact matching currently uses normalized exact display names; and final intent behavior requires physical-device testing across WhatsApp/SMS vendors.

## Milestone 4 — Tap-to-Talk voice interaction

Implemented: tap-to-talk on the existing Assistant orb; runtime `RECORD_AUDIO` permission requested only after the user taps; reusable `SpeechRecognizer` and `TextToSpeech` adapters; on-device recognition preference with standard-recognizer fallback; partial transcription display; final-result deduplication; cancel/stop handling; voice state reporting; and final assistant response speech. Spoken input is submitted as `AssistantInput.Source.VOICE` through the existing `AssistantViewModel` and `ScrollLessAssistant`, so existing routing, permissions, confirmation and security checks remain authoritative.

Local-only behavior: if Local-only Mode is enabled and the device only exposes a network-dependent recognizer, voice input is blocked with an explanation and typed/local commands remain available. Raw audio is not recorded, stored or uploaded. Speech recognition and TTS still require device/vendor testing; unit tests use fakes and do not verify real microphone or speaker behavior.

Deferred from the tap-to-talk milestone: wake-word detection, background listening, audio recording/upload, voice-specific providers, persistent voice history and richer orb animation. Session-based continuous conversation is covered by Milestone 8 below.

## Milestone 5 — Free API Integration Registry

Implemented: a separate policy-gated Integration Registry with provider registration, capability lookup, approved-provider allowlist, Local-only blocking before dispatch, provider health checks, bounded timeout/retry handling, in-memory caching, configurable local quota safety limits, and mockable HTTPS transport. Initial providers are Open-Meteo weather/geocoding, Frankfurter currency, optional NASA APOD, and Open Library metadata/search. Integration requests are parsed from supported assistant intents and executed through `DefaultScrollLessAssistant`; no second assistant or conversation history was introduced.

Limitations: live API behavior, current terms, quotas, attribution requirements, location UX and vendor availability remain subject to external changes and device/network testing. NASA is implemented but disabled by default unless safe protected configuration is provided; no API secret is embedded in the APK. No News, Sports, Finance market data, Maps or paid fallback provider is included.

## Milestone 6 — Adaptive Personalization Engine

Implemented: local `AdaptivePersonalizationEngine`; replaceable `UserPreferenceRepository`; SharedPreferences storage; explicit language, weather-location, currency and response-style preferences; private coarse behavioral signals; optional file-reference/category counts; deterministic suggestion filling for missing weather locations and currency targets; sensitive-action learning exclusions; enable/disable, actual-preference edit/delete and clear-learned-data Settings controls; and assistant integration without bypassing existing routing, permissions or confirmations.

Privacy: personalization remains local and independent of Supabase, conversation history and external API requests. Local-only Mode remains compatible because no cloud path exists. GPS is not accessed continuously, document contents are not read, clearing learned data preserves explicit preferences and does not delete unrelated app data.

Limitations: behavioral signals are not exposed as command lists, statistics or shortcuts; stored response language/style do not alter provider output in this milestone; and real Settings/device verification remains required.

## Milestone 8 — Continuous Voice Conversation

Implemented: session-based continuous voice conversation using the existing `VoiceInteractionController`, `SpeechRecognizer`, `TextToSpeech`, `AssistantViewModel` and `ScrollLessAssistant`. The user can enable continuous mode, configure a 1–60 minute inactivity timeout, speak multiple turns, use visible Stop conversation control, or say “stop conversation”, “end conversation”, “stop listening”, “cancel voice” or “goodbye”. Confirmation and permission-required responses pause automatic listening rather than bypassing existing UI safeguards.

Limitations: no background listening, wake-word activation, audio recording/upload, or speaker diarization is included. Acoustic interruption is not claimed: the existing orb and an explicit Interrupt and listen action provide safe user-initiated TTS cancellation before recognition. Real microphone, TTS, vendor recognizer and lifecycle behavior still require physical-device/emulator verification.

## Voice reliability and UI usability improvements

Root causes addressed: the Android parser previously returned one application name for an entire multi-app sentence; the voice controller treated all recognition errors as terminal and had no safe interruption path; Settings used a non-scrollable root `Column`; and the Home orb had no navigation callback.

Implemented: ordered `AndroidCommand.MultiAction` plans for multiple app launches; complete WhatsApp message extraction through the existing confirmation-gated messaging path; sequential app launch with explicit final-foreground messaging; launcher-label matching with a small explicit alias set and specific unavailable-app messages; bounded transient speech retries plus manual Retry; duplicate/late callback guards; safe user-initiated barge-in that stops TTS before listening; a scrollable Settings root; and Home-orb navigation to Assistant without automatic microphone activation. The existing `ScrollLessAssistant`, AssistantViewModel, Android command engine, permissions, confirmations, five-item navigation and narrow package visibility query remain authoritative.

Testing: JVM unit tests cover multi-action parsing and central execution, WhatsApp message preparation, recognition retry limits, microphone-permission handling, interruption/TTS cancellation, timeout continuity across turns, duplicate final suppression, stop/cancel behavior and existing permission/confirmation paths. The current suite has 93 tests with 0 failures and 0 errors. Unit tests do not verify real microphone acoustics, Android launcher labels, foreground-app switching, audio focus, TTS voices or Compose touch/scroll behavior.

Build verification: `testDebugUnitTest --offline` completed successfully with 93 tests, 0 failures and 0 errors. `assembleDebug --offline` completed successfully and produced the debug APK. Android device/emulator testing remains required for short/long TTS interruption, network/vendor recognizer recovery, local-only recognition availability, multiple installed apps, Settings scrolling on small screens, and Home-orb navigation.

## Feature-gap detection and feedback

Implemented: conservative `FeatureGapDetector`, `FeatureGapManager`, `FeatureGapDeduplicator`, replaceable local repository, request-count/recency priority scoring, duplicate merging, sensitive-term exclusion, and assistant integration before external provider routing. Settings includes local Feature Requests review, individual deletion, not-useful marking and clear-all feedback controls. Feature-gap records contain concise metadata only; full prompts and transcripts are not stored by this subsystem.

Availability handling: only genuine unsupported and partially supported capability detections create feedback. Supported requests, temporary network/provider failures, quota exhaustion, permission requirements and confirmation requirements do not create feature-gap records. No automatic Supabase, AI-provider or external feedback submission exists.

Limitations: detection is intentionally conservative and pattern-based in this milestone; development statuses remain team-controlled; continuous conversation, wake-word activation, export and cloud prioritisation dashboards are deferred. Device-level Settings verification and manual privacy testing remain required.

## File Manager Integration

Implemented: typed file-command recognition through the central Android command engine; case-insensitive partial filename search; PDF, text, document, spreadsheet, presentation, image, video, audio, ZIP and source-code filters; recent-file and screenshot queries; MediaStore indexing; persisted Storage Access Framework tree discovery through DocumentFile; Downloads folder selection; multiple-result selection; explicit confirmation before opening a file; and ACTION_VIEW launches with read-only URI grants.

Security boundaries: the feature does not request MANAGE_EXTERNAL_STORAGE or broad storage access, does not read file contents, and does not upload, delete, rename, move or share files. SAF grants are synchronized from Android's persisted read permissions after the user selects a folder. Viewer availability and MediaStore indexing remain device-dependent, so physical-device verification is still required.

Implemented: Kotlin/Compose app skeleton; Hilt app entry point; dark blue-violet Material 3 design; Home and Assistant screens; five destination navigation; central assistant contract.

Not implemented: command handling, persistence, voice, wake word, permissions, providers and all domain modules. These screens/actions must not report success before their respective milestone work exists.

## Build verification

JVM target configuration was aligned on 2026-12-05: Android Java compilation targets Java 17, Kotlin uses the Java 17 toolchain and compiler JVM target, and KSP receives the Kotlin JVM target of 17. No convention plugin or second JVM compatibility configuration overrides these settings.

Build verification completed on 2026-12-08 with Temurin JDK 17.0.21.1. `gradlew --version`, `testDebugUnitTest`, and `assembleDebug` all succeeded. Gradle still reports deprecated features that will be incompatible with Gradle 10; no dependency upgrade was made for this fix.
