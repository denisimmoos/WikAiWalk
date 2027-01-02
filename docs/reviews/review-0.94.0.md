# Review 0.94.0

## Emergency numbers

2 January 2027, version 0.94.0. Only the new function was checked: the numbers, the country, the line of symbols and the way to the phone app.

### Found and fixed

Before the version was sent:

- Spain: 061, 080, 085 and others stand in lists on the internet, but its government names only 112 for the whole country. They aren't shown.
- Bonaire, Saba and Sint Eustatius would have got 112 of the Netherlands. They have 911.
- 43 countries where Android's list and libphonenumber differ were compared with the travel advice of the British government. What stayed open is left out.

After the version was sent:

- While the list with the numbers was open, the app looked through all borders again and again, also when the user stood still. Now only after a step. Nobody would have seen a difference, except in the battery.

### Not fixed

- 27 countries have only some of the numbers, and 30 countries and areas have none. The app says so.
- Northern Cyprus counts as Cyprus, as in the travel advice.

### Tested

- `EmergencyNumbersTest` and `AmenitiesInAppTest` on Android 12 and 17, and pictures of each state, also with the largest font.
- All 856 tests of `core` and lint.
- All tests of the app and the builds run on GitHub for the pull request.

### Not tested

- A real phone, a real border and a real call.
- Choosing a country on the simulated Android 12. There, a dialog with any text field keeps the test busy for ever, also one without anything of this app. It works on the simulated Android 17.

## 0.94.0 on every Android version, before `main`

2 January 2027. Denis: to `main` when all Android versions are tested. The app itself was not changed.

### Passed

| Android | All 410 app tests, simulated | Small app on an emulator, rounds passed |
|---|---|---|
| 12 (31) | yes | 4 of 5 |
| 12L (32) | yes | 5 of 5 |
| 13 (33) | yes | 5 of 5 |
| 14 (34) | yes | 27 of 37 |
| 15 (35) | yes | 5 of 5 |
| 16 (36) | yes | 11 of 13 |
| 17 (37) | yes | 5 of 5 |

A round: first start with every key skipped, the map with real places from Wikipedia, a place and Listen, settings, profiles, your places, screen off and on, turned, then 2,500 random taps. The first round of each version was without Listen.

### What went wrong in the emulators

- **The app stopped answering during the random taps**, on Android 12, 14 and 16. Only on the large screen (1080 x 2340) of an emulator without a graphics card. Where it was looked up, the graphics were busy: twice while drawing or measuring the screen, once while the map was asked for the name below the finger. With a quarter of the pixels it never happened in 36 rounds, three of which Android 14 ended early.
- **Android 14 restarted itself** five times in 37 rounds. Android's own watchdog did it, because a thread of the system had been blocked for over a minute. The app had not crashed. What blocked it was not found: in the last 10 rounds, which were to show it, it didn't happen again.
- Android 12 takes taps in the old measure after `wm size`, so the small screen can't be used there. Three rounds were lost to that and don't count above.

### Not tested

Real phones, real keys, a real voice, a real walk. The page with the emergency numbers and the cash machines, pharmacies, police and hospitals needs a Geoapify key, so the emulators didn't open it. The app tests do.

One possible improvement: a tap on the map waits for the map's drawing. On a very slow phone that could be felt.
