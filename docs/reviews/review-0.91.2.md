# Ask and the article of another place

2027-01-01, version 0.91.2. Source: the pull request "Ask stays with the place on the screen (0.91.2)".

Denis had once seen the text of an article mixed up with the current question. Ask, the weather of the place on the map and "Delete tour" were read again at 0.91.1, above all on an automatic tour.

The same fixes are in 0.92.3, 0.94.1 and 0.95.1, together with what came into `development` meanwhile.

## Found and fixed in 0.91.2

- **The mixup.** With Ask open at one place and nothing asked yet, the questions silently moved to another place as soon as its story began, for example with the phone in the pocket on a tour. The screen still showed the first place, and the next question was answered about the other one.
- When the story was stopped or skipped in the notification while Ask was open, the answers disappeared, and the next question did nothing at all.
- After such a skip, the tour waited until the user closed Ask. Now the guide gives more time once and then leads back to the tour, as it does otherwise.
- Two stars could stay at the end of an answer when the AI wrote its marks in bold.

Nothing was found in the weather of the place on the map and in "Delete tour".

## Tested

Each of the four fixes has a test that fails on 0.91.1. A new test also walks on with a tour after its deletion was undone.

832 core tests and 688 app tests with a simulated AI and voice, lint and both builds passed.

## Not tested

A phone, a real AI, a real walk. Whether this was the mixup that Denis saw is likely, but not proven.
