---
name: duplicate-code
description: Find copied code in WikAiWalk and bring it into one place without changing what the app does. Use for a cleanup, before adding code that looks like code elsewhere, and in reviews.
---
# Duplicate code

One place for each behaviour, so that a fix can't miss a forgotten copy.

## Look here first

- Buttons, stars and small texts: `ui/Controls.kt`. Messages and questions: `ui/Message.kt`. Dates: `ui/Dates.kt`.
- Rows and pages of the settings: `settings/SettingParts.kt`, `settings/SettingRows.kt`. Long lists with a search: `settings/ListSearch.kt`.
- Rows with a place: `PlaceItem` in `wiki/NearbySection.kt`.
- Saved files and answers of services: `storage/Saved.kt` in `core`. Files that may be gone: `tryFile` there, and `attempt` in the app's `storage` for everything that belongs to other apps.
- A question to a service with a key: `askService` and `refusal` in `ai/Service.kt`. Errors of services: `AiProblem.of`.
- Services of Android and the tap on a notification: `ui/Services.kt`. Drawing a postcard: `canDraw`. Small texts in `core`: `Texts.kt`.

## Find

```
python3 .claude/skills/duplicate-code/scripts/dups.py              # all pairs with 6 or more equal lines
python3 .claude/skills/duplicate-code/scripts/dups.py A.kt B.kt    # where they are, for one pair
```

It only finds equal lines. The same rule written twice in other words shows only when reading.

## May stay

- A few equal lines that follow different rules and only look alike today
- Similar tests, when each is easier to read on its own

## Remove

1. Is there a test for what the user gets, on each copy? Otherwise write it first. It passes with the old code.
2. Move the code next to what it serves. No other change in the same step.
3. Delete what nobody uses any more.
4. Run the tests of what was touched, then the script again.
