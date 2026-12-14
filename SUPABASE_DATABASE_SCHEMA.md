# Proposed Supabase database schema

Room remains the local source of truth for offline assistant work. Supabase is an optional synchronisation target. No Room entities exist in the current Milestone 1 source, so only the unambiguous user profile table is proposed now.

The Android `CloudSyncRepository` boundary is intentionally present without a concrete sync implementation. This prevents cloud code from inventing mappings for entities that do not yet exist locally.

## `public.user_profiles`

| Column | Type | Rules |
|---|---|---|
| `id` | `uuid` | Primary key; references `auth.users(id)`; cascade on account deletion |
| `display_name` | `text` | Optional |
| `created_at` | `timestamptz` | Defaults to `now()` |
| `updated_at` | `timestamptz` | Defaults to `now()` |

RLS is enabled and every policy requires `auth.uid() = id`. There is no anonymous/private-data policy. Conversations, messages, memories, tasks, reminders, notes, preferences, and automation history are deferred until their local Room models and sync/conflict rules exist.

## Sync rules for future tables

- Use a stable UUID generated locally for records that may be created offline.
- Include `user_id`, `created_at`, `updated_at`, and a tombstone/deletion strategy before syncing.
- Upsert by stable record ID, never by display text or timestamps alone.
- Pull remote changes before pushing where possible; retain local data on failure.
- Define per-entity conflict resolution and audit requirements before adding a table.
