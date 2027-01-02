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
python3 tools/check-android-12.py   # calls in core that Android 12 doesn't have; build first
./gradlew :app:assembleDebug         # the plain APK, only for work on this computer
./gradlew :app:assembleRelease       # the small APK, shrunk with R8 and app/shrink.pro
./gradlew :app:assembleTrial         # the same as "WikAiWalk-test", which installs next to it
```

## Set-up on a machine without Android Studio

- JDK 21 or newer. Gradle needs only 17, but the tests on simulated Android 17 (Robolectric) need 21.
- Android command line tools from `dl.google.com`, then `sdkmanager` for `platforms;android-37.2` and `build-tools;36.0.0`. The numbers follow `compileSdk` and `compileSdkMinor`. Set `ANDROID_HOME`. Never commit `local.properties`.
- An APK for Denis needs the key of the test app before. It is in the project's shared files, never in the repository. Copy it to `~/.android/debug.keystore` before the build, otherwise Gradle makes a new one and Android refuses the update. Without access to it, tell Denis before building.
- In a Claude cloud session the `JAVA_TOOL_OPTIONS` variable already holds the proxy settings. Keep it.
- Maven Central often answers with 404 or 429 on GitHub and in Claude cloud sessions. `mavenCentralMirror` in `gradle.properties` is therefore asked first, by Gradle and by Robolectric.

## Checks on GitHub

`.github/workflows/checks.yml` runs the same commands for every pull request and every change on `development` and `main`. When only texts change (`*.md`, `.claude`, `docs`), nothing runs, and nobody waits for it (Denis, 1 January 2027). It offers no APK. `emulators.yml` uses the app on emulators, see `emulator-testing`. `security.yml` looks for risky code, unsafe libraries and keys after each change on `development` and every Monday. Dependabot proposes new library versions every week in one pull request; merge it only with green checks, and after trying the small APK, see `emulator-testing`.

## Rules

- Versions live only in `gradle/libs.versions.toml`. Look up the current stable version online before adding or raising one; memory is out of date. No alpha, beta or snapshot versions.
- Before adding a library, check whether Android or Kotlin already does it. Name the reason in the commit.
- Commit the Gradle wrapper. Never commit keystores, keys or passwords.
- When a build fails, read the first error, not the last one. Don't switch off lint rules or tests to get a green build.
- The full tests want the computer for themselves. Next to an emulator they get slow, and tests with the real clock can fail.
- The app's size: shorter names and leftover library files save almost nothing. Reading names through Play services would save 6 MB, but not work on every phone.
