---
name: test-plans
description: How to hand a version of WikAiWalk to Denis, as WikAiWalk-test with a short test plan, and when the normal app is sent. Use whenever a version is sent, or when asked what to test.
---
# A version to try

1. Raise the version, see `branches`. Run all tests, lint and the builds.
2. Look at every changed screen in a picture, also with the largest font.
3. Write `docs/test-plans/YYYY-MM-DD-<version>.md`.
4. Pack the APK: `tools/pack-apk.sh <built APK> <file to send>`. It makes it 4 percent smaller and takes 3 minutes.
5. Check that it has the key of the test app before: `apksigner verify --print-certs`.
6. Send it in the chat, as `WikAiWalk-<version>-test.apk`. That one may go out early, and says what isn't tested yet. When everything has been tested thoroughly, the normal app follows, `WikAiWalk-<version>.apk` (Denis, 31 December 2026). No debug APK, it is too large for Denis. Never put an APK into the repository or on GitHub.

| APK | Command | For |
|---|---|---|
| WikAiWalk | `./gradlew :app:assembleRelease` | Every day. It installs over the version before only with the same key, see `branches`. A backup with photos comes first |
| WikAiWalk-test | `./gradlew :app:assembleTrial` | Trying something new next to the normal app. It has a yellow icon and its own profiles and keys. A backup of the normal app can be imported |

Both are shrunk. Nothing in one app may depend on the other, so names that Android shares between apps begin with `${applicationId}`. Keep the files small. One of 42 MB couldn't be opened from the chat.

## The plan

- At most 6 numbered steps, in the order Denis can do them. Each: where to tap, with the words of the app, and what should happen.
- What is new comes first. Name what needs a walk, a key or time.
- No steps for what the automatic tests already show.
- When Denis reported a problem, the first step checks that it is gone.

## The message

What is new, in the words of someone who uses the app. Then what was not tried, and that nothing is merged before Denis says that it is good. Then, if there are any, up to three ideas from the skill `easier-for-users`.
