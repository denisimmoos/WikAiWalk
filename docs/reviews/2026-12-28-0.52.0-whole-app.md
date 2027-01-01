# The whole app with the new photo pages

2026-12-28, version 0.52.0. Source: pull request [#104](https://github.com/denisimmoos/WikAiWalk/pull/104).

## Found and fixed

- A link that no app can open did nothing. Now a line says so, everywhere.
- A swipe from a group of "Close together" went on into other groups.
- Questions about a thing without an article were always answered with "the article doesn't say".
- The privacy page and the text at the AI service didn't name photos and the names in them.

## Tested

Unit tests, app tests on simulated Android 12 and 17, lint, and the new screens on an emulator with Android 13 and a stand-in for the AI.

## Not tested

A real AI, real photos, and the switch for the location in Android's photo picker on a phone.
