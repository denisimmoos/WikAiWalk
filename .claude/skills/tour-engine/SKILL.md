---
name: tour-engine
description: Rules for the running tour, covering GPS, announcements, background work, audio, headphones and phone calls. Use when working on the tour service, the location, playback, the lock screen or anything that must survive with the screen off.
---
# Tour engine

The engine in `core` is a pure function: state and event in, new state and actions out. Events are position, clock tick, story ready, playback finished, user command and failure. The Android service only turns real events into these and carries out the actions. This makes every walk repeatable in a test.

## States

`Stopped → Searching → Walking → Preparing → Speaking → Quiet → Walking`, with `Paused` from any running state.

## Announcing a spot

All of these must be true:
- its score reaches the minimum
- it is within the announcement distance, and the GPS accuracy is not worse than that distance
- it was not heard before, unless repeating is allowed
- nothing is being spoken, and the quiet time is over

If several qualify, the highest score wins. Drop a prepared story when the user has walked out of range before it starts. A tap on a spot always plays it, whatever its score.

## Android rules

- Start the service only from the user's tap, while the app is visible, with the types `location` and `mediaPlayback`. Don't ask for background location.
- Record questions only while the app is open. The microphone is not available to a service started in the background.
- Show a notification with the spot, pause, next and stop during the whole tour.
- Save the state after every change. After a restart, offer to go on; never start speaking unasked.
- Android 17 silences sound in the background without any error, unless a foreground service runs that was started while the app was visible ([source](https://developer.android.com/about/versions/17/changes/bg-audio)). So never stop and restart the service during a tour. To look for silenced sound: `adb logcat | grep AudioHardening`.
- Ask for audio focus before speaking. Pause on calls and when headphones are removed.
- Release GPS, player and voice when the tour stops. No wake locks beyond what the player needs, except the short one while a story is prepared.

## Tests

Replay recorded walks (`core/src/testFixtures/resources/walks`, played by `ReplayLocationSource`) with a fake clock. Cover standing still, GPS jumps of 200 m, poor accuracy, passing two spots at once, walking back, no network and a restart in the middle.
