# ScrollLess Free API Policy

Milestone 5 permits only explicitly approved, free-use integrations. The app does not create billing accounts, store payment details, subscribe users, upgrade plans or silently fall back to a paid provider.

## Approved scope

The initial allowlist is Open-Meteo, Frankfurter and Open Library. NASA is implemented as an optional provider but is disabled unless a safe protected API-key configuration exists. Unknown provider IDs are rejected by the registry.

Free access is not assumed to be unlimited. Provider terms, quotas, rate limits, attribution requirements and eligibility can change. The configured local counters are conservative safety limits and do not report the provider's exact remaining quota. When a local safety limit is reached, requests stop until the configured window resets.

## Network and secrets

All provider endpoints use HTTPS. Timeouts, bounded retries, malformed-response handling and cache TTLs are applied centrally. No API secret belongs in Android resources, `BuildConfig`, source control or the APK. NASA keys, if needed later, must remain behind protected backend configuration; the public `DEMO_KEY` is for development/testing only and remains subject to NASA limits.

Open Library requests include a descriptive User-Agent. Book metadata and cover discovery are supported; copyrighted book content is not downloaded or redistributed. Weather attribution comes from Open-Meteo, and currency responses are labeled reference rates rather than guaranteed transaction rates.

## Local-only Mode

When enabled, the registry returns a clear offline/unavailable result before any external provider availability check or network request. It does not retry through another cloud provider and does not send location or conversation content externally. Existing local Android commands continue to work.

## Adding a future provider

Add a provider implementing `IntegrationProvider`, a mockable transport/parser test, an explicit allowlist decision, documented terms and quota configuration, cache behavior, attribution/privacy review, and assistant intent tests. Do not add paid fallback behavior.
