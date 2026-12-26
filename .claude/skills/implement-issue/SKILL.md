---
name: implement-issue
description: How to work on a WikAiWalk issue from start to finish. Use when asked to implement, continue or pick the next issue, or to fix a bug in this repository.
---
# Implement an issue

1. **Pick.** Take the issue named by Denis, otherwise the first by the order in `github-issues`, then the lowest open step in `docs/PLAN.md` whose dependencies are closed. Check for open bugs labelled `stability` first.
2. **Read.** The issue with its comments, the requirements it names, and the skill for its area: `wikipedia-api`, `story-playback`, `ai-stories` or `app-screens`.
3. **Branch.** `step-<number>-<short-name>` from an up-to-date `development`. Pull requests go to `development`.
4. **Test first.** Turn each line under "Done when" into a test where a machine can check it. Put the logic in `core`.
5. **Build the smallest version** that meets "Done when". Leave out options the issue does not name. Note ideas as new issues.
6. **Break it.** Try the rows of the failure table in `docs/ARCHITECTURE.md` that touch this step.
7. **Make it easier.** Go through the change as its user, with the skill `easier-for-users`.
8. **Check.** Run the commands in the skill `android-build`. All of them pass, without skipped tests or new warnings.
9. **Hand over.** Read `privacy`, then commit and push the branch. Open a pull request to `development` and merge it when its checks are green, see `branches`. State what was tested, what was not, and which lines need a real phone.

An issue is finished when every line under "Done when" is true. Lines that need a real phone stay open until someone has done them on one. Never tick them from an emulator or from reading the code.
