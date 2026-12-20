# Nexus

Nexus is a lightweight native Android browser built with Kotlin, Jetpack Compose, and the system WebView (minSdk 24, targetSdk 35).

## Build

Open this project in Android Studio (JDK 17, Android SDK 35), or run `gradle assembleDebug` with Gradle 8.9+. GitHub Actions runs Android lint, unit tests, and creates debug and minified release APK artifacts. Release APKs are unsigned and ready for signing; no signing secrets are required.

## Current capabilities

- Edge-to-edge dark minimal browser UI with search/address entry, navigation, tabs counter, reload/stop, external app intents, and HTTPS-by-default address resolution.
- WebView content isolation defaults (file/content access and mixed content disabled), SSL errors fail closed, and known advertising/tracker host interception.
- Basic privacy controls for JavaScript, desktop user-agent, tracker blocking, and dark appearance, plus tracking-query cleanup and a panic data-clear action.
- Reader view, find-in-page entry point, and WebView MHTML snapshots.

Nexus intentionally does not silently accept invalid certificates. WebView behavior (including media playback and site compatibility) remains subject to Android System WebView version and individual site policy.
