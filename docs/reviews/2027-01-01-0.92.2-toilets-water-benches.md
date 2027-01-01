# Toilets, drinking water and benches

1 January 2027, version 0.92.2. Source: [pull request 200](https://github.com/denisimmoos/WikAiWalk/pull/200). Only the new function was checked, and what it meets: the open place, stories, questions, the automatic tour, photos, the position and the credits.

## Found and fixed

Before 0.92.0:

- "Try again" after a failed look within 3 km did nothing. Now it asks for the same again.
- Without a position, the list said "Looking around you…" without end.

In 0.92.2:

- Who tapped the wheelchair while the first answer was on its way broke it off, and it was paid for twice. Now the first answer arrives, and only the accessible toilets are asked for after it.
- Without a position, two lines said that the app looks for it. Now the message about the location stands there once, with its button.
- Toilets only for employees, residents, members or with a permit were offered. They are left out now, like private ones.

## Not fixed

- When the 20 nearest toilets are all private, the app says that there is none within 1 km, although others could be behind them. Nobody has seen that.
- The list is always about the surroundings of the user, also while the map shows another town. So it was agreed.
- On a small phone with the largest text, the note about the map lies over the button for the first five seconds. The search has this too.

## Tested

- 12 tests in `AmenitiesTest` and 11 in `AmenitiesInAppTest`, most of them on Android 12 and 17: no key, failures, nothing found, the wheelchair, 30 days, the way back to an open place, the largest text, a small phone and a turned phone. The screens were looked at as pictures.
- All tests of the app, lint and the check for Android 12, here or on GitHub, before the merge.
- Denis, with a real key and 0.92.0: toilets are found, with price and wheelchair access.

## Not tested

- Opening hours in a real answer, and if the 30 days save as many credits as planned.
- The way in Google Maps, and a phone without Google Maps.
- A walk with an automatic tour while the list is open.
