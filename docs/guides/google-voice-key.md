# A key for the Google voice

With a key of your own, WikAiWalk reads with **Google Chirp 3 HD**, which sounds much more natural than most voices on a phone. Without one, your phone's voice reads.

## What it costs

- Google gives you **1 million characters a month for free**. That is about 450 stories of 2:30 minutes.
- Above that, Google charges **$30 per million characters**, automatically. You need a billing account with a payment card, also for the free part.
- WikAiWalk counts what it sends and changes to your phone's voice at 950,000 characters a month.
- The app can only count what it sends itself, from this phone, since it was installed. Don't use the same Google project for other things that speak, and mind that the count starts again at zero if you delete the app.

Prices: [Google's price list](https://cloud.google.com/text-to-speech/pricing), read on 25 December 2026.

## Get the key

This takes about ten minutes, and a computer is easier than a phone.

1. Open the [Google Cloud console](https://console.cloud.google.com/) and sign in with your Google account.
2. Create a new [project](https://console.cloud.google.com/projectcreate), for example with the name "WikAiWalk".
3. Google asks for a billing account. Create one, or choose the one you have, and link it to the project.
4. Open [Cloud Text-to-Speech API](https://console.cloud.google.com/apis/library/texttospeech.googleapis.com), check that your new project is chosen at the top, and press **Enable**.
5. Open [Credentials](https://console.cloud.google.com/apis/credentials), press **Create credentials**, then **API key**.
6. Under **API restrictions**, choose **Restrict key** and only the **Cloud Text-to-Speech API**. Then nobody can use the key for anything else. Leave "Authenticate API calls through a service account" switched off.
7. Copy the key. In WikAiWalk, tap the red button on the map for the **Global settings**, then **Voice** and **Google voice key**, press **Add key** and paste it. The app tests it at once.

Also set a [budget](https://console.cloud.google.com/billing/budgets) of 1 dollar. Google then sends you an email when something costs money. It is only a warning and stops nothing.

## If it doesn't work

- **The key is refused:** copy all of it again.
- **The key has no permission:** the API from step 4 is not enabled, or the key is restricted to something else in step 6. After a change, wait a few minutes.
- **Payment problem:** the project has no billing account, see step 3.

Never send the key to anybody and never put it on a website. The app keeps it encrypted on your phone. If somebody else has seen it, delete it under [Credentials](https://console.cloud.google.com/apis/credentials) and make a new one.

## What Google gets

The text of the story and of the answers, but not your position. See [Google's data notes](https://cloud.google.com/text-to-speech/docs/data-logging).
