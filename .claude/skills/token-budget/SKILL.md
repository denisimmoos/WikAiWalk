---
name: token-budget
description: Work with few tokens in WikAiWalk. Search before reading, read only what is needed, keep output and answers short. For every task.
---
# Few tokens

- Search for the name or the text first, then read the lines around it. Read a file once.
- Never read `build/`, `.gradle/`, `*.apk`, `countries.bin` or the saved answers in `testFixtures` as a whole. `strings.xml` has more than 1,000 lines: search in it.
- Read `docs/ARCHITECTURE.md` by its headings, only the section of the task.
- Gradle with `-q`, and only the first error of a failed run. Run the tests that you touched, then everything once before the pull request. A test that has failed is repeated alone.
- Don't run again what has passed and hasn't changed.
- Several small questions go into one command. Long ones run at the same time when they don't disturb each other.
- No loops that wait. GitHub reports by itself when the checks have ended.
- Answers begin with the result. No repetition of what was just shown.
