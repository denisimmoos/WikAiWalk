---
name: test-plans
description: How to hand a version of WikAiWalk to Denis, as WikAiWalk-test with a short test plan, when the normal app is sent, and what to try on a real walk. Use whenever a version is sent, when asked what to test, before a test walk and when judging stability.
---
# A version to try

1. Raise the version, see `branches`. Run all tests, lint and the builds.
2. Look at every changed screen in a picture, also with the largest font.
3. Write `docs/test-plans/YYYY-MM-DD-<version>.md`. Keep all plans, also the old ones (Denis, 1 January 2027), and add the new one to the table in `docs/reviews/README.md`. When Denis reports a result, write it there. A review of the app gets its own file in `docs/reviews`: what was found, what was tested, what was not.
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

## A real walk

For a big change to stories, tours, GPS or sound, and before a main release. At least 30 minutes with 5 stories or more. Pick from these for the plan:

1. Look at the list in different streets. Is the place in front of you near the top? Is one missing or in the wrong spot?
2. Tap a place, lock the phone and listen to the end.
3. Hold "Listen" for an automatic tour, and walk on with the screen off. Does the next story begin by itself, and does the guide speak only between two stories?
4. On the tour: pause, skip, tap another place, add time, then stop. Is the way right afterwards, and is the notification gone?
5. Pause, go on and repeat with the headphone buttons, then remove the headphones during a story.
6. Take a phone call during a story, and open the camera during another.
7. Switch on flight mode for 5 minutes, then off again.

Ask for the phone, the Android version, the app version and the battery before and after. For each story: right place, voice understood, played to the end.

A problem found on a walk becomes a bug with a test that fails before the fix, labelled `stability` if a story stopped, went silent or the app crashed. A real position never goes into this public repository: use another town with the same problem.

## The message

What is new, in the words of someone who uses the app. Then what was not tried, and that nothing is merged before Denis says that it is good. Then, if there are any, up to three ideas from the skill `easier-for-users`.
