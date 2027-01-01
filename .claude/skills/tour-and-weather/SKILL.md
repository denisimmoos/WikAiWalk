---
name: tour-and-weather
description: Denis's decisions about the automatic tour, the way walked and the weather, and what has gone wrong there. Use for changes to AutoTour, the guide's sentences, the two feet, the history of tours, the weather on the map or hints about rain, heat and sun.
---
# Automatic tour and weather

How it works is in `docs/ARCHITECTURE.md`: "How the automatic tour works", "How the way is drawn" and "The weather" under "How photos work". The wishes are points 64 to 68, 71 and 72 of `docs/REQUIREMENTS.md`. Some of this is in versions after 0.79.1 that still wait for Denis, see `branches`.

## Decided by Denis

**The tour**
- Holding "Listen" or the two feet begins and stops it. A short tap on the clock pauses.
- A story never begins by itself while another one is running. No place comes twice on one tour, but a new tour tells it again.
- A place that the user taps is told at once and belongs to the tour. The story before goes on afterwards. The guide's button beside "Skip" stops only that explanation.
- The user walks freely. Never propose a next place or an arrow to it.
- Every automatic tour is saved with its way, without a switch. On other walks the two feet draw the way, and the app asks whether to keep it.
- The map follows and turns from the start.

**The guide between stories**
- It speaks only between two stories and never interrupts one.
- It says 5 minutes before the end that the end comes, also after each extension. + and − change the time by the step from the settings, and taps add up.
- Always other words, in the language of the profile and for its audience.

**The weather**
- At the start of every tour, what weather is coming, in ONE hint that fits all of it: sky, cold or heat, day or night. Then the guide is happy to guide on this morning, day, evening or night walk. Rain, snow, ice, storm and strong wind count, now or likely on the way. Rain, snow, storm, sunrise and sunset before they come. From 27 °C, sun cream and drinking.
- Never announce something that is already past. Never promise rain: the free forecast knows only blocks of 3 hours.
- Minutes, degrees and key are set only under "Weather" in the global settings. Without a key there is no weather, and nothing waits for it.
- Only what is free with the user's key: the weather of now, 5 days in steps of 3 hours, the air. Not the forecast by the hour. OpenWeather has nothing newer more often than every 10 minutes.

## What went wrong

- **A tour got stuck** because the guide had nothing to say aloud, was done at once, and the mark "speaking" was set only afterwards. Set a mark before the work begins, and test each step with a guide that is silent, fails, hangs or answers at once.
- **A tour that ended while it was going on again** kept GPS and the clock running. Test the end at every moment: in a pause, during a question, while a story is written.
- **After a pause or more time** the old weather was said again. Ask anew before each hint.
- **Android 14 threw the notification away** when it lost its media controls. The tour has one of its own.
- **At night the guide spoke of sunbeams**, and then of the cold in a second hint. The AI writes its sentences long before they are said, so its task must name all that can be true then. Saved sentences stay on the phone until `VERSION` in `GuideWords.kt` changes.
- **The two feet went away** for 5 seconds after a stop, while the undo was there. Denis wants to see them always, so never hide them on the map.
- **A tour was named after a battle**, because an article about an event stands at the town's point. See `BroadPlaces.kt`.

## Check

- The rules are in `core` and tested there. The clock, the position, the guide and the weather are fakes.
- `privacy`: the weather sends the rough position to OpenWeather, on a tour also with the screen off. The privacy page must say so.
- `battery`: GPS is off during a pause.
- Only a real walk shows the voice, the steps, the headphones and the battery.
