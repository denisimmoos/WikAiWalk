# Three reviews of the whole app: 0.69.1, 0.71.1 and 0.72.1

2026-12-29, version 0.69.1. Source: pull request [#145](https://github.com/denisimmoos/WikAiWalk/pull/145).

## First review, fixed in 0.69.1

- **Security:** the language in a shared profile file became a part of Wikipedia's address without a check. A crafted file could have sent the position to another server. Now only a real language code counts.
- **Import, "Only add what's missing":** a place that was here only as heard didn't get its star back, and the other way round. Pins of heard places looked unheard in the other languages.
- **Own names of places:** after a failed read, their file could be overwritten, and a backup could be made without them.
- **Google's voice:** its messages about costs now follow the same month as its meter.
- **Translator:** on a phone with 32 bits it shows the original instead of possibly crashing.
- **Full phone:** no half files of the map stay behind.
- **Privacy page:** it was silent about sounds, the microphone, and what the services get for the name of a place.

## Second review with the saved areas, fixed in 0.71.1

- An update could delete a good map or good pictures when the server didn't answer.
- "No internet, but this area is saved" was wrong for an area that was not loaded yet.
- The translator could hold up all areas without an end.
- After Stop and Update, the work from before could go on and write more paid stories.
- A free update could, with bad timing, write paid stories.
- Any unexpected failure while loading ended the app, and again at every start.
- Android's two jobs for areas shared one place in memory.
- Names on the map in another language had no letters without internet.
- An area saved without a map never got one.
- A map server in trouble hid the saved map.

## Third review with the pictures on the full screen, fixed in 0.72.1

- While Wikipedia's search was too busy, a tapped place could wait up to 10 seconds for its text.
- Saving an area: one language with an error stopped the whole count, and half an answer counted as a whole one for ten minutes.

Between the two, 0.71.2 repaired what the first try on a phone had shown: Wikipedia often answers that its search is too busy, and the app took this for a final failure.

## Tested

Five, eight and three new tests, each seen failing without its fix. All core tests and lint passed. In the full run for 0.71.1, one of 464 app tests ran out of its time and passed when it was run again. All app tests passed for 0.72.1.

Without a test of their own: the translator and the full phone in the first review, and in the second one the map server in trouble, the paid stories through bad timing and the round button of a stopped town.

## Not tested

Real keys, real Wi-Fi changes, TalkBack.
