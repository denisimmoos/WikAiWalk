---
name: branches
description: Which branch work goes to in WikAiWalk, how a version reaches main, how versions are numbered, and what must never be deleted. Read it before a merge, a push, a new version or deleting a branch.
---
# Branches and versions

- `development` holds the newest state. Every change gets there through a pull request, when its checks are green **and Denis, after trying it, has said that it is good**. Until then the pull request stays open and says so.
- `main` holds released versions. It only moves forward to a commit of `development`, and only when Denis releases a version. A yes to `development` is not a yes to `main`.
- Work branches start from an up-to-date `development`. While newer versions wait for Denis, start from the newest of them instead, so that the next test app holds everything that Denis already has. The pull request says which others it contains.
- A new cloud session shows `main`, with old code and old skills. Fetch `development` first.
- Only a guide in `docs/guides` may be corrected on `development` directly. Installed apps open the guides there, so a correction shows at once.

## Never

- Force a push, or rewrite `main` or `development`.
- Delete or rename `main`, `development` or a file in `docs/guides`.
- Delete any other branch before listing what would go, with the commits that are nowhere else, and a clear yes from Denis.

## Versions

- Each version that Denis gets has its own number: `versionName` goes up by 0.1 for something new and by 0.0.1 for a fix, `versionCode` always goes up. Both are in `app/build.gradle.kts`.
- Android refuses an app with a lower `versionCode` than the installed one. When several sessions build at the same time, look at all open pull requests, take a number above the highest and tell the others.
- Denis gets WikAiWalk-test in the chat, with a test plan, and the normal app once that version has been tested thoroughly. See the skill `test-plans`. GitHub offers no APK, neither as a release nor as a file of the checks.
- An APK must have the same key as the version on the phone. With another key, Android refuses the update, and removing the old app loses profiles and keys. The key of the test app is kept outside the repository, see `android-build`. The key of the normal app on Denis's phone may be another one: never promise that a normal APK installs over it.
