---
name: wish-to-version
description: The way from a wish of Denis, an issue or a bug to a version in development, with mockup, building, test app, review, fixes and merge, and who decides what. Use when Denis wishes something new, when asked to implement, continue or pick the next issue or to fix a bug, when Denis reports a test, and before a merge.
---
# From a wish to a version

| Step | What | Goes on when |
|---|---|---|
| 1. Wish or issue | Say how you read it. Without a wish, take the first open issue, see `github-issues` | It is clear. Ask only about a choice |
| 2. Mockup | For a new screen, button or gesture, see `app-screens`. Build what it shows | Denis says OK |
| 3. Build | See below. The decision goes into `docs/REQUIREMENTS.md`, marked "(Denis)" | All checks are green |
| 4. Test app | One for everything that is ready, with a plan, see `test-plans` | Denis has tried it |
| 5. Report | Write down what Denis says, see `keep-reviews`. Fix what was found | Nothing is open |
| 6. Review and fix | The whole app after big changes, see `android-review` | Everything found is fixed |
| 7. Second review | Only for what the fixes have broken. Fix again | Nothing new is found |
| 8. New test app | If the app has changed since step 4. Say what is different | Denis says that it is good |
| 9. Merge | Into `development`, see `branches` | |

A small fix needs no mockup and no second review. It still needs a test and a test app.

## Build

1. **Read** the issue with its comments, the requirements it names, and the skill for its area, see the table in `CLAUDE.md`. `docs/PLAN.md` is the plan of the first version and no longer gives the order.
2. **Branch.** `step-<number>-<short-name>` for an issue. Where it starts is in `branches`.
3. **Test first.** Turn each line under "Done when" into a test where a machine can check it.
4. **Build the smallest version** that meets "Done when". Leave out options that nobody has asked for. Note ideas as new issues.
5. **Break it.** Try the rows of the failure table in `docs/ARCHITECTURE.md` that touch this step.
6. **Make it easier.** Go through the change as its user, with the skill `easier-for-users`.
7. **Check.** Run the commands in the skill `android-build`. All of them pass, without skipped tests or new warnings.
8. **Hand over.** Read `privacy`, then commit, push and open a pull request to `development`. State what was tested, what was not, and which lines need a real phone.

Keep your eyes open for errors on the way, also in code that is not part of the task.

When an issue is finished is in `github-issues`.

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
