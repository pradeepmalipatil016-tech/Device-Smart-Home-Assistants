# ScrollLess Adaptive Personalization Engine

Milestone 6 adds lightweight, deterministic personalization. It quietly learns small preference values and coarse, non-sensitive behavioral signals locally; it does not train a model, create an assistant, upload history, or alter the existing command/security pipeline.

## Architecture

`AssistantInput → ScrollLessAssistant → existing Android/integration routing`

The assistant calls `PersonalizationEngine` only to record a safe interaction and to fill missing, non-sensitive integration parameters. Explicit values in the current request always win. The engine never executes commands, bypasses confirmation, or changes permissions.

`SharedPreferencesUserPreferenceRepository` stores the minimum local values needed for this milestone. The repository is replaceable and tests use fakes. Personalization storage is separate from authentication, conversations, files and Supabase data.

Feature feedback is intentionally separate from personalization. The local `FeatureGapDetector` records concise demand metadata for known unsupported capabilities; it does not expose command frequency, store full prompts, or alter preference learning. See `FEATURE_GAP_SYSTEM.md`.

## Supported preferences

- Response language: explicit value only.
- Weather location: explicit city or coordinate reference; no continuous GPS access.
- Preferred currency: explicit target currency; used only when a conversion request omits its target.
- Response style: explicit value saved from Settings; response generation changes are deferred.
- Internal behavioral signals: coarse categories such as weather, currency, knowledge, device status and follow-up usage. Raw command text is not retained for this purpose.
- File references: optional references/categories only; file contents are never read for learning.

## Learning rules

- Explicit Settings choices or explicit weather/currency request parameters are saved immediately with confidence `1.0` and source `EXPLICIT`.
- Repeated safe behavioral categories are tracked internally with confidence `min(0.95, 0.2 + count × 0.15)`. A single interaction is not sufficient to establish a user-facing preference.
- A current explicit instruction overrides a learned value.
- Sensitive actions containing message/send/call/delete/share/payment/transfer/security/password terms are not learned.
- Personalization is disabled by default only if the user turns it off; disabling prevents both learning and suggestions.

## Privacy controls

Settings provides only enable/disable, actual preference editing/deletion, and clear learned personalization. Internal behavioral categories, counts, confidence, shortcuts and command lists are never shown. Clearing learned data preserves explicit preferences and does not affect authentication, conversations, files or other app data.

No learned preferences or interaction history are sent to Supabase, integrations, AI providers or external APIs. Local-only Mode does not disable local personalization, and personalization has no cloud synchronization path.

## Limitations

Behavioral signals are contextual inputs only; this milestone does not create shortcuts, surface command lists or execute actions from frequency. Response language/style are stored but provider-specific response formatting is deferred. SharedPreferences is sufficient for this lightweight data set; a future migration to Room would require a real need for larger queries or history.
