---
name: android-review
description: Checklist for reviewing WikAiWalk code, with what differs between Android 12 and 17 and what has already gone wrong here. Use for a code review, a new feature or when looking for the cause of a bug.
---
# Review

Ask for each point: does the change touch it, and is it right on Android 12, 14 and 17?

## Android

- **Sound in the background** (17): silent without an error, unless a foreground service runs that was started while the app was visible.
- **Foreground services** (14): each has its type, and is started only while the app is visible. A refused start is caught.
- **Location:** approximate only, off, or taken away while the app runs. Accuracy and age count.
- **Notifications** (13): can be refused. The story still plays.
- **Phone turned, large font, TalkBack, small screen.** Orientation can't be locked on large screens (16).
- **Android ends the app** at any time. What the user has chosen is saved before that.

## This app

- Money: every paid request asks its `Allowance` first, and is counted also when the answer can't be used. Nothing is asked for when its result can't be used anyway, for example without an AI key.
- A late answer must not change the card of another place. Cancel the old job.
- `CancellationException` is always passed on.
- Saved files: new fields have defaults, removed names of constants are handled, and a broken file doesn't stop the app. Whatever the user has made is copied before it is replaced.
- Nothing slow on the thread that draws.
- Words are compared as whole words, in every language that the list has.
- Text for the user says what happened and what to do. Never a key, never a raw exception.
- A failure has its row in the table of `docs/ARCHITECTURE.md` and its test in `docs/FAILURE_TESTS.md`.

## Result

Fix bugs right away, each with a test that fails before. Ask Denis only when it is a choice about how the app should behave. Say what was checked and what was not.
