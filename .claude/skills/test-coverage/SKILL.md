---
name: test-coverage
description: Add a test while working on WikAiWalk whenever it is cheap and closes a real gap. Says what is worth a test, what is not, and how tests are written here.
---
# Tests on the way

When you read code for a task and see a decision without a test, add one if it is easy: logic and not looks, with the fakes that exist, in less than half an hour.

**What comes first:** a story that starts, plays and ends. Money and budgets. Keys and saved data. Which places are shown. Everything else.

**Not worth it:** a test that only calls code, tests of colours and distances, a new large fake for a single line.

## How

- Logic goes to `core` and is tested there. Screens are tested through `MainActivity` with `TestApplication`, by what the user reads and taps.
- The name of a test is a sentence that says what the user gets.
- A test for a bug fails with the old code. Try that once.
- Fakes stand for GPS, Wikipedia, AI, voice, clock and files. No test uses the internet or a key. Real answers are saved in `core/src/testFixtures`.
- No fixed pauses. Wait for what must appear.
- Never switch off, skip or loosen a test to get it green. When the app has changed on purpose, the test changes with it, and the commit says why.

A test finds a bug: fix it right away in the same pull request, and name it there.
