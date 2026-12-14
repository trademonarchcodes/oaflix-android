# Building OAFLIX for Android

The native Android project lives in this directory. GitHub Actions builds a debug APK on pushes to `android/**` and uploads it as a short-lived workflow artifact. This artifact is for testing only.

## Production release

Production distribution uses the **OAFLIX signed Android release** workflow in GitHub Actions. It requires four repository Actions secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. See [README.md](README.md#production-release-signing) for secure keystore creation and setup.

Never commit the keystore or passwords. Keep the original key in secure offline backups: every future APK update must use exactly the same signing key. Each release must use a higher Android version code. The workflow creates a GitHub Release with the signed APK, which is the source used by the in-app update checker.

The first signed release cannot update an already-installed debug-signed APK. Uninstall the debug test build before installing the first public signed build.
