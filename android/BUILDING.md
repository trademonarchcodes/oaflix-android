# Building OAFLIX for Android

The native Android project lives in this directory. GitHub Actions builds a debug APK on pushes to `android/**` and uploads it as a short-lived workflow artifact. Production distribution requires a permanent release signing key and signed release workflow; never commit the keystore or passwords to this repository.
