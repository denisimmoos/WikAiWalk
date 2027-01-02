# The app and every text in it

2026-12-27, version 0.50.1. Source: pull request [#102](https://github.com/denisimmoos/WikAiWalk/pull/102).

All texts were compared with the code. Of the code, only what was new since 0.48.0 was read again.

## Found and fixed

- The phone could vibrate again next to the same sight while the user stayed there: after a weak position inside a house, while articles were loading, after a restart, or with a profile in another language.
- After an update, the app looked for the position and asked Wikipedia before the user had agreed on the first screen.
- A report about the summary of a tapped place did not name the AI.
- "Vibrate near a sight" was hard to find. It has a card of its own now.
- The privacy page, README, guides, requirements and architecture left out or described wrongly some of what the app does.

## Tested

All unit tests on simulated Android 12 and 17, and lint.

## Not tested

A phone, an emulator or a real walk.
