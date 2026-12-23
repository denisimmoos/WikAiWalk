---
name: field-test
description: How to test WikAiWalk on a real walk and turn problems into repeatable tests. Use when preparing a test walk, judging stability or closing a stage.
---
# Field test

## Before

Install the build from the issue. Note phone model, Android version, app version, battery level and headphones.

## The walk

At least 30 minutes with 5 stories or more. On the way:
1. Look at the list in different streets. Is the place in front of you near the top? Is one missing or in the wrong spot?
2. Tap a place, lock the phone and listen to the end.
3. Pause, go on and repeat with the headphone buttons.
4. Take a phone call during a story.
5. Switch on flight mode for 5 minutes, then off again.
6. Remove the headphones during a story.
7. Open another app during a story, for example the camera, and come back.
8. Tap another place during a story, then stop. Check that the notification is gone.

## After

Record per story: right place, voice understood, played to the end. Record battery used per hour.

A real position is never written into this public repository without Denis's yes. For a test, use another town with the same problem.

Each problem becomes an issue labelled `bug`, plus `stability` if a story stopped, went silent or the app crashed. Add a test that fails before the fix.
