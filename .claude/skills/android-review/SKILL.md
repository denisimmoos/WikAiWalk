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
- **Newer Java in `core`.** Lint looks only at `app`, and the tests run on a newer Java. `readNBytes` passed both and would have ended the app on Android 12. `tools/check-android-12.py` finds such calls, after the classes were built.
- **Jobs of Android** that run at the same time must not share one place in memory.
- **Sharing:** Android advises against mixing pictures and sound in one share. Some chat apps are said to drop or repeat a text sent with several pictures.

## This app

- Money: every paid request asks its `Allowance` first, and is counted also when the answer can't be used. Nothing is asked for when its result can't be used anyway, for example without an AI key.
- A late answer must not change the card of another place. Cancel the old job.
- `CancellationException` is always passed on.
- **Replace only when the new is complete.** An update that breaks off keeps the old map, pictures and texts.
- **"Could not be read" is not "not there".** After a failed read nothing is written over the file. A cloud folder that shows only some files is not a reason to delete.
- **A full phone** gets its own message. A change that couldn't be saved doesn't look saved, and no half files stay.
- **One bad item** doesn't stop the good ones after it, and the user hears how many are missing.
- **After "Stop"** no work from before goes on, and nothing more is paid for. Starting again doesn't pay twice.
- **Work that starts by itself** survives every failure and has an end. Otherwise the app ends again at each start, or one task holds up all others.
- **Files from others**, such as a shared profile, are checked before use. Nothing from them becomes part of an address unchecked: a made-up language code could have sent the position to a foreign server.
- **"Only add what's missing"** also adds what is missing inside something that is here: a star, a story, a lost key.
- **A message is true.** "Saved" only when it is there, "no internet" only without internet.
- Saved files: new fields have defaults, removed names of constants are handled, and a broken file doesn't stop the app. Whatever the user has made is copied before it is replaced.
- Nothing slow on the thread that draws.
- Words are compared as whole words, in every language that the list has.
- Text for the user says what happened and what to do. Never a key, never a raw exception.
- A failure has its row in the table of `docs/ARCHITECTURE.md` and its test in `docs/FAILURE_TESTS.md`.

## How

- Read the way through the whole app, not only the changed lines. What meets what: import with stars, languages with pins, budget with the month of the service.
- **Review the fixes too** as if someone else had written them. The third review found mistakes in the fix of the second.
- **Write it down** in `docs/reviews`, see `keep-reviews`. A review isn't finished before that.
- Compare the privacy page, the README, the texts and `docs` with what the app does now.
- A crash that can't be repeated: say what was tried, ask Denis which tap was the last, and don't search without end.

## Result

Fix bugs right away, each with a test that fails before. Ask Denis only when it is a choice about how the app should behave. Say what was checked and what was not.
