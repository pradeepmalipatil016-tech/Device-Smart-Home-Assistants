# Supabase setup guide

## Local Android setup

1. In Supabase Dashboard, open the ScrollLess-Backend project and copy the Project URL and publishable key from the Connect/API panel.
2. Add `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` to `local.properties` in the Android project.
3. Confirm that `local.properties` is ignored by Git.
4. Enable Email provider in Authentication > Providers. Decide whether Confirm email remains enabled; the app handles both outcomes, but an unconfirmed user cannot log in until confirmation.
5. Add `scrollless://auth-callback` to Authentication > URL Configuration > Redirect URLs. This must be an exact allowed redirect URL.
6. Run the unit tests and debug build.
7. On an emulator or device, manually test registration, email confirmation, login, session restoration after process restart, and logout. Tapping the confirmation link should open ScrollLess, import the Supabase session, and return to Home.

## Dashboard work still required

- Review Authentication URL configuration and email templates.
- Keep email confirmation enabled. The Android app registers `scrollless://auth-callback` as a browsable deep link and passes that same URI as the signup `redirectTo` value.
- Apply `supabase/migrations/0001_user_profiles.sql` only after reviewing it. Its
  `security definer` trigger creates a minimal profile automatically when
  Supabase Auth creates a user; do not create profiles manually with the SQL
  Editor or put service-role credentials in the app.
- Verify the migration's RLS policy with two test accounts: each account can read/update only its own profile.
- Keep service-role and database credentials server-side; do not add them to `local.properties` or the APK.
- Configure an authenticated Edge Function gateway before enabling production n8n calls. Do not deploy it automatically from this repository.
- Add monitoring, rate limits, retention, and backup policies appropriate to the production plan.

## Validation boundary

The repository can validate local configuration and offline auth failure behavior. It cannot verify the real project, RLS, email delivery, or Edge Function until the project values and Dashboard configuration are supplied.
