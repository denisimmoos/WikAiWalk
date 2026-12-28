---
name: test-plans
description: How to hand a version of WikAiWalk to Denis, as the normal app and as WikAiWalk-test, with a short test plan. Use whenever a version is sent, or when asked what to test.
---
# A version to try

1. Raise the version, see `branches`. Run all tests, lint and both builds.
2. Look at every changed screen in a picture, also with the largest font.
3. Write `docs/test-plans/YYYY-MM-DD-<version>.md`.
4. Pack both APKs: `tools/pack-apk.sh <built APK> <file to send>`. It makes them 4 percent smaller, takes 3 minutes each, and both can run at the same time.
5. Check that both APKs have the test key of the version before: `apksigner verify --print-certs`.
6. Send both files in the chat, as `WikAiWalk-<version>.apk` and `WikAiWalk-<version>-test.apk`. No debug APK, it is too large for Denis. Never put an APK into the repository or on GitHub.

| APK | Command | For |
|---|---|---|
| WikAiWalk | `./gradlew :app:assembleRelease` | Every day. It installs over the version before and keeps profiles and keys |
| WikAiWalk-test | `./gradlew :app:assembleTrial` | Trying something new next to the normal app. It has a yellow icon and its own profiles and keys |

Both are shrunk. Nothing in one app may depend on the other, so names that Android shares between apps begin with `${applicationId}`. Keep the files small. One of 42 MB couldn't be opened from the chat.

## The plan

- At most 6 numbered steps, in the order Denis can do them. Each: where to tap, with the words of the app, and what should happen.
- What is new comes first. Name what needs a walk, a key or time.
- No steps for what the automatic tests already show.

## The message

What is new, in the words of someone who uses the app. Then what was not tried. Then, if there are any, up to three ideas from the skill `easier-for-users`.
