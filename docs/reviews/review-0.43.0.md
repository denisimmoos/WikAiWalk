# The whole app: bugs, inconsistencies and battery

2026-12-26, version 0.43.0. Source: pull request [#86](https://github.com/denisimmoos/WikAiWalk/pull/86).

Asked for by Denis before the white panel could be folded.

## Found and fixed

- **Battery:** GPS every 10 seconds in the pocket, no work every second, nothing for a map or a text that nobody sees.
- **Bugs:** the compass on a tipped phone, the vibration after the first sight, a slow voice with the screen off, searches for an AI that is switched off, the counting for Geoapify, the list without GPS, old pins.
- **A test** that failed once on GitHub: the simulated speaker now plays in the time of the test.

## Tested

All tests on simulated Android 12 and 17. The shrunk app on an emulator with Android 13: GPS interval, two vibrations with the screen off, folding, swiping the app away.

## Not tested

A real walk, real keys, Android 14 to 16.
