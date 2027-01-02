---
name: keep-reviews
description: Every review, every test plan and every mockup of WikAiWalk goes into the repository, mockups as pictures and never as a link to Claude. Use after any review or check of the app, when writing a test plan, after drawing or changing a mockup, before a merge or a release, when Denis reports how a test went, and before deleting anything in docs.
---
# Reviews, test plans and mockups stay in the repository

Denis wants all of them there, old and new (1 and 2 January 2027), without being asked each time: in the same pull request as the change, first in `development`, and in `main` with the next release. Reviews and test plans are text, as `.md`. Only the mockups themselves are pictures, shown in a `.md`. One file for each version, and no index (Denis, 2 January 2027): a second review of the same version gets its own heading in the same file.

A report only in the chat, in a document or in a pull request is not enough.

| What | Where |
|---|---|
| Review | `docs/reviews/review-<version>.md` |
| Test plan, and what Denis reported | `docs/test-plans/test-protocol-<version>.md`, its steps as in `test-plans` |
| Mockup | `docs/mockup-2/mockup-<version>.md`, its pictures in `docs/mockup-2/screens/<next number>-<topic>.jpg` |

## A review

Any check of the app counts: the whole code, one function, battery, texts, security. One that found nothing counts too.

1. Title: `# Review <version>`. First line below it: date, version, and the source, such as the pull request.
2. **Found and fixed:** what the user would have noticed, one point each. Say which version has the fix.
3. **Not fixed**, if something is left: what, and why.
4. **Tested:** what really ran, and its result. A test that failed is named too.
5. **Not tested:** for example a phone, a real key, a walk. Never leave this part out.

Write only what was really found and tested. Don't guess what an old review did.

## A test protocol

- Title: `# Test protocol <version>`, below it the date, then the steps.
- When Denis reports a result, it goes to the end of the same file, below "Reported by Denis", short, with the version that fixed a problem. Without this heading nothing was reported. That doesn't mean "passed".

## A mockup

- Title: `# Mockup <version>`, with the version that has it. What isn't built goes to the version in which it was drawn, and moves when it is built.
- Always as a picture, in the repository, in issues and in the chat. Never a link to Claude, such as `claude.ai` or an artifact: only Denis can open it, and it can disappear.
- Every one that Denis has seen goes in, also ideas that were not chosen, with a line that says which one Denis took.
- JPG, at most 2,000 points wide, several screens of one topic in one picture. Below it: what it shows, when it was drawn, and "Not built" if so.
- Look at each picture first, see `privacy`: example places only, no surname, no key. Draw over what is private, or take the picture of the built app.

## Before a merge or a release

Compare the mockups, reviews and test plans of this version in the chat and in the project's shared files with the repository. What is missing goes in first.

## Never

- Delete or shorten an old review, plan or mockup, also not in a cleanup or after a release. A mistake in one is corrected, with a note.
- Replace the plan of a version that Denis already has. The next version gets its own.
- Put in anything private. The repository is public: read `privacy`. No links that only Denis can open, no places where Denis was, no words from the chat about anything but the app.
