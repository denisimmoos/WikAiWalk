# Review 0.89.1

## Battery and efficiency

2027-01-01, version 0.89.1. Source: pull request [#196](https://github.com/denisimmoos/WikAiWalk/pull/196).

The findings come from reading the code, the numbers from simulations on a computer. Denis chose to fix all seven. They are in 0.89.3.

### Found

1. **GPS stayed on after opening the app.** The walk for the vibration ended only after 30 minutes in one place. In a car or train it didn't end. One simulated hour at 50 km/h made 120 searches in Wikipedia, against 16 on foot.
2. **Pausing a tour didn't turn GPS off** while the vibration was on.
3. **The turning map was drawn almost all the time.** A hand that swings by 4° turned it about 109 times a minute. Pins outside the screen were drawn too.
4. **GPS ran every 2 seconds on every page**, also in the settings and the gallery.
5. **The notification of a recorded walk changed with the steps**, up to 720 times an hour instead of about 49.
6. **Wikipedia was asked every 300 m in the pocket**, although each answer covers up to 1 km.
7. **The text reader for picture maps loaded at every start**, but the usual map doesn't need it.

Nothing to fix was found in the AI calls, the voice, the weather and the wake locks. Memory stayed steady in a simulated walk of four hours.

**Not built:** in a dense old town, the 50 places of one answer can end before 300 m, so a sight may be missed between two searches.

### Tested

New tests for each rule on rides, rest, turning, drawing and searching. In the full run, one of 666 app tests failed: a new one that depended on the speed of the computer. It was repaired and ran again alone. The full run on GitHub was green.

### Not tested

A real phone, a walk or ride, and the battery itself. How much it saves is unknown.

## The branch `test`

2027-01-01, version 0.89.1. Source: a report for Denis, and pull request [#195](https://github.com/denisimmoos/WikAiWalk/pull/195).

The changes of `test` were compared with `development` (0.86.5): articles told in Ask, deleting a tour, and the weather of the place on the map.

### Found

None of them crashes the app. All four were reproduced with a test and fixed in 0.89.2.

1. **Reopening the app stopped an article.** The app was swiped away while an article was told. After opening it again, the article stopped and the questions were gone.
2. **"Stop the story" deleted the text of the article.** The next question no longer knew what had been told. The tests had missed it, because they ran in another order than a phone.
3. **The guide announced a tour that was paused.** It said "Back to the tour", but nothing went on.
4. **"Let me look again", and then no answer.** Only without a key for the internet search.

Smaller things: the test plan of 0.89.1 has 20 steps instead of at most 6, and a README picture showed an old button name.

### Tested

The changed code was read. The tests of `core` ran, and the checks on GitHub for the same files were green.

### Not tested

A real phone, a real walk, real keys for AI, search and OpenWeather, headphones and calls.
