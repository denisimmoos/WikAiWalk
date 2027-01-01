---
name: wish-to-version
description: The way from a wish of Denis to a version in development, with mockup, test app, review, fixes and merge, and who decides what. Use when Denis wishes something new, when a test app is planned, when Denis reports a test, and before a merge.
---
# From a wish to a version

| Step | What | Goes on when |
|---|---|---|
| 1. Wish | Say how you read it. Look for what makes it easier, see `easier-for-users` | It is clear. Ask only about a choice |
| 2. Mockup | Everything new that can be seen, see `app-screens` | Denis says OK |
| 3. Build | See `implement-issue`. The decision goes into `docs/REQUIREMENTS.md`, marked "(Denis)" | All checks are green |
| 4. Test app | One for everything that is ready, with a plan, see `test-plans` | Denis has tried it |
| 5. Report | Write down what Denis says, see `keep-reviews`. Fix what was found | Nothing is open |
| 6. Review and fix | The whole app after big changes, see `android-review` | Everything found is fixed |
| 7. Second review | Only for what the fixes have broken. Fix again | Nothing new is found |
| 8. New test app | If the app has changed since step 4. Say what is different | Denis says that it is good |
| 9. Merge | Into `development`, see `branches` | |

A small fix needs no mockup and no second review. It still needs a test, a test app and Denis's yes.

## Who decides

- **Denis:** how the app looks and behaves, what costs money, every merge, every release to `main`.
- **Claude, without asking:** bugs, tests, clean code. Tell it afterwards. A cleanup never takes a function away.
- "It went well" is the result of a test, not a yes to a merge. "Merge" is one. A yes counts for what Denis has seen, not for what came later.

## When several work at the same time

- One of them puts everything together into one test app. Two apps with different halves help nobody.
- The others hand over their branch and say what was tested and what wasn't.
- The pull request names the ones that it contains. After the merge, look what happened to each, and close what is left.

## What to tell Denis

Short: what is new, what to try first, what nobody has tried yet, and what you need. After a merge: what is in `development` now, and what is still open.
