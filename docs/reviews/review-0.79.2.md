# The whole app after 0.79.1

2026-12-31, version 0.79.2. Source: pull request [#167](https://github.com/denisimmoos/WikAiWalk/pull/167).

## Found and fixed

- A place's postcard couldn't be sent after listening from its page, until the page was opened anew.
- "Try again" left the message of a failed postcard on the screen.
- A new OpenWeather key wasn't tried at once after a refused one.
- One Wikipedia article that couldn't be read took the other mentions of a place away.
- The guide's goodbye went on during a question or a recording.
- The privacy page left out that OpenWeather also gets the position for the map, and that of a place for a postcard.

## Tested

All unit tests, lint and the release build. Each fix in the code has a test that fails without it. On an emulator with Android 13: start, map, holding the two feet, a tour with the screen off, postcard, profiles, settings, the largest font, sideways. No crash.

## Not tested

A real phone, real keys, a real voice, a real walk.
