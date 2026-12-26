---
name: docs-style
description: How to write the README, the guides and the texts in the app of WikAiWalk, short first and more on demand. Read it before writing or changing any text for users.
---
# Writing for users

Show first what most people need. The rest is one tap away.

| Layer | Where | What |
|---|---|---|
| 1 | README, visible | What the app is, quick start, one line for each feature |
| 2 | README, in `<details>` | Up to 5 controls and a picture |
| 3 | `docs/guides` | Steps, for example to a key |

## README

- Order: title, three sentences, quick start, contents, features, privacy and permissions, common issues, get the app, licence, credits.
- The summary of a section names what is inside: `<summary><code>Voice, speed and length</code></summary>`.
- A control has its name in bold on its own line, as the app shows it, ended with `\`. Then what a tap does, in two or three short sentences.
- A key guide is never copied into the README, only linked. The guides are the only place for steps.

## Sentences

- Simple English. One idea in each sentence, at most about 15 words. At most 5 points in a list.
- Say what happens, not what the button is called.
- No promise that nobody has checked. "Not tried on a phone yet" is fine.
- App name: WikAiWalk.

## In the app

- Texts in `strings.xml`. The first sentence says what happened or what this is for, the second what to do.
- A message has a button for the next step whenever there is one.

## Before the commit

Can someone new start with the visible part alone? Do all links work, and do the words match those in the app?
