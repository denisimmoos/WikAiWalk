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

The app works without any key: it finds places, and the voice of your phone reads the articles. With a key of your own, an AI retells them. One key for one AI is enough. The app opens this page from **Global settings**, **Stories**, **AI service**.

For every key:

- Paste it only into WikAiWalk. The app keeps it encrypted on your phone. Never send it to anybody, and don't write it into a chat.
- Most services show a key only once. If you lose it, make a new one.
- The app stops at a monthly budget, which you set under **Usage and costs**. It is 5 in your currency at first. It only counts what this phone uses, so set a limit at the service too, if it offers one.

To paste a key: tap the red button on the map, then **Stories**, **AI service**, and choose the AI. Then open **AI key**, press **Add key** and paste it. The app tests it at once.

The steps come from the pages of the services, read on 26 December 2026. We have not walked through all of them ourselves, so a button may have another name.

### Claude

1. Open [platform.claude.com](https://platform.claude.com/) and sign in or create an account.
2. Open [Billing](https://platform.claude.com/spending/billing) and press **Buy credits**. Credit is lost after a year. A Claude subscription doesn't pay for this. Usage with a key is [billed separately](https://support.claude.com/en/articles/9876003).
3. Open [API keys](https://platform.claude.com/keys/api-keys) and press **Create key**. If it first offers other ways to connect, choose **Somewhere else**.
4. Give it a name, for example "WikAiWalk", and choose how long it lasts. Link it to yourself, and choose one workspace as the scope.
5. Copy the key. It begins with `sk-ant-`.

If the app says that the credit is too low, check that the credit is in the same organization as the key. Source: [Claude's page about keys](https://platform.claude.com/docs/en/get-api-key).

### ChatGPT

1. Open [platform.openai.com](https://platform.openai.com/) and sign in. The account of ChatGPT works too.
2. Buy credit in the [billing settings](https://platform.openai.com/settings/organization/billing/overview). The smallest amount is 5 dollars, and it is lost after a year. A ChatGPT subscription doesn't pay for this, it is [billed separately](https://help.openai.com/en/articles/9039756-managing-billing-for-chatgpt-and-the-api-platform).
3. **Auto recharge** is on at first and buys new credit by itself. Switch it off if you don't want that.
4. Open [API keys](https://platform.openai.com/api-keys), make a new key and copy it.

Source: [OpenAI's page about credit](https://help.openai.com/en/articles/8264644-how-does-prepaid-billing-work).

### Gemini

1. Open [Google AI Studio](https://aistudio.google.com/apikey) and sign in with a Google account.
2. Press **Create API key**. If it asks for a project, choose one or make a new one.
3. Copy the key.

You can begin without paying. Then there is a limit for each day, and Google may use the texts to improve its products. This is not the key for Google's voice, which has [its own guide](docs/GOOGLE_VOICE.md). Source: [Google's page about keys](https://ai.google.dev/gemini-api/docs/api-key).

### DeepSeek

1. Open [platform.deepseek.com](https://platform.deepseek.com/) and sign in or create an account.
2. Top up a small amount. Without credit, DeepSeek refuses to answer.
3. Open [API keys](https://platform.deepseek.com/api_keys), make a new key and copy it.

The same key is good for the internet search: **Global settings**, **Places and internet**, **AI internet search**, then choose DeepSeek. 1,000 searches cost 0.75 dollars. DeepSeek [keeps what it gets in China](https://cdn.deepseek.com/policies/en-US/deepseek-privacy-policy.html). Source: [DeepSeek's prices](https://api-docs.deepseek.com/quick_start/pricing).

### Your own AI

For any other service, or a server of your own, that understands OpenAI's format "Chat Completions".

1. Look in its documentation for the address, which often ends in `/v1`, and for the name of a model.
2. Make a key there.
3. In the app, choose **Your own AI**, enter address and model, and then add the key.

The app doesn't know its price, so its budget is a number of answers.

### Other keys

| For | Guide |
|---|---|
| A natural voice from Google | [Google voice](docs/GOOGLE_VOICE.md) |
| Opening hours and small sights | [Geoapify](docs/GEOAPIFY.md), free |
| Current facts from the internet | [Tavily](docs/TAVILY.md), free, or the key of DeepSeek |
