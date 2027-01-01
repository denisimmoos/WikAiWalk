---
name: keep-reviews
description: Every review and every test plan of WikAiWalk is kept in the repository, with an index and what Denis reported. Use after any review or check of the app, when writing a test plan, when Denis reports how a test went, and before deleting anything in docs.
---
# Reviews and test plans stay in the repository

Denis wants all of them there, old and new (1 January 2027). A report only in the chat, in a document or in a pull request is not enough.

| What | Where |
|---|---|
| Review | `docs/reviews/YYYY-MM-DD-<version>-<topic>.md` |
| Test plan | `docs/test-plans/YYYY-MM-DD-<version>.md`, its steps as in `test-plans` |
| Index of both, and what Denis reported | `docs/reviews/README.md` |

## A review

Any check of the app counts: the whole code, one function, battery, texts, security. One that found nothing counts too.

1. First line below the title: date, version, and the source, such as the pull request.
2. **Found and fixed:** what the user would have noticed, one point each. Say which version has the fix.
3. **Not fixed**, if something is left: what, and why.
4. **Tested:** what really ran, and its result. A test that failed is named too.
5. **Not tested:** for example a phone, a real key, a walk. Never leave this part out.

Write only what was really found and tested. Don't guess what an old review did.

## The index

- Add each new file to its table in the same pull request, newest first. The number of plans stands above their table.
- When Denis reports a result, write it beside the plan of that version, short, and say which version fixed a problem. Nothing reported: leave it empty. That doesn't mean "passed".

## Never

- Delete or shorten an old review or plan, also not in a cleanup or after a release. A mistake in one is corrected, with a note.
- Replace the plan of a version that Denis already has. The next version gets its own.
- Put in anything private. The repository is public: read `privacy`. No links that only Denis can open, no places where Denis was, no words from the chat about anything but the app.
