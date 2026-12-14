# Secure n8n backend gateway requirements

Preferred deployment:

`Android -> authenticated Supabase Edge Function (or equivalent gateway) -> private n8n -> external services`

## Gateway contract

`POST /v1/workflows/execute`

Headers: `Authorization: Bearer <user session token>`, `Idempotency-Key: <unique request key>`, and `Content-Type: application/json`.

```json
{
  "workflowId": "daily_schedule_briefing",
  "payload": {},
  "requiresConfirmation": true
}
```

The gateway must validate the JWT, workflow ID, JSON schema, payload size, user ownership, confirmation requirements, and idempotency key against a server-side registry. It must reject arbitrary URLs and unknown workflow IDs.

## n8n requirements

- Store n8n credentials and webhook secrets only in the gateway/n8n secret manager.
- Keep n8n private or protected by gateway authentication; do not publish unrestricted webhooks.
- Attach the authenticated user ID and idempotency key to every execution.
- Enforce rate limits, audit logging, payload redaction, and retention limits.
- Deduplicate retry-safe workflows by idempotency key; do not retry non-idempotent workflows.
- Return structured, bounded results without credentials or unnecessary private data.
- Keep native Android actions in the Android permission and confirmation system.

## Supabase Edge Function checklist

1. Verify the Supabase JWT and resolve the user ID.
2. Reject unauthorised users and unknown workflow IDs.
3. Validate the JSON schema, confirmation state, and idempotency key.
4. Reserve the idempotency key atomically.
5. Invoke private n8n with server-side credentials.
6. Persist an execution audit record without sensitive payloads.
7. Return the structured state and execution ID.

No real credentials, webhook URLs, or production workflow IDs belong in this repository.
