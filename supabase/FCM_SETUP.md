# OAFLIX Firebase Cloud Messaging setup

The Android client configuration is committed separately for each application:

- Viewer: `android/app/google-services.json` for `com.devlyon.oaflix`
- Studio: `android/app/google-services.json` for `com.devlyon.oaflixstudio`

Both registrations belong to Firebase project `oaflix-646ed`. These files are Firebase client configuration, not service-account private keys.

## 1. Enable Firebase Cloud Messaging HTTP v1

1. Open Firebase Console and select project `oaflix-646ed`.
2. Open Project settings → Service accounts.
3. Generate a new private key for the Firebase service account. Keep the downloaded JSON private.
4. In Google Cloud Console for the same project, verify that the Firebase Cloud Messaging API is enabled and that the service account has permission to send FCM messages (the `Firebase Cloud Messaging API Admin` role includes the required `cloudmessaging.messages.create` permission).

Never put this service-account JSON in either Android project, GitHub, a release APK, or a chat message.

## 2. Configure Supabase Edge Function secrets

In Supabase Dashboard, open project `ucmjkynbsuwvaqtfzrcq` → Edge Functions → Secrets. Add:

- `FIREBASE_SERVICE_ACCOUNT_JSON`: the complete contents of the downloaded Firebase service-account JSON file, as one secret value.
- `OAFLIX_PUSH_WEBHOOK_SECRET`: a newly generated, high-entropy random secret (at least 32 random bytes).

Do not create a `SUPABASE_SERVICE_ROLE_KEY` secret manually. Supabase provides that server-side environment variable to Edge Functions. The function checks the webhook secret itself; JWT verification is disabled only for this private database-to-function endpoint.

## 3. Store the matching webhook values in Supabase Vault

Use the Supabase SQL Editor. Replace the placeholder with the exact same random secret used for `OAFLIX_PUSH_WEBHOOK_SECRET` in Edge Function secrets:

```sql
select vault.create_secret(
  'https://ucmjkynbsuwvaqtfzrcq.supabase.co',
  'oaflix_supabase_url'
);

select vault.create_secret(
  'PASTE_THE_SAME_RANDOM_WEBHOOK_SECRET_HERE',
  'oaflix_push_webhook_secret'
);
```

Do not commit the actual secret or put it in a migration. Vault encrypts the values; the database dispatcher reads them only when it needs to call the Edge Function.

After both values are saved, dispatch any queued events immediately:

```sql
select public.dispatch_oaflix_push_queue();
```

A Supabase Cron job also runs this dispatcher every minute. Future-dated Viewer releases remain queued until their release time.

## 4. Verify registrations and delivery without exposing tokens

After installing each production app, signing in, and allowing notifications, check registrations:

```sql
select app_id, user_id, created_at, updated_at, length(fcm_token) as token_length
from public.push_device_tokens
order by updated_at desc;
```

Check recent delivery state:

```sql
select app_id, notification_type, status, attempts, scheduled_for, dispatched_at, last_error
from public.push_notification_outbox
order by created_at desc
limit 50;
```

Do not select or export the raw `fcm_token` values for routine checks.

Expected outbox states are `pending`, `queued`, `processing`, `sent`, `skipped`, and `failed`. A skipped item can mean there is no registered device, a recipient preference is disabled, or a Viewer title is no longer published and approved.

## 5. Android permissions and delivery limitations

- Both apps request `POST_NOTIFICATIONS` on Android 13 and newer after authentication.
- Users can still deny the permission or disable notifications in Android settings.
- Normal background and closed-app delivery uses the Android system notification tray; foreground messages are rendered by each app's Firebase messaging service.
- A user force-stopping an app, disabling notifications, removing Google Play services, or having no network can prevent or delay delivery. FCM does not guarantee delivery in those conditions.
- Viewer push preferences are synced from the existing local settings to the user's Supabase preference rows when the device registers. Later preference changes are synced immediately.
- Studio push tokens and notifications are scoped to `app_id = 'studio'`; Viewer uses `app_id = 'viewer'`.

## 6. Production signing

The existing GitHub release workflows still require their existing signing secrets:

Viewer:
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Studio:
- `STUDIO_ANDROID_KEYSTORE_BASE64`
- `STUDIO_ANDROID_KEYSTORE_PASSWORD`
- `STUDIO_ANDROID_KEY_ALIAS`
- `STUDIO_ANDROID_KEY_PASSWORD`

FCM does not require or replace either app's Android signing key.
