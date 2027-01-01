---
name: ask-questions
description: Denis's decisions about Ask in WikAiWalk, covering the waiting times, the lines back to the story, when the view switches, the microphone and scrolling, and what has gone wrong there. Use for changes to the questions, the answers, articles told from an answer, or anything that interrupts a story.
---
# Ask

The full wishes are points 9 and 39 of `docs/REQUIREMENTS.md`. The logic is in `Questions`, `AskWaits` and `WayOn` (`core`) and in `Asking` (app). What the AI gets is in `ai-stories`, its tone in `separate-profiles`.

## Decided by Denis

- **Waiting.** After an answer or a told article, the story waits 7 seconds. When nothing is asked, the guide says once after 10 seconds that there is no hurry, and goes back after 10 more. All three times and the switch "Go on with the story by itself" are in the global settings, under "Questions". With the switch off, story and tour wait for "Back".
- **Never go on** while the user scrolls, also while the list still moves by itself, while the keyboard is open, a question is written or the microphone listens. Each touch starts the time anew.
- **The view goes back at once** when the guide goes back to the story or tour, and the button says "Ask" again.
- **A line leads back**, each time in other words: after an answer, after a failed or stopped one, and between two stories of a tour. Nothing is said twice. Without a question, the story goes on exactly where it was cut. After an answer, the cut sentence begins again.
- **A paused story or tour stays paused**, and nobody announces that it goes on.
- **The red microphone always stays**, with Send to its right. A tap replaces the words, holding it adds to them. Nothing is sent before Send.
- **The talk** and the found articles are only behind "Ask", until the user leaves the place.
- **Less talk.** Answers are short, unless the user wants more.

Our choice: a message about a problem stays at least 10 seconds.

## Try each change in all of these

| Where Ask is opened | What should follow |
|---|---|
| A place that nobody has told yet | One hint which button tells the story, then silence |
| A story still loading | It begins with a word about it |
| The middle, the last sentence and the goodbye of a story | Back to the cut sentence, only the end of the thought, a short goodbye |
| After the end, or a paused story | Only the answer |
| On a tour: in a story, between two, in a pause | Back to the story, back to the tour, nothing |
| A place without an article, a thing on a photo | The same, with the right name of the button |

Each of them also with: a second question given up, another place tapped, another article told, the settings visited, the app closed and opened again, a call, no internet, no key.

## What has gone wrong

- **Story or tour silent for ever**, after a visit to the settings or with Ask open between two stories. Every way out of Ask must end the waiting.
- **A late answer from a service** about a place counted as a new tap and pushed the question away.
- **Opening the app again** stopped an article that was being told.
- **The tests ran in another order than the phone**, and missed a bug. Test also with `UnconfinedTestDispatcher`.
