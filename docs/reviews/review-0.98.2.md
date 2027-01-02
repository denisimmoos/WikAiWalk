# Review 0.98.2

2 January 2027, version 0.98.2. Only the change to the panel was looked at, not the whole app.

**Found and fixed**

- The panel could only be pulled up for the country. With the emergency numbers, toilets or another list, it became small again and stayed small (reported by Denis). Fixed in 0.98.2 for all of them, and it stays high from one to the next.

**Tested**

- Each of the nine lists is pulled up and made small again, on simulated Android 12 and 17. The panel stays high from the country to the toilets, emergency numbers and pharmacies, and back. The way back makes it small first, and the next opening begins small.
- Pictures of the high panel with four of the lists: nothing is cut off or covered.

**Not tested**

- By us on a real phone. Denis tried it on one: it works.

## Before `main`: every Android version from 12 to 17

2 January 2027. It also covers 0.98.1, which went into `development` only.

**Passed**

- All app tests on simulated Android 12, 12L, 13, 14, 15, 16 and 17.
- 28 emulators on GitHub, four for each of the seven versions. Three start fresh: first start, map, a place, Listen, the pages of the settings, screen off and on, turned phone, then 2,500 random taps. The fourth updates from 0.94.0, which goes on without the first start again.
- The signed app has the same key as 0.94.0, so it installs as an update.
- The high panel with the largest font on a small screen, for the country, toilets, pharmacies and emergency numbers. On a turned phone the panel stands beside the map with its full height, so there is nothing to pull up. Nothing is cut off or covered.

**Seen on the way**

- With 0.98.1 the app was gone once on the emulator with Android 14, after the country info page in the settings. The log showed no crash of the app. With 0.98.2 it did not happen again in four rounds. The cause was not found. The test now writes down why Android ended the app.
- Android 12 takes taps in the wrong place when the emulator has a small screen, with 0.94.0 too. It now gets the large one. The app is not at fault.

**Not tested**

- Real keys for the AI, Geoapify, OpenWeather and Tavily. Without a key the emulators don't show the button for toilets, pharmacies and the country, so only the app tests cover the panel.
