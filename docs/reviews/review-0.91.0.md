# Review 0.91.0

## Ask in every situation

2027-01-01, version 0.91.0. Source: pull requests [#195](https://github.com/denisimmoos/WikAiWalk/pull/195), [#197](https://github.com/denisimmoos/WikAiWalk/pull/197).

Ask was checked three times on this day: for 0.89.2, for 0.90.0 after a question of Denis, and for 0.91.0 after Denis had tried 0.90.0. The last time without a story, when interrupting one and on a tour, with and without a Wikipedia article.

### Found and fixed in 0.89.2

- After a visit to the settings, Ask was closed and the story stayed silent.
- With Ask open between two stories, a tour waited for ever.

### Found and changed in 0.90.0

- In another language, the guide could stay silent after 10 seconds, because its sentences were not written yet.
- After a failed or stopped answer, and between two stories of a tour, the line back was missing.
- After questions about another place, the screen stayed on that place.
- A story that was still loading began without a word.
- On a place that was not told yet, the guide said nothing at all.

### Found by Denis in 0.90.0, fixed in 0.91.0

- **The story went on too quickly.** It began with the last word of the answer. Now it waits 7 seconds, and never goes on while the user scrolls, touches or writes. On a tour, late information about a place without Wikipedia counted as a new tap and pushed the question away.
- **Slang in a profile without special wishes.** After a change of the profile, the AI still read the story and the answers in the old style. A profile without wishes was also told to talk like "my own words", with a surfer as the example.

### Also fixed in 0.91.0

- After a question that was begun and given up, the story stayed silent.
- A story paused by a call or another app could start again while the user was asking.
- Error messages were gone too soon.
- For things on photos, the guide named the wrong button.
- In a paused tour, the answer didn't stay open.

### Tested

Core and app tests with a simulated AI and a simulated microphone.

### Not tested

A real AI, a real microphone, a phone, a walk.

## The whole code: clean-up, costs and the user's data

2027-01-01, version 0.91.0. Source: pull request [#197](https://github.com/denisimmoos/WikAiWalk/pull/197).

Asked for by Denis: bugs, copied code, unused code and files, battery, searches, AI costs, and nothing that the app can do may get lost.

### Found and fixed

- **Android 12:** finishing a sound recording would have ended the app, because `readNBytes` needs Android 13. `tools/check-android-12.py` now looks for such calls, also on GitHub.
- **A lost walk:** a way drawn by hand and taken over by an automatic tour was lost when Android ended the app before the first story.
- **Paid twice:** when the AI left out one sentence of the guide, the whole group was asked for again at every story.
- Without a connection, the search for a place tried the second language as well.

**One place instead of copies:** questions to services with a key and their refusals, files that may be gone, services of Android, the tap on a notification, drawing postcards, the details asked from Wikipedia, directions, passing problems.

**Less work:** names of places are compared only for sights nearby, and search patterns are made once.

**Removed:** pictures that nothing shows. The old test plans were removed too and came back in 0.91.1, because Denis wants to keep them.

**Not built:** the map and the guide of a tour could share one answer about the weather, and the app could free memory when Android asks for it.

### Tested

829 core tests and 682 app tests, lint and both builds, all passed. Each fix has a test or a check that fails on the old code.

### Not tested

A real phone, Android 12 itself, real keys, a real walk.

## Full review of 0.91.0

2027-01-01, version 0.91.0. Source: pull request [#197](https://github.com/denisimmoos/WikAiWalk/pull/197).

Asked for by Denis after the clean-up: a fresh look at the whole app, not only at the changes of the day. The code of `core` and of the app was read, and the privacy page and the README were compared with it.

### Found and fixed in 0.91.1

- When another photo replaced one that had a sound, the recording stayed on the phone for ever.
- The privacy page said that backups go only into a folder the user chooses. It now names `Documents/WikAiWalk`.
- The README didn't say where the waiting times of Ask are.

No mistake was found in stories, questions, AI and costs, the automatic tour, the way, weather and GPS, places, Wikipedia and searches, settings, keys and backups, and the screens.

Left as it is: with the phone in the pocket, a tour goes on with the next place even if "Go on with the story by itself" is off. A voice sample in the settings pauses only the story, not the guide of a tour.

### Tested

The new test for the recording failed before the fix. 829 core tests and 684 app tests, lint and both builds passed.

### Not tested

A phone, an emulator, real keys, a real walk.
