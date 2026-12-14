# ScrollLess Integration Registry

The Integration Registry is the single boundary for approved external data integrations. The assistant flow is:

`user text → ScrollLessAssistant → IntegrationIntentParser → IntegrationRegistry → approved provider → IntegrationResult → Assistant response`

It is separate from the AI provider registry and does not create another assistant, conversation store, routing engine or Android command engine. Android commands are still handled first by the existing Android Intelligence Layer.

## Components

- `IntegrationProvider`: provider identity, capabilities, availability and execution.
- `IntegrationRegistry`: registration, allowlist enforcement, Local-only blocking, provider selection, timeout/retry handling, caching and quota checks.
- `IntegrationPolicy`: approved provider IDs, Local-only source and cache TTL configuration.
- `IntegrationCache`: currently an in-memory cache; entries are capability-specific and expire automatically.
- `IntegrationQuotaManager`: configurable per-provider safety counters. These are local safety limits, not claims about external provider quota.
- `IntegrationHttpTransport`: mockable HTTPS GET boundary used by the concrete providers.

## Initial providers

| Capability | Provider | Endpoint | Authentication |
|---|---|---|---|
| Weather | Open-Meteo | `https://api.open-meteo.com/v1/forecast` and its geocoding endpoint | No key for eligible free use; terms and limits may change |
| Currency | Frankfurter | `https://api.frankfurter.dev/v1/` | No key for ordinary use; terms and limits may change |
| NASA knowledge | NASA APOD | `https://api.nasa.gov/planetary/apod` | Optional protected configuration; disabled when no key is supplied |
| Books | Open Library | `https://openlibrary.org/search.json` | No key; descriptive User-Agent and request-rate policies apply |

NASA is registered but not allowlisted in the Android default configuration because a secret must not be embedded in the APK. It can be enabled only after safe backend/configuration review.

## Privacy and failure behavior

Local-only Mode is checked before cache miss, provider availability, retry or network dispatch. Location is never inferred by this milestone; weather accepts a manual city or explicit coordinates. Results are not invented when a provider fails. Quota exhaustion, offline failures, malformed responses and unavailable providers become clear assistant responses.

Unit tests use fake transports and never call live APIs. Provider terms, quotas, availability and attribution requirements are external and subject to change.
