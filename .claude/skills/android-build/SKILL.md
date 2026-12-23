---
name: android-build
description: How to set up, build, test and check the WikAiWalk Android project. Use before running Gradle, changing versions or libraries, or when a build or the automatic checks on GitHub fail.
---
# Build and test

The project is created in step 1. Until then there is nothing to build. Correct this file in the same change whenever a command differs.

```
./gradlew :core:test                 # logic, takes seconds; run after every change
./gradlew :app:testDebugUnitTest     # Android parts with fakes
./gradlew lint
./gradlew :app:assembleDebug         # makes the installable APK
```

## Set-up on a machine without Android Studio

- JDK 17 or newer.
- Android command line tools from `dl.google.com`, then `sdkmanager` for the platform and build tools named in the project. Set `ANDROID_HOME`. Never commit `local.properties`.
- In a Claude cloud session the `JAVA_TOOL_OPTIONS` variable already holds the proxy settings. Keep it.

## Rules

- Versions live only in `gradle/libs.versions.toml`. Look up the current stable version online before adding or raising one; memory is out of date. No alpha, beta or snapshot versions.
- Before adding a library, check whether Android or Kotlin already does it. Name the reason in the commit.
- Commit the Gradle wrapper. Never commit keystores, keys or passwords.
- When a build fails, read the first error, not the last one. Don't switch off lint rules or tests to get a green build.
