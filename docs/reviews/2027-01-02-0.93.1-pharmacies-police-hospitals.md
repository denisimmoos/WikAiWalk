# Cash machines, pharmacies, police and hospitals

2 January 2027, version 0.93.1. Source: [pull request 204](https://github.com/denisimmoos/WikAiWalk/pull/204). Only the new function was checked, and what it meets: the other kinds, the map, the credits and the saved answers.

## Found and fixed

All in 0.93.1:

- After a hospital several kilometres away, the map stayed that far out, also for the next toilet and after closing the list. Now it goes back, unless the user has changed it.
- Police and hospitals across a border were shown, which hardly helps (Denis). Now only those of the own country come, also right after crossing the border.
- The texts about privacy named only the button, not the symbols behind it.

Before 0.93.0: a failure of one kind was also shown with the next one that was found.

## Not fixed

- Public holidays aren't known, so a pharmacy can be closed although "Open" stands there.
- Opening hours with months or remarks stand there as they were written, without "Open" or "Closed".

## Tested

- `OpenNowTest`, `AmenitiesTest` and `AmenitiesInAppTest`, most on Android 12 and 17, with made-up answers in the format of Geoapify's documentation. The screens were looked at as pictures.
- The border with Irun and Hendaye, two towns at one river: each side gets its own, and an answer saved on the other side isn't used.
- All tests of the app, lint and the builds run on GitHub for the pull request.

## Not tested

- A real key: names, opening hours and emergency rooms of the new kinds, and the two filters `circle` and `countrycode` together, which the documentation allows.
- A real phone, and the way in Google Maps.
