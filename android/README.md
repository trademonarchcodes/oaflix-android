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
