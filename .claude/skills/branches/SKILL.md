---
name: branches
description: Which branch work goes to in WikAiWalk, how a version reaches main, how versions are numbered, and what must never be deleted. Read it before a merge, a push, a new version or deleting a branch.
---
# Branches and versions

- `development` holds the newest state. When a change may go there is in `CLAUDE.md`. Until then its pull request stays open and says so.
- `main` holds released versions. It only moves forward to a commit of `development`, and only when Denis releases a version. A yes to `development` is not a yes to `main`. Open a pull request from `development` to `main` for it, which starts the full tests on all Android versions, see `emulator-testing`. When they have passed, push `main` forward to that commit, without a merge commit.
- Work branches start from an up-to-date `development`. While newer versions wait for Denis, start from the newest of them instead, so that the next test app holds everything that Denis already has. The pull request says which others it contains.
- A new cloud session shows `main`, with old code and old skills. Fetch `development` first.

## Never

- Force a push, or rewrite `main` or `development`.
- Delete or rename `main` or `development`. The guides have the same rule, see `CLAUDE.md`.
- Delete any other branch before listing what would go, with the commits that are nowhere else, and a clear yes from Denis.

## Versions

- Each version that Denis gets has its own number: `versionName` goes up by 0.1 for something new and by 0.0.1 for a fix, `versionCode` always goes up. Both are in `app/build.gradle.kts`.
- Android refuses an app with a lower `versionCode` than the installed one. When several sessions build at the same time, look at all open pull requests, take a number above the highest and tell the others.
- How a version gets to Denis is in `test-plans`.
- An APK must have the same key as the version on the phone. With another key, Android refuses the update, and removing the old app loses profiles and keys. The key of the test app is kept outside the repository, see `android-build`. The key of the normal app on Denis's phone may be another one: never promise that a normal APK installs over it.
