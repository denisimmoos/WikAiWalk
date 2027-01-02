# Two reviews of the whole app

2026-12-27, version 0.48.0. Source: pull request [#97](https://github.com/denisimmoos/WikAiWalk/pull/97).

18 bugs were fixed. The pull request names only the ones that a user notices most.

## Found and fixed

- Pause and Ask didn't work while a story was still being written.
- A profile with another language got no voice for this language.
- A place in Your places lost its opening hours when its story went on later.
- A shared file with impossible values broke the player.
- "Reset all settings" left the open address fields as they were.
- **Battery:** lost connections are tried again with growing pauses, and the compass builds the screen again only for a new step.

## Tested

All unit and screen tests, lint, and the shrunk app on an emulator.

## Not tested

Real keys, Google's real voice, battery on a walk.
