# Every failure on purpose, and a walk of 4 hours

2026-12-25, version 0.24.1. Source: pull request [#58](https://github.com/denisimmoos/WikAiWalk/pull/58).

## Found and fixed

- Android's connections answer some strange addresses, redirects and headers with other errors than a missing connection. Those could have ended the app. Now they count as a missing connection.

## Result

- A made-up walk of 4 hours with 160 stories: memory, saved data, files and threads stop growing. The heap was about 105 MB in the test, saved data 0.7 MB.
- About 10,000 random taps on simulated Android 12 and 17, while a third of all answers failed: no crash.
- All 335 tests, lint and the build passed.

## Not tested

Battery, real sound and real networks. Which test belongs to which failure is in [FAILURE_TESTS.md](../FAILURE_TESTS.md).
