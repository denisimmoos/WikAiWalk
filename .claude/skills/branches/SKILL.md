---
name: branches
description: Which branch work goes to in WikAiWalk, how a version reaches main, how versions are numbered, and what must never be deleted. Read it before a merge, a push, a new version or deleting a branch.
---
# Branches and versions

- `development` holds the newest state. Every change gets there through a pull request, when its checks are green. Denis has approved that for good.
- `main` holds released versions. It only moves forward to a commit of `development`, and only when Denis releases a version.
- Work branches start from an up-to-date `development`.
- Only a guide in `docs/guides` may be corrected on `development` directly. Installed apps open the guides there, so a correction shows at once.

## Never

- Force a push, or rewrite `main` or `development`.
- Delete or rename `main`, `development` or a file in `docs/guides`.
- Delete any other branch before listing what would go, with the commits that are nowhere else, and a clear yes from Denis.

## Versions

- Each version that Denis gets has its own number: `versionName` goes up by 0.1 for something new and by 0.0.1 for a fix, `versionCode` always by one. Both are in `app/build.gradle.kts`.
- Denis gets two small APKs in the chat, the normal app and WikAiWalk-test, with a test plan. See the skill `test-plans`. GitHub offers no APK, neither as a release nor as a file of the checks.
- Both APKs are signed with the same key as the versions on the phone. With another key, Android refuses the update, and removing the old app loses profiles and keys. Tell Denis before sending such an APK.
