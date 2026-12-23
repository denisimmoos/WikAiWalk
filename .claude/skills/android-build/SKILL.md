---
name: android-build
description: How to set up, build, test and check the WikAiWalk Android project. Use before running Gradle, changing versions or libraries, or when a build or the automatic checks on GitHub fail.
---
# Build and test

Correct this file in the same change whenever a command differs.

```
./gradlew :core:test                 # logic, takes seconds; run after every change
./gradlew :app:testDebugUnitTest     # Android parts with fakes
./gradlew lint
./gradlew :app:assembleDebug         # makes the installable APK
```

## Set-up on a machine without Android Studio

- JDK 21 or newer. Gradle needs only 17, but the tests on simulated Android 17 (Robolectric) need 21.
- Android command line tools from `dl.google.com`, then `sdkmanager` for `platforms;android-37.2` and `build-tools;36.0.0`. The numbers follow `compileSdk` and `compileSdkMinor`. Set `ANDROID_HOME`. Never commit `local.properties`.
- In a Claude cloud session the `JAVA_TOOL_OPTIONS` variable already holds the proxy settings. Keep it.
- In a Claude cloud session Maven Central often answers with 404 or 429. Put the mirror `https://maven-central.storage-download.googleapis.com/maven2` in front of it with an init script outside the repository (`./gradlew -I <file>`), and pass it to the tests as `robolectric.dependency.repo.url`. Don't add the mirror to the project.

## Checks on GitHub

`.github/workflows/checks.yml` runs the same four commands for every pull request and every change on `main`. The run page offers the installable app as `app-debug.apk`. Each run signs it with a new test key, so remove the old app from the phone before installing the next one.

## Rules

- Versions live only in `gradle/libs.versions.toml`. Look up the current stable version online before adding or raising one; memory is out of date. No alpha, beta or snapshot versions.
- Before adding a library, check whether Android or Kotlin already does it. Name the reason in the commit.
- Commit the Gradle wrapper. Never commit keystores, keys or passwords.
- When a build fails, read the first error, not the last one. Don't switch off lint rules or tests to get a green build.
