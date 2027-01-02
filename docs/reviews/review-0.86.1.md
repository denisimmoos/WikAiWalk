# The whole app at 0.86.0

2026-12-31, version 0.86.1. Source: pull request [#179](https://github.com/denisimmoos/WikAiWalk/pull/179).

## Found and fixed

- **A tour could get stuck.** With a profile in another language and without an AI or internet, no further story began and the tour never ended.
- A tour that ended at the moment it went on kept asking for the position and counting the time.
- After more time at the end of a tour, the guide could speak about the weather of the start again.
- The privacy page didn't say that OpenWeather gets the rough position during an automatic tour, also with the screen off.
- The key for the internet search could not be added while the search was off, although questions use it.
- "Switch it on in the global settings" also came when only the profile had the search off.
- After deleting a photo right after a turn of the phone, the gallery could open instead of the next photo.
- Unused code was removed.

## Tested

Each fix in the code has a test. For the tour and the deleted photo it was seen failing before. All 1,387 unit tests and lint passed.

## Not tested

A real phone.
