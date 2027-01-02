---
name: chosen-ai-model
description: Which AI model WikAiWalk uses. Stories and everything else that is told or read at length get the one the user has chosen, small jobs the cheapest of the same AI, and nobody changes that on their own. Use whenever a feature asks an AI, when a text of the AI isn't good enough, when a model fails, is busy or too expensive, and when the list of models changes.
---
# The user chooses the AI model

Denis, 2 January 2027: always use the AI model that the user has chosen in the settings or the profile settings. Never change it on your own. The same day, about the small jobs: leave the cheapest one in, and use the chosen, more expensive one for stories.

## Which one it is

1. The one of the chosen profile, if it has its own. At the moment a profile can't have one.
2. Otherwise the one from the Global settings.
3. Without a choice, the usual one of the chosen AI, which is the first in `AiModels`. Denis decided that this is the cheapest.

## Which work gets which model

| Work | Model | In the code |
|---|---|---|
| Stories, answers to questions, what the guide tells about a place or an object, the page about a country, Wikivoyage told in the user's style | The chosen one | `modelOf(service)` |
| Small jobs: summaries of web pages, the check of a place's name, the guide's short lines | The cheapest of the chosen AI | `AiStories.sumUp`, `quickModel`, `isQuick` |
| Photos | The chosen one. Only if it can't see photos, or was typed by hand, the usual one of the same AI | `AiStories.look`, `AiModels.forPhotos` |
| Claude's safety check has stopped an answer by mistake | Another Claude model, which Anthropic picks | `fallbacks` in `Claude.kt` |

Ask for the model at each request, because the user can change it at any time. New work that the user reads or hears as a text of its own gets the chosen model. Ask Denis before anything new is called a small job.

## Rules

- The table is complete. Anything else that uses another model than the chosen one needs a word from Denis.
- No other model because it is better, cheaper, faster or free, and never another AI. When the chosen one fails, only the two stand-ins in the table may step in. Otherwise the fallback in `docs/ARCHITECTURE.md` applies, with a message that says why.
- No name of a model in the code of a feature. Names are only in `AiModels`.
- A text isn't good enough: improve the prompt or the source first. If that doesn't help, tell Denis, and suggest another model with its price. The user switches, not the app.
- A model leaves the list or is switched off by its service: keep what the user has chosen, and tell them when it no longer answers. Never replace it in an update.
- The usual model of a service changes only with a yes from Denis. It changes the model of everybody who hasn't chosen one.
- What is shown as price and as writer belongs to the model that really writes.
- A saved text stays when the model changes, unless its own rules say otherwise. That is no reason to ask another model.

## Check

`ChosenAiTest` looks at which model each kind of work really asks for. A new feature that asks an AI gets a line in its `checkAll`, with the model from the table as the expected one. Try it with a model that isn't the usual one. With the usual one, a mistake can't be seen.
