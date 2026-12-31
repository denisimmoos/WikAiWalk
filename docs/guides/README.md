# Guides for the keys

The app works without any key: it finds places, and the voice of your phone reads the articles. Each guide shows step by step how to get a key and where to put it.

| For | Guide |
|---|---|
| Stories and answers, one of these is enough | [Claude](claude-key.md) |
| | [ChatGPT](chatgpt-key.md) |
| | [Gemini](gemini-key.md) |
| | [DeepSeek](deepseek-key.md), also for the internet search |
| A natural voice | [Google voice](google-voice-key.md) |
| Opening hours, small sights, and names you tap on the map | [Geoapify](geoapify-key.md), free |
| Current facts from the internet | [Tavily](tavily-key.md), free |
| The weather on the map and your photos | [OpenWeather](openweather-key.md), free |

## Change a guide

The app always opens these guides on the branch `development`. A change there shows at once, without a new version of the app.

1. Open the guide on the branch [`development`](https://github.com/denisimmoos/WikAiWalk/tree/development/docs/guides) and press the pencil.
2. Change the text, and the date on which the pages of the service were read.
3. Press **Commit changes** and commit directly to `development`.

Don't rename or move a guide, because the app looks for it under its name. A test checks that each one is there.
