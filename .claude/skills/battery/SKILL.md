---
name: battery
description: Find what wastes battery in WikAiWalk and fix it without losing a function. Use for changes to GPS, the walk service, playback, the map, repeated requests or animations, and when a walk used too much battery.
---
# Battery

A walk takes hours. Functions stay, each step becomes cheaper.

## What costs most

1. **GPS.** With the map open every 2 seconds, on other pages and during a walk for the vibration every 10, on a ride every 60 (`gpsPauseMillis`). `WalkService` ends after 30 minutes in one place, after 10 without any walk, when the vibration is off and when the app is swiped away (`WalkWatch`). An automatic tour keeps GPS on until its time is up, but not during a pause. Nothing else does.
2. **The screen.** Only "Read along" keeps it on, and only while the voice speaks. A story goes on without it.
3. **Radio.** Many small requests cost more than a few together. Wikipedia is asked again after 300 m, up to 600 m with the screen off, or 15 minutes, map tiles are kept.
4. **Wake locks.** Only the player's own, and at most 60 s while a story is prepared.
5. **Drawing.** The map is drawn again only when something on it has moved.

## Look for

- Work for every position that is only needed for every 300 m
- The same result computed twice in one step, or a list sorted again without a change
- A loop or timer that goes on while nobody sees or hears its result. Collect flows with the lifecycle. `viewModelScope` goes on in the background.
- A retry without a growing pause
- An animation outside the visible part of the screen

## Check

- A test that counts requests, positions or files written, before and after. `LongWalkTest` simulates four hours.
- On an emulator: `adb shell dumpsys batterystats --reset`, use the app, then `--charged app.wikaiwalk`. `dumpsys location` shows who asks for GPS.
- What a walk needs is only known from a phone. Until someone has measured it, say so.
