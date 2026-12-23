---
name: field-test
description: How to test WikAiWalk on a real walk and turn problems into repeatable tests. Use when preparing a test walk, reading a walk log, judging stability or closing a stage.
---
# Field test

## Before

Install the build from the issue. Note phone model, Android version, app version, battery level and headphones. Switch the walk log on.

## The walk

At least 30 minutes with 5 spots or more, screen off most of the time. On the way:
1. Lock the phone and walk past two spots.
2. Pause, go on and skip with the headphone buttons.
3. Take a phone call during a story.
4. Switch on flight mode for 5 minutes, then off again.
5. Remove the headphones during a story.
6. Open another app, for example the camera, and come back.
7. Stop the tour. Check that GPS and notification are gone.

## After

Record per spot: announced or not, at which distance, right place, voice understood. Record battery used per hour.

The walk log is a file on the phone with positions, decisions and errors, never keys. It shows where someone walked, so it is shared only by hand, and a real one is never committed without Denis's yes. For a test, cut it to the needed part and move it to another place.

Each problem becomes an issue labelled `bug`, plus `stability` if the tour stopped, crashed, went silent or spoke at the wrong time. Add a replay test that fails before the fix.
