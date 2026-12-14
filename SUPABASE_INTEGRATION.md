# ScrollLess Supabase integration

## Implemented

- A single Hilt-provided `SupabaseClientProvider`, created lazily from `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY`.
- Stable supabase-kt 3.x modules: `auth-kt` and `functions-kt`, with Ktor Android engine and Kotlin serialization.
- Email/password registration, login, logout, current user ID, access-token access for the authenticated n8n gateway, session restoration, and `StateFlow` auth state.
- Forgot-password email requests with generic account-safe success messaging, password recovery deep-link routing, recovery-session validation, and authenticated password updates.
- Android `scrollless://auth-callback` handling for email confirmation and password recovery. The Supabase SDK imports the callback session; tokens are never logged or displayed.
- Authentication errors are converted into safe user-facing messages without logging credentials or server responses.
- Missing or invalid configuration leaves the app usable offline and reports a configuration failure only when a cloud operation is requested.
- Recovery links with missing payloads, provider errors, expired/invalid sessions, and repeated callback delivery are handled with safe user-facing errors.
- Local-only Mode blocks authentication and token dispatch before the Supabase client is accessed.
- `CloudSyncRepository` defines the future sync boundary; there is intentionally no fake production sync implementation before Room entities and conflict rules exist.
- The existing `ScrollLessAssistant` and `N8nWorkflowGateway` remain the only assistant/integration entry points.

## Configuration

Add these values to the local-only `local.properties` file:

```properties
SUPABASE_URL=https://your-project-ref.supabase.co
SUPABASE_PUBLISHABLE_KEY=your_publishable_key
```

Never add a service-role key, database password, or secret key. The values are build-time inputs and the publishable key is not an authorization substitute; authenticated database access still depends on RLS.

## Password recovery configuration

Add this exact URL to Supabase Dashboard → Authentication → URL Configuration → Redirect URLs:

```text
scrollless://auth-callback
```

The app passes the same URI to `resetPasswordForEmail()`. When the recovery link opens the app, Supabase Auth imports the recovery session and ScrollLess shows the new-password screen. The user must set a password of at least 8 characters and confirm it before the app signs out and returns to the login screen.

## Not claimed as live-tested

No live password-reset request, email delivery, emulator deep-link redirect, or new-password login is claimed by this repository until those flows are manually tested against the configured project. The Android unit tests use unavailable-client fakes and URI/state tests; they do not contact the project.

## n8n compatibility

The n8n gateway now receives its access token from the same Supabase auth repository. It still checks Local-only Mode before dispatch and never receives an n8n secret. The backend Edge Function and private n8n workflow remain separate deployment work.
