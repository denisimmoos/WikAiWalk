---
name: backups-and-data
description: How WikAiWalk keeps what the user has made, covering the backup folder, what belongs into a backup, import, updates and reinstalling. Use for new saved data, changes to saved files, backups, import, sharing or keys, and before a version with a changed format.
---
# Backups and the user's data

How it works is in `docs/ARCHITECTURE.md`, "How sharing and backups work". The wishes are points 41 to 44 and 57 of `docs/REQUIREMENTS.md`.

## Decided by Denis

- Backups go into `Documents/WikAiWalk`. The app makes it by itself, without a step in the setup. The page always says which folder is used. A folder that the user has chosen stays.
- "Include photos" is off at first. An import never removes a photo.
- On a new phone, a backup is taken over completely, without a question.

A backup always has a password, because it holds the keys. Shared profiles never hold a key.

## What is in it

Settings with profiles and budgets, keys, stars and "Heard", names of places, and the list of saved areas. Tours, and photos with their sounds, each only with a switch of its own.

Not in it: what can be loaded or written again (stories, map, pictures of an area), what was used this month, and the yes to the terms.

**New data that the user has made belongs into it**, in the same change:

1. A field in `Shared.Everything` with a default, so that older backups still open.
2. Both ways of the import: "replace everything" and "only add what's missing".
3. A test that writes, reads and compares it, and one with a backup that lacks the field.
4. The privacy page and the text on the backup page, if they name what is inside.

## Nothing gets lost

- **Update.** A new version reads the files of all older ones. A new field has a default, a renamed one is still read by its old name.
- **A file that can't be read** is never written over, see `SafeStore`. What is broken is kept as a copy.
- **A full phone:** changes wait, and a message says so.
- **Import.** Read everything and check it before anything changes. Keys first, all or none.
- **Tidying up.** Delete an older backup only after the new one was read back, and only files that this installation has written. A cloud folder can show only a part of its files for a while.
- **Two jobs at once**, such as a backup by hand and the daily one, must not lose a photo.

## A new installation

Android deletes everything in the app, but not `Documents/WikAiWalk`. It hides the old files there from the new app. The user opens them through the list of files, and the app no longer tidies them up. An APK with another key forces this, see `branches`. So before it: a backup with photos, and the password known. Nobody can open a backup without its password.

Android's own backup is off on purpose. Nothing leaves the phone without the user.

## Not seen by tests

A real cloud folder, a daily backup overnight, and a new installation on a real phone. Put them into the test plan when something changes here.
