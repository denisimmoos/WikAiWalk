---
name: implement-issue
description: How to work on a WikAiWalk issue from start to finish. Use when asked to implement, continue or pick the next issue, or to fix a bug in this repository.
---
# Implement an issue

1. **Pick.** Take what Denis has asked for, otherwise the first open issue by the order in `github-issues`. An issue that says "Only filed" waits for Denis's word. Check for open bugs labelled `stability` first. `docs/PLAN.md` is the plan of the first version and no longer gives the order.
2. **Read.** The issue with its comments, the requirements it names, and the skill for its area: `wikipedia-api`, `story-playback`, `tour-and-weather`, `photos-and-postcards`, `ai-stories`, `ask-questions`, `separate-profiles`, `backups-and-data` or `app-screens`.
3. **Branch.** `step-<number>-<short-name>` from an up-to-date `development`. When newer versions wait for Denis, start from the newest, see `branches`. Pull requests go to `development`.
4. **Mockup.** A new screen, button or gesture is drawn first, see `app-screens`. Build it after Denis's OK, and build what the mockup shows.
5. **Test first.** Turn each line under "Done when" into a test where a machine can check it. Put the logic in `core`.
6. **Build the smallest version** that meets "Done when". Leave out options the issue does not name. Note ideas as new issues.
7. **Break it.** Try the rows of the failure table in `docs/ARCHITECTURE.md` that touch this step.
8. **Make it easier.** Go through the change as its user, with the skill `easier-for-users`.
9. **Check.** Run the commands in the skill `android-build`. All of them pass, without skipped tests or new warnings. A new request to an outside service has been tried once with the real one, see `test-coverage`.
10. **Hand over.** Read `privacy`, then commit and push the branch. Open a pull request to `development` and send the test app, see `test-plans`. Merge only when the checks are green and Denis has said that it is good. State what was tested, what was not, and which lines need a real phone.

Keep your eyes open for errors on the way, also in code that is not part of the issue.

An issue is finished when every line under "Done when" is true. Lines that need a real phone stay open until someone has done them on one. Never tick them from an emulator or from reading the code.
