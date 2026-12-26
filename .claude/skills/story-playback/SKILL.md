---
name: story-playback
description: Rules for playing a story, covering GPS, background work, audio, headphones and phone calls. Use when working on the story service, the location, playback, the lock screen or anything that must go on with the screen off.
---
# Story playback

The app speaks only after a tap on a place. It never starts a story by itself. Denis decided this on 23 December 2026, after trying the automatic tour.

## Android rules

- Start the service only from the user's tap, while the app is visible, with the type `mediaPlayback`. It stays until the story ends.
- With the screen off, GPS runs only in `WalkService`, of the type `location`. Start it only while the app is visible. Don't ask for background location. It vibrates and never speaks.
- Record questions only while the app is open. The microphone is not available to a service started in the background.
- Show a notification with the place, pause and stop during the whole story. Headphones and lock screen can pause, go on and repeat. There is no "next".
- Android 17 silences sound in the background without any error, unless a foreground service runs that was started while the app was visible ([source](https://developer.android.com/about/versions/17/changes/bg-audio)). So never stop and restart the service between two stories. To look for silenced sound: `adb logcat | grep AudioHardening`.
- Ask for audio focus before speaking. Pause on calls and when headphones are removed.
- Release player and voice when the story ends. No wake locks beyond what the player needs, except the short one while a story is prepared.

## Tests

`FakeNarrator` in `core`, `SilentVoice` in `app`. Cover a tap on another place during a story, stop while preparing, no internet, no voice, and Android ending the service. `ReplayLocationSource` replays walks from `core/src/testFixtures/resources/walks`.
