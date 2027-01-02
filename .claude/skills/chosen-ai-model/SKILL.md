---
name: chosen-ai-model
description: WikAiWalk always uses the AI model that the user has chosen, in the Global settings or in the profile, and never changes it on its own. Use whenever a feature asks an AI, when a text of the AI isn't good enough, when a model fails, is busy or too expensive, and when the list of models changes.
---
# The user chooses the AI model

Denis, 2 January 2027: always use the AI model that the user has chosen in the settings or the profile settings. Never change it on your own.

## Which one it is

1. The one of the chosen profile, if it has its own. At the moment a profile can't have one.
2. Otherwise the one from the Global settings.
3. Without a choice, the usual one of the chosen AI, which is the first in `AiModels`. Denis decided that this is the cheapest.

In the code that is `modelOf(settings.effective.value.aiService)`, without `isQuick`. Ask for it at each request, because the user can change it at any time.

## Rules

- This counts for everything that asks an AI: stories, questions, summaries, photos, names, the guide's lines, pages such as the country info, and whatever comes next.
- No other model because it is better, cheaper, faster or free, and none as a stand-in when the chosen one fails. Then the fallback in `docs/ARCHITECTURE.md` applies, with a message that says why.
- No name of a model in the code of a feature. Names are only in `AiModels`.
- A text isn't good enough: improve the prompt or the source first. If that doesn't help, tell Denis, and suggest another model with its price. The user switches, not the app.
- The chosen model can't do something, such as see photos: say so and let the user choose.
- A model leaves the list or is switched off by its service: keep what the user has chosen, and tell them when it no longer answers. Never replace it in an update.
- The usual model of a service changes only with a yes from Denis. It changes the model of everybody who hasn't chosen one.
- What is shown as price and as writer belongs to the model that really writes.
- A saved text stays when the model changes, unless its own rules say otherwise. That is no reason to ask another model.

## Older than this rule

These still use another model of the same AI. Denis hasn't decided about them yet. Don't change them without a word from Denis, and don't copy them:

- **Small jobs** get the usual model: `AiStories.sumUp`, through `quickModel` and `isQuick`. They are the summaries of web pages, the check of a place's name and the guide's short lines.
- **Photos** get the usual model when the chosen one can't see them, or was typed by hand: `AiModels.forPhotos`.
- **Claude's safety check** can stop an answer by mistake. Then Anthropic lets another Claude model write it: `fallbacks` in `Claude.kt`.

When Denis has decided, change this list too.

## Check

`ChosenAiTest` looks at which model each kind of work really asks for. A new feature that asks an AI gets a line in its `checkAll`, with the chosen model as the expected one. Try it with a model that isn't the usual one. With the usual one, a mistake can't be seen.
