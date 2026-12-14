# Feature Gap Detection and Feedback

Milestone 7 adds a local feedback path around the existing `ScrollLessAssistant`. It does not add another assistant, model, intent parser, conversation history or cloud feedback service.

## Flow

`user request → existing Android/integration recognition → FeatureGapDetector (known unsupported patterns only) → FeatureGapManager → local repository`

Detection runs after supported Android and integration paths. A known unsupported or partially supported capability receives a natural response and is recorded locally. Supported requests continue through the existing assistant and provider routing unchanged.

## Availability rules

`FeatureAvailability` distinguishes `SUPPORTED`, `PARTIALLY_SUPPORTED`, `UNSUPPORTED`, `TEMPORARILY_UNAVAILABLE`, `NEEDS_PERMISSION` and `NEEDS_CONFIRMATION`. Only `UNSUPPORTED` and `PARTIALLY_SUPPORTED` detections are recorded. Network failures, quotas, outages, permission denials and confirmation flows are not treated as feature gaps.

The detector is intentionally conservative and currently recognises representative requests such as train booking, YouTube summarisation, email automation, email messaging and smart-home control. It does not claim to understand every unsupported capability.

## Local model and deduplication

`FeatureGap` stores a canonical feature name, category, short description, missing capability, detection source, request count, first/last timestamps, development status, deterministic priority and an optional user-unwanted flag. `FeatureGapDeduplicator` uses a normalised category/name key, so wording variations such as booking or reserving a train map to one record.

`DefaultFeatureGapManager` increments duplicate counts and recalculates a bounded priority score from request count, recency, unsupported-versus-enhancement weight and age. It never changes `PLANNED`, `IMPLEMENTED` or other development statuses automatically.

`SharedPreferencesFeatureGapRepository` is local persistent storage. Feedback is not sent to Supabase, integrations, AI providers or any other service. The repository stores feature metadata, not full prompts or transcripts.

## Privacy and controls

Sensitive terms such as passwords, tokens, payment information, OTPs and identity numbers are excluded. Users can review requests in Settings, mark them as not useful, delete individual entries or clear all feedback. No export or cloud submission exists in this milestone; any future export must require explicit approval.

Feature feedback is separate from `AdaptivePersonalizationEngine`: personalization stores useful local preferences, while this system records aggregate demand for missing capabilities. Neither system exposes internal AI reasoning or command-frequency analytics.

## Deferred work

Continuous conversation, wake-word activation, automatic cloud feedback export, broad semantic capability discovery and team-facing prioritisation dashboards are intentionally deferred.
