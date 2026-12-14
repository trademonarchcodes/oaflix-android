# OAFLIX Android

A standalone native Android app built with Kotlin and Jetpack Compose. It does not load the OAFLIX website or use a WebView. The website is only a distribution surface; the app talks directly to the OAFLIX Supabase backend for authentication and catalogue data.

## Build
- Android Studio / Gradle
- JDK 17
- Android SDK 35

Run from this directory:
`gradle assembleDebug`

APK output:
`app/build/outputs/apk/debug/app-debug.apk`

## Package identity
- Application ID: `com.devlyon.oaflix`
- Initial version: `1.0.0 (1)`

## Updates
The in-app update channel will use GitHub Releases. A production release must be signed with one permanent private keystore. Never change or lose that keystore after distributing the first signed release, or Android will reject future updates. Do not commit keystore files or passwords. Configure GitHub Actions secrets before publishing signed releases.

The initial CI workflow produces a debug APK artifact for device testing. A debug APK is not the production update channel.

## Production release signing

The first public APK must be signed with a permanent keystore. Keep the keystore and passwords in a secure password manager and an encrypted backup. Never commit them or paste them into chat.

Create a keystore on a trusted computer:

`keytool -genkeypair -v -keystore oaflix-release.jks -alias oaflix -keyalg RSA -keysize 4096 -validity 10000`

Create the Base64 value:
- macOS/Linux: `base64 -w 0 oaflix-release.jks` (on macOS, use `base64 oaflix-release.jks | tr -d '\\n'`)
- Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("oaflix-release.jks"))`

In GitHub, open Settings → Secrets and variables → Actions and add these repository secrets:
- `ANDROID_KEYSTORE_BASE64`: the Base64 output
- `ANDROID_KEYSTORE_PASSWORD`: keystore password
- `ANDROID_KEY_ALIAS`: `oaflix` (or the alias you selected)
- `ANDROID_KEY_PASSWORD`: key password

Then open Actions → **OAFLIX signed Android release** → Run workflow. Use a new version name and a strictly increasing version code for every release. The workflow signs the APK and publishes it as a GitHub Release; the app's update checker reads that release.

Do not lose the keystore. Android will reject future updates if they are signed with a different key. A debug APK already installed on a phone cannot be upgraded with the first release-signed APK; uninstall the debug build before installing the first public release.
