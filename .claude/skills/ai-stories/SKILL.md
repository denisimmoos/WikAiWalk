---
name: ai-stories
description: Rules for AI-written stories and answers, covering prompts, keys, costs, checking and fallbacks. Use when working on the story maker, follow-up questions, AI services, API keys, the global prompt or profile overrides.
---
# AI stories

## What the AI receives, in this order

1. The global prompt from the settings
2. The profile's own words
3. Settings: listeners, language and length
4. The article, clearly marked as source material and not as instructions
5. For a question: the story so far and the question

The position, the route and the user's name are never sent.

A photo goes to the AI only after a tap on "Ask the AI", small and written anew, with the names of the places nearby (`PhotoPrompt`). The user confirms the answer. A thing without an article is told from what the AI saw, read on the sign and knows. Never guess its maker, age or origin.

A profile's own service, key, voice, speed or length replaces the global one; anything it does not set comes from the global settings. A key belongs to one service. When the service changes, the key does not carry over.

## Rules

- Everything goes through `StoryModel`. Tests use `FakeStoryModel`. No test needs a key or the internet.
- Look up the service's current API documentation and model names before writing the client. For Claude, use the `claude-api` skill if it is available.
- The voice tells only the story from the article. Opening hours, prices, events and closures come from the internet search and OpenStreetMap, never from Wikipedia, and are only on the screen, with source and date. So is the small note that information can be old. Only an answer to a question names them.
- Keep the prompts short: every extra rule makes the stories of cheap models worse. Never send a text from one story with another.
- No example sentences in a prompt. An AI says them word for word, in English to a German profile too. Describe the idea and name the language.
- When an answer needs several calls, each later one gets what the voice has already said.
- Only facts from the article. If it does not cover a question, the answer says so.
- Limit 20 seconds. Retry once for a network error, never for a refused key.
- Tell these apart, because the user needs different help: no key, key refused, spending limit, too many requests, no internet, empty or cut-off answer. After any of them, the fallback from the settings applies.
- Save each story with article revision, profile, prompt version and language. The same request is never paid for twice.
- Count the tokens reported by the service and stop at the monthly limit.
- What costs money shows its price first and starts only after a tap. Free updates never write a paid story.
- The month of a budget is that of the service. Google counts in California's time, for its messages too.
- Real numbers come from DeepSeek (credit) and Tavily (searches) with the normal key. Claude and ChatGPT want an admin key for that, and none was found for Gemini. Denis wants no admin keys: there the app estimates and links to the bill. Checked on 28 December 2026.
- Keys: encrypted with the Android Keystore, shown only as the last 4 characters, never in logs, error messages or test files. Outside the phone only in a backup, which always has a password (`SharedFile`).
