# WikAiWalk

*Your travel guide, al gusto.*

An Android app for walks. It finds Wikipedia articles about the places around you, an AI retells them the way your profile asks for, and a voice reads the ones you tap.

**Status:** all planned functions and the design are built. Next come real walks and a version to install.

| Where | What |
|---|---|
| [Requirements](docs/REQUIREMENTS.md) | What the app must do, and what is still only a proposal |
| [Plan](docs/PLAN.md) | The order of the work and when each stage counts as finished |
| [Architecture](docs/ARCHITECTURE.md) | Technical decisions, with reasons and sources |
| [Mockup](docs/mockup-2/README.md) | How the app looks. The [first one](docs/mockup/README.md) shows older ideas |
| [Logo and guide](docs/brand) | Final logo, app icon and the friendly guide |
| [Skills](.claude/skills) | Instructions Claude follows when working here |
| [Issues](../../issues) | The step-by-step plan. Start with the issue "Start here" |

## Keys for the app

The app works without any key: it finds places, and the voice of your phone reads the articles. With a key for one AI, that AI retells them for you. Each guide shows the way step by step.

| For | Guide |
|---|---|
| Stories and answers, one of these is enough | [Claude](docs/KEY_CLAUDE.md), [ChatGPT](docs/KEY_CHATGPT.md), [Gemini](docs/KEY_GEMINI.md), [DeepSeek](docs/KEY_DEEPSEEK.md) or [your own AI](docs/KEY_OWN_AI.md) |
| A natural voice from Google | [Google voice](docs/GOOGLE_VOICE.md) |
| Opening hours and small sights | [Geoapify](docs/GEOAPIFY.md), free |
| Current facts from the internet | [Tavily](docs/TAVILY.md), free, or [DeepSeek](docs/KEY_DEEPSEEK.md) |
