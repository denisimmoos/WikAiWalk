---
name: test-plans
description: How to hand a version of WikAiWalk to Denis, with a small APK, a debug APK and a short test plan. Use whenever a version is sent, or when asked what to test.
---
# A version to try

1. Raise the version, see `branches`. Run all tests, lint and both builds.
2. Look at every changed screen in a picture, also with the largest font.
3. Write `docs/test-plans/YYYY-MM-DD-<version>.md`.
4. Check that both APKs have the test key of the version before: `apksigner verify --print-certs`.
5. Send both files in the chat, the small one first. Never put an APK into the repository or on GitHub.

| APK | Command | For |
|---|---|---|
| Small | `./gradlew :app:assembleRelease` | Every day |
| Debug | `./gradlew :app:assembleDebug` | To find out if shrinking causes a problem, and for reports of crashes |

Each installs over the other and keeps profiles and keys. Keep the files small. One of 42 MB couldn't be opened from the chat.

## The plan

- At most 6 numbered steps, in the order Denis can do them. Each: where to tap, with the words of the app, and what should happen.
- What is new comes first. Name what needs a walk, a key or time.
- No steps for what the automatic tests already show.

## The message

What is new, in the words of someone who uses the app. Then what was not tried. Then, if there are any, up to three ideas from the skill `easier-for-users`.
