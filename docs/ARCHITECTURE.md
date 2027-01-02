# Architecture

Facts marked with a source were checked on 23 December 2026. Check them again before relying on them for a release.

## Overview

```
GPS ──> Places nearby ──> List, nearest first ──tap──> Story maker ──> Voice ──> Headphones
        (Wikipedia in two languages)                   (AI or plain)   (phone voice)
```

| Module | Contains | Tested with |
|---|---|---|
| `core` | Plain Kotlin without Android: places, languages, story rules, prompt building, settings rules, reading API answers | Fast unit tests |
| `app` | Android: GPS, story service, network, storage, voice, screens | Unit tests with fakes, a few tests on an emulator |

Two modules are enough. Split further only when one becomes hard to work in.

## Decisions

| Topic | Decision | Why |
|---|---|---|
| Language | Kotlin, Jetpack Compose, Material 3 | Android is the only target, and Kotlin has direct access to the background functions the app depends on |
| Android version | Runs from Android 12 (API 31), targets API 36 or newer | Google Play requires API 36 for new apps since 31 August 2026 [1]. Android 12 has its own combined location source. Denis tests on Android 17 (API 37). |
| Build | Android Gradle Plugin 9.5.x with Gradle 9.6 or newer [2], JDK 21 | Current stable versions. Gradle itself needs only JDK 17, but the tests on simulated Android 17 need 21. Pin exact versions in `gradle/libs.versions.toml`. |
| GPS | Android `LocationManager` with the fused provider, behind `LocationSource` | No Google services needed. Can be swapped if field tests show poor positions. |
| Background | A foreground service of type `mediaPlayback`, started by the user's tap on a place | A service started while the app is visible may go on playing [3]. A second one of type `location` runs during a walk, for the vibration. On an automatic tour, the first one has both types. |
| Audio | Phone voice writes each part to a sound file; Media3 ExoPlayer plays it in a media session | Pause, repeat, headphone buttons and phone calls then work the usual Android way. Paid voices can use the same path. |
| Sounds of places | Android's `MediaRecorder` records, and Media3 Transformer makes the recording louder and puts it under a photo as a video | It is from the same family as the player, so no FFmpeg is needed. Recording and making videos are behind `SoundRecorder` and `SoundWorkshop`. |
| Storage | Small JSON files behind `TextStore`, written so that a crash keeps the old file. Settings and profiles are in `settings.json`. `SafeStore` stands in front: it writes what the user has made in the background, lets changes wait while the phone is full, and never writes over a file that could not be read. If the content of `settings.json` is broken, the app keeps a copy as `settings-broken.json` and starts with the profiles of the app (`DefaultProfile`). | Survives restarts and crashes. The data is small and read as a whole, so a database (Room) would only add weight. Add it when something needs real queries. |
| Internet | Android's own `HttpURLConnection` behind `HttpClient`, kotlinx.serialization for the answers | One request at a time needs no networking library. The serialization works in `core` without Android. |
| Keys | Encrypted with a key from the Android Keystore, left out of Android's own backups | A key goes only to its own service, or into a backup, which is always locked with a password |
| Map | [MapLibre](https://maplibre.org) draws the map of [OpenFreeMap](https://openfreemap.org), and the app draws the pins on it. A small map of our own draws the pictures of OpenStreetMap for those who choose them, and on a phone that can't draw the other one | OpenFreeMap allows every use and sets no limit. Its names can be in many languages. MapLibre adds about 5 MB to the APK. The tests here can't run its native code, so it sits behind `LanguageMaps` with a fake |
| AI | One `StoryModel` interface. `ClaudeStoryModel` for Claude, `ChatStoryModel` for ChatGPT, Gemini and DeepSeek | Decided by Denis. The others understand the same format, OpenAI's Chat Completions, so one class is enough. |

## Which places are shown

- The app searches 1 km around the user, in the user's language and in that of the country.
- `Countries` finds the country of the point itself, of the user or of the middle of the map, in a file with all borders. So it works everywhere, without a network, a permission or a service. The borders are those of [Natural Earth](https://www.naturalearthdata.com/), which is in the public domain. `tools/make_countries.py` makes the file from them, simplified. Up to 25 km off a coast still counts as the country.
- Within 3 km of a border, the languages of both sides are compared.
- Where the file has no country, for example on the open sea, the country from the global settings counts. Without one, a message asks for it.
- The user can choose the Wikipedias instead. Then all of them are searched, and nothing is guessed.
- Where a country speaks several languages, the app compares them once and keeps the one with the most articles for the next 5 km, but not across a border.
- A place that both languages know has the same number in Wikidata. It appears once, in the user's language.
- The nearest place comes first. Towns, districts, regions and battles come last, because their point is only somewhere in the middle. The short description of the article decides that, in English, German, French, Italian and Spanish. In other languages the type of the coordinates does.
- Articles that share the exact point of a town are left out, unless they are marked as a building or landmark. They are mostly events and clubs.
- Real answers in English and German were checked: a big city, a coastal city, a small town and a village. The words for French, Italian and Spanish have not met real lists yet.

The list shows `Place`, which so far wraps one Wikipedia article. Another source can later add places or details there.

## How a story stays alive

- `StoryService` starts with the tap and runs until the story ends. Android 17 silences background sound without such a service, and gives no error.
- While a story is prepared, a wake lock of at most 60 s keeps the phone awake, also while the AI writes the rest. The player has its own while it plays.
- The app never speaks unasked. GPS runs while the app is on the screen, during a walk for the vibration, and on an automatic tour.
- When the voice is slower than the player, the player lets the phone sleep. The wake lock is then taken again, so that the next part still comes.
- When the app is swiped away, a story that is heard goes on. One that is paused ends.

## How the automatic tour works

- `AutoTour` in `core` decides, and uses the same `StoryTeller` as a tap. Started with the two feet and without an open place, it takes over the story that is running, or waits for the first place near enough. It looks at each new position, at the end of each story and when a question is over. A place counts within 50 m, as for the vibration, and not with a position that is less exact or older than 30 seconds. Towns don't count.
- While another story runs, or the user asks something, the nearest new place only waits. It is told afterwards if the user is still there.
- A place that the user chooses interrupts: `AutoTour.visit` sets the story aside and `look` takes it up again, before anything else. `StoryTeller` keeps its text and goes on with the sentence that was cut, which it guesses from the time. A story that wasn't fully written yet begins again. Stories can wait for each other. The screen reports the choice through `MapViewModel.picked`, and `visited` brings the map back afterwards.
- The clock follows the voice: a pause by the headphones, a call or a question stops it too. During a pause, GPS is off.
- `StoryService` starts with the tap that holds "Listen" and stays until the end of the tour, also between two stories, because Android would give a later one neither sound nor the position. It has the types `mediaPlayback` and `location` then. The tour has a plain notification of its own, with a clock that Android counts down. While a story runs, the one with the media controls comes on top. They can't share one: on an emulator, Android 14 threw it away as soon as it lost the media controls.
- The media controls of Android 13 and newer show "Stop" only because `StoryService` connects a controller of its own to its session, marked as the one for the notification.
- "Next" on headphones and lock screen skips a story, and is only there on a tour.
- A place goes into "Heard" at the end of its story, and not when it was skipped.
- When Android ends the app, the tour is over. What was walked and heard until then is in the history. When the app is swiped away, a running tour goes on and one that is paused ends.

- `TourGuide` says the sentences between the stories, in the app through `SpokenGuide` with a player of its own. `GuideWords` has them in English. For another language, the AI writes them once when a tour begins, those about the end and those about the sky apart, so that an update only asks for what is new. When an answer leaves some out, the rest is kept, and only the missing ones are asked for the next time. A profile with special wishes has its own ones, in English too: 7 small calls for a tour, 2 of them already for the questions. They are kept under a hash of the wishes, the newest 12, and the usual ones are said where they are missing. After two answers with gaps, a part isn't asked for again until the app restarts. Without any, or when the voice fails, the phone vibrates and the panel has the words in English. A story that begins silences the guide, and a guide that hangs is given up after 40 seconds.
- `SkyWatch` looks at the sky for the guide with each position of a running tour, and so never during a pause. It calculates sunrise and sunset on the phone (`nextSun`), without internet. Every 15 minutes it asks OpenWeather for the weather and the forecast, which are two questions, and after a failure again after 5. A forecast older than an hour counts no more. A step of 3 hours with a chance of 50 percent or more gives a hint as many minutes before it begins as the user has set, or at once when it has begun and goes on for at least an hour. While it already falls, there is none. `AutoTour` lets the guide say each hint once, after the story and before the next one. The hint gets a new `id`, and is said again, when the weather was dry, wet or of another kind in between. One that was cut, for example by a question, is tried once more. At the start, `AutoTour` holds back the first story for up to 4 seconds, until `SkyWatch.hintsForStart` knows the forecast for the length of the tour and the guide has its words. `hintsForStart` always has a word about the weather that is coming. While it asks OpenWeather, it answers nothing, so that nothing old is said. It is a single hint: `inTheCold` and `inTheHeat` turn the kind of the sky into one that holds both. `AutoTour` asks it again when the hint was cut, because a pause can lie in between. `GuideWords` leaves out a sentence of the AI that speaks of the sun where it can be dark. A new `VERSION` there has the sentences about the weather written again, because an old one could be wrong. Without a key, nothing waits. The sentences about the sky are kept for each audience, those about the end for everybody.

## How the way is drawn

- `WayRecorder` in `core` draws, for a tour (as its `TourLog`) and for a walk with the two feet. `WayTracker` leaves out positions that are less exact than 30 m, smooths small jumps, and adds nothing while the user stands. After a minute without a position there is a gap.
- `WayService`, of type `location`, keeps a walk going with the screen off. On a tour, `StoryService` does that. After 30 minutes in one place, the drawing rests and a notification says that the way waits.
- About once a minute it writes `way-now.json`, so that hardly anything is lost when Android ends the app. A walk then waits for an answer, and a tour goes into the history.
- `Tours` keeps the finished ones in `tours.json`. A way is an encoded polyline, about 5 letters for a point and at most 4,000 points.
- The steps come from the step counter in the phone, which counts without waking it. It needs Android's permission for the physical activity.
- The map on a postcard is drawn by MapLibre's `MapSnapshotter` in the style of the app. When that isn't possible, the pictures of the usual map are used, and then a plain ground with the way on it.

## How the AI tells a story

- `AiStories` asks after the tap. The prompt holds the general rules, the profile's words, the language and the article, marked as material. Only the first 40,000 characters of a very long article are sent, to limit the cost.
- The voice starts with the first complete sentence, while Claude still writes the rest.
- The user sets the longest length, 2:30 minutes at first. The prompt turns it into words, at 130 per minute, so the real length can differ a little.
- Finished stories are saved with the article's revision, the profile's words, the language, the longest length, the prompt version and the model. The same story is never paid for twice.
- When a service is overloaded, the app tries again after 2 and after 5 seconds. Only then it reads the plain article and says why. It never changes to another AI by itself (Denis). A tap on the guide in the message asks the same AI again.
- The usual model of each service is its cheapest one, decided by Denis. For Claude that is `claude-haiku-5-5`, with low effort, because a retelling needs little thought and the user is waiting. If the user chooses Opus 5.6 or Fable 5.2, Anthropic keeps the requests for 30 days.
- Claude is called over plain HTTP. The official Java library is 58 MB, more than three times the whole app.
- A question goes to Claude with the article, the story and the last ten answers. The story waits meanwhile and then goes on with the sentence that was cut. No voice says when a sentence begins, so `sentenceStart` looks for the pauses in the sound file. Google's files are compressed, so the phone decodes them first. `WayOn` says what comes after the answer, and the AI writes a line that fits it, in one of the ways of `WayBack`. In the last sentence, it can end the story with a goodbye and the line `THE-END:`, which `SearchWish` takes out. The phone's own dialog turns speech into text, so the app needs no permission for the microphone.
- Estimated cost, not measured yet: at $0.10 per million tokens in and $0.50 out, an article of 5,000 tokens and an answer of 1,000 tokens cost about 0.1 US cents with Claude Haiku 5.5, and about 4 with Opus 5.6. The app shows the real numbers below a story while we test.
- The user chooses the service for all profiles. Each has its own key, saved under the name of the service. So a key never goes to another server.
- ChatGPT usually uses `gpt-6-luna`, Gemini `gemini-3.5-flash-lite`, both at low effort, and DeepSeek `deepseek-flash` without thinking. The user can choose another model of each service. `AiModels` holds the list with the prices, from the pages of [Anthropic](https://platform.claude.com/docs/en/about-claude/pricing), [OpenAI](https://developers.openai.com/api/docs/pricing), [Google](https://aistudio.google.com/docs/pricing) and [DeepSeek](https://api-docs.deepseek.com/quick_start/pricing), December 2026. A typed model counts like the most expensive one of its service. Google doesn't say if Helium and Carbon take the effort in OpenAI's format. Models, prices and the format were checked in the documentation of [OpenAI](https://developers.openai.com/api/docs/models/gpt-6.2-sol) and [Google](https://ai.google.dev/gemini-api/docs/openai) in December 2026. No real key was tried. Google's answer to a wrong key is a real one.
- DeepSeek uses `deepseek-flash` without thinking, so that the story begins sooner. [Its price](https://api-docs.deepseek.com/quick_start/pricing) is half outside the busy hours in China. The app always counts the higher one. No real key was tried.
- Up to version 0.37 there was also the user's own AI. `SettingsKeeper` and `KeyKeeper` drop what is left of it. Otherwise its name would make the saved settings unreadable.
- Every request goes through `GuardedStoryModel`. It asks for the user's monthly limit (about 5 dollars at first) and for "only on Wi-Fi" before anything is sent. `CostMeter` adds a guess first and replaces it with the tokens that Claude reports. When an answer is cut off, the guess stays. The prices stand next to each model.
- The user can replace the general instructions. The app then adds that only facts from the article count, whatever the user has written. Questions get the user's instructions too. The usual instructions are not saved with the settings, so a new version can improve them.

### The building blocks

`StoryPrompt` makes every prompt of blocks: story instructions, the words of the profile, `Audience` with age and number of listeners, language and length, and the fixed rules of the app. `PromptBlock` keeps them apart, so the settings can show the same text that is sent. The words of the profile win when they name other listeners. The listeners also count for the summary of a tapped place. No answer of a real AI to the different listeners was checked yet.

## How the voice works

- `AllVoices` joins the voices of the phone and those of Google. With a key, a Google voice is the usual one. The user can choose any voice for each language.
- `GoogleVoice` sends each part of a story to Google Chirp 3 HD and gets an Opus file back. It uses the user's own key, over plain HTTP like Claude.
- `CharacterMeter` counts every text before it is sent, also samples and tests. At 950,000 characters in a month, by the time in California, Google is no longer asked. When the number can't be read or saved, Google isn't asked either.
- The user can choose woman or man for the Google voices, for all profiles or for one. A chosen voice that doesn't fit is dropped, and the first one that fits becomes the usual voice.
- Speed and pitch are changed by the player on the phone, not by Google. So they work for every voice and at once, and cost nothing. Google [names no pitch for these voices](https://docs.cloud.google.com/text-to-speech/docs/chirp3-hd) except in the SSML tag `prosody`, and [counts such tags as characters](https://cloud.google.com/text-to-speech/pricing).
- A tap on a voice plays a sample. Samples of Google are kept in the cache, so each one costs its characters only once.
- Another voice counts at once, also for a story that has begun. `PlayerNarrator` keeps the text, and speaks it again from the start of the current part. A paused or finished story does so when the user goes on or repeats it. It deletes the sound files of the story before, and never begins the new ones until that is done.
- When a Google voice fails, `PlayerNarrator` lets the phone's voice read the rest of that story. For one minute, Google isn't asked again.
- A real key was never used in the tests. Google's answer to a wrong key was checked. That Chirp 3 HD accepts a plain API key is not in Google's documentation of the voice.
- [Guide for the key](guides/google-voice-key.md)

## How sharing and backups work

- `SharedFile` writes and reads every `.wikaiw` file. The outside is JSON and says which app, version and kind it is. Profiles follow, readable, and there is no field with a key. A backup is compressed with GZIP and then encrypted. Up to version 0.48, profiles could be encrypted too, together with keys. Such a file still opens, and its keys are ignored. Anybody can write a readable file, so values that could harm are left out: the language of a profile must look like one, because it becomes a part of Wikipedia's address.
- `PasswordCipher` uses AES-256 in GCM, which also notices every change. The key comes from the password with PBKDF2-HMAC-SHA256 in 600,000 rounds, [as OWASP advises](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html), because short passwords are allowed. Salt and nonce are new for each file. All of it is part of Android, so there is no new library.
- A wrong password and a changed file look the same, so they share one message. A file that was not written by the app and one of a newer version have their own.
- `Sharing` reads a file completely before anything changes. "Only add what's missing" also gives a place that is here already the star or the story that only the backup has. The keys of a backup are saved first, all or none, because only they can fail. `SharedFile` stops at 20 MB, also for what a small file unpacks to.
- `Backups` writes into `Documents/WikAiWalk`, which the app makes by itself (Denis), or into a folder that the user chooses in Android's file list. Neither needs a permission for files. After a new installation, Android hides the older files in `Documents/WikAiWalk` from the app. They stay there, and the user can open them: the list of files opens in that folder. The app no longer tidies them up, unless the user has chosen this folder in the list. The names begin with the name of the app, so WikAiWalk and WikAiWalk-test can share a folder. It reads each file back. Only then it deletes older ones, and only those that it has written by itself, by their name.
- `PhotoBackup` saves the photos beside the backups, in the folder "WikAiWalk photos". A backup only lists them, so seven daily ones don't need the space seven times. Each photo is in a file with a random name and a random key of its own (`PhotoCipher`: AES-256 in GCM, in pieces of 1 MB). The key stands only in the locked part of the backup, so a new password needs no new files, and an old password doesn't open newer photos. `backup-photos.json` on the phone knows what is saved. A photo is deleted from the folder when no backup that is still there lists it, and only if this installation has saved it.
- A sound is saved like a photo, in a locked file of its own, whatever size the photos have. An older backup without sounds still opens.
- `PhotoReturn` brings them back. One chosen file gives no access to the files beside it, so the user chooses the folder too, also a second time when it was the wrong one. What is still to come is in `coming-photos.json`.
- `PhotoWork` does both, one thing at a time, in the app and in a `PhotoJob`, so that Android lets it go on when the user leaves. Android stops such a job after some minutes. Then, and after a restart, it goes on with the next photo. For every folder that isn't on the phone itself it waits for Wi-Fi.
- `BackupJob` runs once a day through Android's `JobScheduler`, at a moment that Android chooses. The password for it is encrypted like a key.
- Nothing readable is written on the way. A shared file lies in the cache until the next one, as it is sent.
- Most apps hand over a `.wikaiw` file only as "some file". `MainActivity` therefore offers itself for all files without a known type, and looks inside.

## How the legal part works

- `Consent` keeps the number of the terms that were accepted on this phone, in a file of its own that no backup has. `MainActivity` shows nothing else before. Raise `Consent.TERMS` only when everybody has to accept the terms again.
- The texts stand in `res/values/legal.xml`. No lawyer has checked them. They say what the app really does, so whoever changes what a service gets changes the privacy page too.
- `collect…Licences` in `app/build.gradle.kts` puts the texts of the licences and a list of all libraries into the app. A test fails when `Software` doesn't know one of them.
- What must not stand in this public repository comes from a file `legal.properties` next to `gradlew`, which Git ignores. Without it, the app is complete. GitHub is then the only contact, also for what is wrong in a story.

| Name | Meaning |
|---|---|
| `providerName`, `providerAddress`, `providerEmail` | For the imprint, besides GitHub. Only shown when all three are there. `\n` begins a new line of the address |
| `providerNumber` | Company number, may be missing |
| `reportAddress` | `https://` address that takes a form |
| `reportFields` | Names of its six fields, with commas: story or answer, reason, text, place, AI, version of the app |
| `reportReceipt` | Words that its answer has only when the report is saved |
| `reportReceiver` | Who stores the reports, for the privacy page |

- `FormReportSender` believes only the receipt, because a page that asks to sign in also answers without an error. It was tried with a stand-in, not yet with a real form.

## How the guided start works

- `GuidedStart` saves each step at once, in a file of its own. So the user is back on the same step after copying a key elsewhere, also when Android has closed the app. Without this file, it begins only when there are no settings and no keys, so not after an update.
- Keys go through the same `KeysViewModel` as in the settings, but they are tested before they are saved. A refused key is never saved, except for OpenWeather, which refuses every new key for up to two hours. One that can't be tested right now is saved only when there was none before.
- What is pasted is tested at once. What is typed waits for the button, so that no half key goes to a service.
- When a file brings a key for another AI than the chosen one, and the chosen one has none, that AI is chosen. This doesn't replace an AI that has a key.

## How the vibration works

- `NearSights` decides: a sight from Wikipedia within 50 m, and at least a minute between two. The same one counts again after 5 minutes, or what the user has chosen up to a day, but only when the user has left it in between. Only a position that is surely elsewhere counts as leaving, so a weak one inside a house or a closed app changes nothing. Sights that stand together are one signal. Towns don't count, nor does a position that is less exact than 50 m.
- `WalkService` runs from the moment the user opens the app, but not before the user has agreed on the first screen, and goes on with the screen off. Android shows its notification, with a button to stop. It ends when the vibration is switched off, when the app is swiped away, or when `WalkWatch` says that nobody walks: after 30 minutes in one place, after 10 if the user hasn't walked since the app was opened, and after 30 minutes on a ride. During a pause of a tour it rests too, and doesn't vibrate.
- GPS gives a position every 2 seconds while the main map is visible, and every 10 seconds on the other pages and in the pocket, see `gpsPauseMillis`. In a car or a train, from 25 km/h, it is every minute, and nothing is searched until the user walks again. A tour and a way that is drawn keep their 10 seconds.
- It asks Wikipedia for the places along the way, at most every 300 m, as the list does. With the screen off it is up to 600 m, where the last answer was wide enough: `Search.coveredMeters` says how far it knows every place. Small sights are not searched with the screen off, because they cost credits.
- `AndroidVibrator` vibrates as an alarm, near a sight and when the user chooses a pattern. On a simulated phone with Android 13, Do Not Disturb and "notifications don't vibrate" both held back a vibration as a notification, but not as an alarm. When the user has switched off every vibration in the phone, nothing gets through. The setting says so and opens the settings of the phone.
- Tested on 26 December 2026 on a simulated phone with the screen off. The battery it needs was not measured.

## How the translation works

- `Translations` decides, `MlKitTranslator` translates with [ML Kit](https://developers.google.com/ml-kit/language/translation/android) on the phone. It costs nothing, and the text stays there. AI stories need no translation, because the AI is asked for the language of the profile.
- Each language is one download of about 35 MB. English is built in, and everything goes through it, so German to Spanish needs two downloads. On Wi-Fi this starts by itself. On mobile data the card says how much it is and has a button.
- ML Kit waits for ever without internet. So the app looks for a connection first and gives up after 5 minutes. A story waits at most 60 seconds for the translator.
- `StoryTeller` translates the plain article part by part. A part that fails is read as it is.
- The switch on the card tells the story again from the start in the other language.
- Names in the text can be translated by mistake. The title of the card is never translated.
- Google [asks for its name](https://docs.cloud.google.com/translate/attribution) next to every translation. The line on the card says so and links to Google Translate. Its official badge "powered by Google Translate" stands below that line and at the bottom of a postcard with a translated text, unchanged. The rules of [ML Kit](https://developers.google.com/ml-kit/language/translation/translation-terms) ask for this on the phone too. The settings say that translations can be wrong, in Google's own words (checked on 30 December 2026).
- Tested on 25 December 2026 on a simulated phone with the real translator from German to English: understandable, but sometimes clumsy. The download by the app itself and the speed on a real phone were not tested.

## The size of the app

There are two APKs of each version, only for Denis. The normal one is the build type `release`: `app/shrink.pro` lets R8 remove what the app and its libraries never use and shorten the rest, without renaming anything. It has the same name for Android and the same test key in each version, so profiles and keys stay. The build type `trial` is the same app as "WikAiWalk-test", with the name `app.wikaiwalk.test` for Android and a yellow icon. So it installs next to the normal one and has its own data.

In version 0.57.0 the APK went from 23.7 MB to 20.0 MB, with the same functions:

- R8 also works on the code of the app and of ML Kit. Before, both were kept whole.
- Of the libraries' own texts, only the English ones stay, as the app is in English. These are mainly words that a screen reader says.
- `tools/pack-apk.sh` compresses the finished APK again with Zopfli, which takes longer but unpacks to the same files.
- Since 0.98.1, what nobody reads while the app runs stays out: see `packaging` in `app/build.gradle.kts`.

About 15 MB of the rest are three parts in C++: the translator (6.8 MB), the reader for names on the map (4.4 MB, and 1.3 MB for its model) and the map (3.9 MB). Google also offers the reader without its model, loaded through Google Play services. That saves almost 6 MB, but names on the map can then only be tapped on phones with these services, so it was left out.

The unit tests don't see what R8 removes. After a new library or a change to that file, start the small APK on a phone or an emulator, open a place, translate it, and listen to it.

## How opening hours and small sights work

- `GeoapifyClient` asks [Geoapify](https://apidocs.geoapify.com/docs/places/), with the user's own free key, and only when the user taps a place. The switch "small sights" is off at first. With it, the app also searches for the 100 nearest sights of OpenStreetMap within 1000 m while the user walks or looks around.
- `OpeningHours` asks Geoapify's Place Details for the point of the place that the user taps. [It answers with the smallest thing at that point](https://apidocs.geoapify.com/how-to/place-discovery/place-details-by-id-or-coordinates/), which is often not the place. Then the app searches 250 m around it and asks for the details of what it finds, together for at most five credits. An answer only counts if it is the same article of Wikipedia or Wikidata, or the same name nearby. When there are no hours, the card says why: no key, nothing known, or a failure.
- `NearbyAmenities` finds toilets, drinking water and benches, only after a tap on the "i" of the map: the 20 nearest of each kind within 1 km, with one request and one credit per kind. What was found is kept for 30 days (Denis), also when the app is closed, and distance and order follow the user. It is asked again only when the user has walked so far that a nearer one could be missing. An answer with 20 spots is full, so it counts only as far as its last one. Older answers help when Geoapify can't be reached. Private ones are left out. Toilets with wheelchair access are a question of their own with `conditions=wheelchair.yes`, for one more credit and only after a tap on the wheelchair, because 20 other ones can be closer. Only those whose answer says so count. Changing tables are one more question like that, with the category `amenity.toilet.changing_table`, only after a tap on the baby. Where the table is comes from `changing_table:location` of OpenStreetMap, which is often missing. This was never tried with a real key, also not if cafés and shops are among them. Answers saved before 0.99.0 don't know of any table, so the sign on a toilet can be missing for up to 30 days. `AmenitiesState` decides what the list and the map show. Not in the list of the 100 small sights, because these have no names. With a real key on 1 January 2027 (Denis), fee and wheelchair access came along. Opening hours are not confirmed yet.
- Cash machines, pharmacies, police and hospitals come the same way, all at once. A request costs the same for any distance, so police and hospitals are asked for within 10 km at once, with the filters `circle` and `countrycode` together, so that 20 from across a border can't be all that comes. `OwnCountry` asks Geoapify's reverse search for the country, for one credit, because the borders in the app are up to 1 km wrong and Geoapify has its own codes for some islands. Where `Countries` sees no other country within 3 km, the answer counts for the whole country. Near a border it counts for 30 m. An answer that was saved in another country isn't used. They were never tried with a real key. `openNow` works out from the hours of OpenStreetMap if something is open. It knows days, times and "off", and says nothing when there is anything else in them, such as months or remarks. It doesn't know public holidays.
- `CountryGuide` has the AI write about a country once, and keeps the text. `CountrySources` asks Wikivoyage and GOV.UK one question each and cuts the answers down, and keeps them for 7 days for a second language or another try. `CountryPrompt` holds the rules, `CountryInfo` reads the lines of the AI, and `LanguagePlaces` takes the language of a region from the nearest town. `CountryFacts` has what never changes, in the app. `CountryTexts` has the fixed words of the page in four languages, and `Translations` writes the others on the phone. See [COUNTRY_INFO.md](COUNTRY_INFO.md). `FamilyFacts` holds what official pages say for mothers and fathers, and names what the AI is asked for.
- `TravelGuideFinder` looks for the articles of Wikivoyage about the town and the country when the page about a country opens. It costs nothing, and what it found is kept for 7 days for each square of about 1 km. Wikivoyage runs the same software as Wikipedia, so `WikipediaClient` asks both, but with a client of its own, so that a busy Wikivoyage lets no request to Wikipedia wait. An `Article` with `isVoyage` is told by `StoryTeller` like any other, and `isOffMap` keeps it out of places, "Heard" and tours. `VoyageText` leaves out the practical parts. Regions are left out, as with Wikipedia.
- `EmergencyNumberList` reads the emergency numbers from a file in the app, see [EMERGENCY_NUMBERS.md](EMERGENCY_NUMBERS.md). `EmergencyCountries` takes the country from `Countries`, asks nobody, and saves the last country with its time in `last-country.json`, without the position. Nobody gets it. The phone app is opened with `ACTION_DIAL`, which only fills in the number and needs no permission.
- Geoapify was chosen by Denis on 25 December 2026. The free public Overpass server without a key answered none of about ten requests that day.
- `NearbySights` searches again after 300 m and keeps answers for a week. It runs next to the search in Wikipedia and never holds it up. `CreditMeter` stops at 3,000 credits a day.
- A sight and an article are the same place when their Wikidata numbers match. Without numbers, the Wikipedia link counts, or the same name within 200 m.
- A sight without an article becomes a place of its own. Its text is a few facts in English, and the AI is told that there is nothing more. Its link leads to OpenStreetMap.
- Small memorial plates of the kind "Stolperstein" are left out, because some towns have hundreds of them.
- The format of the answers comes from the documentation. A real key was never used.
- [Guide for the key](guides/geoapify-key.md)

## How "Your places" works

- `YourPlaces` keeps each place with all that its card needs in `your-places.json`. So a starred place opens without internet and from far away. Pictures come from the usual cache, or are loaded again.
- The same place in another language is one place, when its number in Wikidata is the same.
- A star is never dropped. Of the places that were only heard, the last 500 stay.
- `HeardList` removes places from "Heard" and brings them back. The list and the pins (`HeardPlaces`, `heard.txt`) are two files, and it always changes both. For that, a place remembers its keys in other languages. When the list is empty, no pin looks heard. An undo keeps what has happened since: a star, or a story heard again.
- Photos have their own copy of their place in `photos.json`, so nothing of this touches them.
- A file that can't be read is kept as `your-places-broken.json`, and the lists start empty.

## How a place gets another name

- The app shows the title of the article in Wikipedia, which can stay behind when a place gets a new name.
- `OwnNames` keeps what the user calls a place, in `own-names.json` and in a backup. It is found by the article or by the number in Wikidata, so it also counts in another language. `Article.name()` shows it in the lists, on the card, on the map, with the photos and on postcards. Stories, searches and links go on with the title, because nobody else knows the user's name.
- `NewNames` looks for a newer name when the user opens a photo of a place, only with a key for Geoapify. Wikidata tells all names of the place, and Geoapify the names within 100 m, for one credit. A name only counts if both have it, so the house next door is never offered. Nothing is offered while OpenStreetMap still has the title or a translation of it. The answer is kept for 30 days.
- `NameHelper` helps in the sheet behind the pencil. `others` gets all names from Wikidata, free, and puts those in the languages of the user and the place first. `ask` runs only after a tap: a search with the title and the town if the user has switched it on, then the cheaper AI with title, names, first sentences and pages, never with the position. A page is linked only if the name really stands in it. After a failed search the AI answers without pages, and the sheet says so. Answers are kept while the app is open, so a second tap costs nothing.
- The app never changes a name by itself (Denis). "Keep" saves the title as the user's choice, and so the question never comes again.
- Without a key, internet or an answer there is no hint and no message, because the photo is complete without it. The pencil always works.
- A photo without a known place or object gets its name from the user alone. `Photos.nameByHand` keeps it in the photo itself, as an object without an article, so it needs no internet and is in a backup.
- Geoapify's search for places has no category for some things, such as a dance hall. So `namesAt` uses its reverse search with `type=amenity`. This was never tried with a real key.

## How photos work

- **The date.** `PhotoDate.best` takes the first one that can be right: written in the photo, from the gallery of the phone, of the file. Without any, the photo is `isUndated` and says "No date yet". `Photos.giveDate` keeps the date from the user, and `Photo.foundAtMillis` the one before, by which a backup knows the photo again. The file on the phone is never changed. A photo for which the app has noted the position of the phone or the weather keeps its date (`Photo.mayChangeDate`). The tours choose their photos by date, so another date can move a photo into a tour or out of it.
- **Taking one.** The camera app of the phone takes it, so the app has no permission for the camera. A tap on the camera button opens it at once, and holding the button opens the photo picker. Whoever doesn't know that finds both behind "Add a photo" in "Your places". Two quick taps open the camera only once. It writes into a file of the cache, which `AndroidPhotoFiles` copies into the album WikAiWalk of the phone. Photos of the phone come from Android's photo picker, which gives the app only the chosen ones. `PhotoFiles` is the interface, and nothing in it throws. `PickPhoto` asks the picker for the position in a photo, and the user decides with a switch there. If Android keeps it back, it writes zeros or nothing, and `Spot.of` takes neither.
- **The gallery.** `Photos` keeps for each photo its address in the phone, its time, its place or thing and its position in `photos.json`. For a photo taken with the app it also notes where the phone was, if that is known well. Nobody gets this. It orders the gallery, and the answer of the AI is compared with it. The pictures themselves are never copied. The link lives as long as the photo is on the phone. A file that can't be read is kept as `photos-broken.json`.
- **While another app is open**, Android may end WikAiWalk. The place that the photo is for is in the `SavedStateHandle` of `PhotoViewModel`, so nothing is lost.
- **A photo with a position** first shows the sights around it, from Wikipedia and without the AI. Then the AI gets the names of these.
- **Asking the AI.** `PhotoFinder` sends a picture of at most 1,400 points, so that signs can be read. It is written anew, so the time and the position in the file don't come along. With it go the names of up to 30 places within 500 m of the photo, the nearest first and without distances. If nobody knows where the photo was taken, it is the places around the user. The answer is one JSON object with the number of a place, or with a name. It also says if it is a place or a thing, and if the AI has read the name, knows it or only guesses. `PhotoFinder` compares the place with where the photo was taken. More than 300 m away, the page says "Probably not" with the distance and shows the places nearby. A guess is dropped unless the place is that near. In both cases Geoapify is asked for the street where the photo was taken, with the user's key and for one credit, if the position is known to 100 m.
- **The model** is the one the user has chosen, if it can see. Otherwise it is the usual one of the same AI, see `AiModel.seesPhotos`. A photo counts in the costs, but not as a story or a question.
- **A name that isn't in the list** is looked up in Wikipedia: first the exact title in up to three languages, then a search whose result must have a similar name. For a photo of just now, the place must be within 100 km. "Just now" means taken with the app less than 10 minutes ago.
- **Things** (`Thing`, `Article.isObject`). The one answer already has a short text, so nothing more is paid until **Listen**. A work with a name of its own is looked up in Wikipedia, and only an article with such a title counts. An ordinary thing or a sign isn't looked up. Without an article, `AiStories.aboutObject` tells the story from what the AI saw and the sign says, without an internet search, and `StoryPrompt` forbids guessing the maker, the age and the origin. A thing stays with its photo and is never in **Heard**.
- **Close together.** `CloseTogether` puts the photos within 150 m of the spot with the most others into a group, then goes on with the rest. A thing counts with its own position, a photo without one with that of its place. The names "Near …" come only from places that are already known, so opening the page asks nobody.
- **On the main map.** `PhotoViewModel.isOnMap` hides the page of the photo, which waits as it is, also while the AI looks at the photo. `MapViewModel.showPhoto` remembers how the map was, and `leavePhoto` brings that back. Only a place that the user has opened meanwhile stays open, because the photo may be of it.
- **Sharing.** The app never gives away the photo itself. It writes a new picture of at most 4,096 points into the cache, without any note in it, and Android's list of apps gets that. The next sharing deletes the copies that are older than an hour.
- **Sharing with sounds.** Android advises against sending pictures and sounds together, so a photo with its sound becomes a video that shows the photo (`Media3Workshop`). The user ticks the sounds. If a photo is on a postcard, the postcard becomes the video and the photo stays a picture, so no sound goes out twice. If a video can't be made, the picture goes alone, and a message says so.
- **Postcards.** `postcardsOf` groups the ticked photos by place, in the order of the ticks, and an object with a name has its own. `PostcardTexts` gets the first two sentences from Wikipedia, in the user's language if the phone can translate without a question, and waits at most 15 seconds for all of them. `PostcardDrawing` draws each one, 1,200 points wide, into the folder of the copies. The frame has the shape of the photo (`PhotoFrame`). Without internet the text is missing, without weather its line. If the first photo is gone, the next one of that place is taken. If no postcard can be drawn, a message says so and the photos can still be shared. The text with the links goes along only with a single picture, because Telegram drops it with several and WhatsApp is said to repeat it below each. Below the name stand the country, the date, the time and the weather (`Moment`, `CardParts`). The country comes from the borders in the app, so nobody is asked. A photo from the phone has the date of `PhotoDate`, or that from the user. When there is none (`Photo.isUndated`), the postcard shows no date instead of a wrong one. A postcard doesn't say where the user stood. A place without a pin may have the position of the user, so its link holds only its name, and the link of an object is that of its place.
- **A place as a talking postcard.** `PlacePostcardViewModel` leads from the question for a picture to Android's list of apps, `PlaceCardDrawing` draws the card, 1,800 points wide. A photo that is higher than wide fills the left half, and the text moves to the right one. The map is asked for in the language of the app's map, with the place in its middle.
- **The story on it.** `StoryTeller.whole` knows a story only when nothing of it is missing. `ToldStories` keeps the newest 100 in `told-stories.json`, in the app's own folder and not in a backup. Only a place that stands in "Heard" can speak. Each profile has its own story of a place, and the postcard takes only that of the chosen one (Denis). So no AI is asked again, and the words are those that the user has heard. Of a whole article that was read out without an AI, the postcard gets about the first 2,500 letters.
- **Its sound.** `StorySound` lets the chosen voice write each part into a file and joins them with a short pause (`WavWriter`, 48,000 points a second in mono, because the voices use different numbers). Parts that `PlayerNarrator` still has are not spoken again, so Google counts no character twice. `Sound.tuned` gives it the speed and the pitch of the profile, as the player does. If a Google voice fails, the phone's voice speaks the whole story, never both in one. `Media3Workshop` then makes the video. The sound is kept until the page is closed, so listening to it first and then sharing makes it only once.
- **While it is made**, and while a photo gets its sound, the sheet is busy (`BottomSheet`): a tap beside it or the back button doesn't end the work, only its own buttons do, and the screen stays on.
- **The weather of now.** For a postcard of a place without a photo, and for that of a tour that has no photo with weather and ended less than an hour ago, OpenWeather gets the position of the place. The app waits a few seconds at most. A tour keeps its weather.
- **The weather of the places on a tour.** When the story of a place begins, also on a walk that is drawn, `WayRecorder` asks `PlaceWeather` for the weather there, and the place keeps it. It is the one of the map or of another place when that is less than 2 km away and 10 minutes old, otherwise OpenWeather gets the position of the place. Without a key, an answer or the switches of the weather, the place has none.
- **Removing.** One photo or all ticked ones, only from the app or also from the phone. The question looks the same for one and for several, and "Only from WikAiWalk" is always chosen first. Photos that the app has saved itself it deletes alone. For all others, Android asks the user with a question of its own (`MediaStore.createDeleteRequest`), which needs the number of the photo in the gallery. `galleryNumber` reads it from the address that the photo picker has given. A photo without one, for example from a cloud or another user of the phone, can only leave the app, and the question says so. Android asks about a photo that can't be opened too, because it may still be on the phone. Until the user has answered Android, nothing leaves the list, and without a yes everything stays. One that the phone doesn't let go stays in the list and stays ticked, with a message.
- **Sounds.** `Sounds` keeps one sound for each photo, with its length and its small wave, in `photos.json`. The file is in the app's own folder, so other apps don't see it, and it goes when the photo leaves the app. `AndroidSoundRecorder` wants everything around the phone, not only voices. It takes the unprocessed microphone if the phone has one, otherwise the one for voice recognition, where Android asks phones to leave out noise filters. It records up to 5 minutes, in stereo if possible. Afterwards `Loudness` raises the whole recording evenly, so quiet stays quieter than loud.
- **An interrupted recording.** The format (AAC in ADTS) can be played however it ends. `recording.json` knows the photo, and the next start of the app adds what was recorded. Leaving the app stops the recording and keeps it, so nothing records unseen and no service is needed.
- **The weather.** After a photo with the app's camera button, `PhotoWeather` asks OpenWeather for the weather of now, with the user's key, and saves number, degrees and day or night with the photo. It knows the photo by its address, because that may have moved or be gone when the answer comes. The page doesn't wait for it. After a lost connection it tries again after 20 seconds, 2 and 10 minutes, but never more than 15 minutes after the photo. The words and symbols are our own, see `Sky`. The degrees follow the phone, unless the user has chosen °C or °F. A backup has the weather too, a shared copy doesn't.
- **The weather on the map.** `MapWeather` asks OpenWeather for the weather where the user is, as long as the map is on the screen, and keeps it only in the memory. Opening the map again asks no sooner than the chosen minutes, and OpenWeather has nothing newer more often than [every 10 minutes](https://old.openweathermap.org/appid). After a lost connection it tries again after 5 minutes. After 2 hours the old weather goes. A tap asks for the weather, the forecast and the air, which are three questions, and again after a minute at the earliest. The hours are steps of 3, and the chance of rain is for the 3 hours before each, so the app says "around". After a move by hand, `weatherSpot` decides whose weather it is, once the map has stood still for 2 seconds, and OpenWeather gives the name of the place. For a place away from the user, `MapWeathers` has a second `MapWeather`. So the weather of one place never stands at another one, and the own one stays for the way back. Nothing is on the map until the answer comes. OpenWeather tells the time zone there (`WeatherReport.zone`), and the window uses it. The window shows the rest of today and the four whole days that the 5 days of the forecast hold. A day has its wettest weather if rain is likely, otherwise that of 13:00.
- **Not tried yet** with a real key. How well each AI knows places is only known from real photos.

## How the link on the card works

- `webLink` decides what the browser opens. The place's own website comes from Wikidata, or from OpenStreetMap for a sight that Geoapify found. Without one, it is a search with the name, the town and "opening hours" in the language of the profile.
- The address of the search is a setting with the placeholder `{search}`. A profile can have its own. Google is the usual one. Only an address with `https://` and the placeholder is saved.
- Wikidata is asked when a card is opened. Until it answers, and when it doesn't, the button searches without the town. The search engine gets nothing until the user taps the button.
- It needs no key and costs nothing. Denis chose it on 25 December 2026 as the simple way to what is current.

## How the AI internet search works

This one is off until the user switches it on.

- It starts together with a story, after "Listen", and never when the card of a pin is opened. The next section has the exception. `WebFacts` leads it. The first words of the story don't wait for it.
- `PlaceNames` asks Wikidata for the town and the website of the place. A place that Wikidata doesn't know is not searched, because the wrong castle could be found.
- `TavilyClient` makes two searches: one for opening hours and prices, one for events and tips. The place's own website is preferred. Wikipedia and its copies are excluded in the question, and once more when the answer is read.
- `WebSearch` is the interface of both searches. `DeepSeekSearch` asks [DeepSeek's Search API](https://api-docs.deepseek.com/guides/search/), which costs 0.75 dollars for 1,000 searches. It uses key, budget and switch of the AI DeepSeek. It can't exclude Wikipedia in the question, so the app asks for ten pages and keeps five others. The AI that the user has chosen sums them up, as with Tavily. Built from the documentation, no real key was tried.
- The AI of the user picks the facts out of the pages, with the prompt in `FactsPrompt`. It uses the cheapest model of the service, also when the user has chosen another for the stories. When that one fails, the chosen one takes over, once, as in every small job (`AiStories.sumUp`). Each line must name the number of its page. Lines without one are dropped, so every fact on the screen has a source.
- The bubbles on the card show the facts with page and date. They come below the buttons, so they don't move "Listen".
- **Numbers for the voice.** `ReadAloud` writes them as they are spoken just before any voice gets them: "1888/89" as two years, "1,9 million" with the word for the comma, "km²" and, in German, short forms like "v. Chr.". So saved stories sound right too and nothing is paid again. The screen keeps the text as written. The words are there for 12 languages; the others only get the years.
- **Questions:** the AI gets the article first. When it has no answer there, it writes a line `WIKIPEDIA:` with the title of another article, and then one short sentence that asks for a moment. `SearchWish` takes the line out. The sentence is only spoken when the answer takes longer than 4 seconds, and only one for each question (Denis: less talk). The screen shows at once what goes on. The mark comes first, because otherwise an AI begins with half an answer. The next call gets what was already said, so that nothing is said twice.
- **Articles from an answer:** `Questions` keeps which articles were read, and a tap has one told by a second `StoryTeller` with its own player, `topics`. So the story of the place keeps its spot, and the same fallbacks count. `AiStories.tellTopic` writes the story with all settings of the profile and saves it. What waits goes on from the inside out: first the answer ends, then the article goes on, then the story of the place. The lock screen and the headphones control the article while it is there.
  - `MoreArticles` searches this title in the language of the article, then in that of the user, then in English. For a place without an article, the languages of the country take the place of the first. It reads up to 12,000 letters of the best article and the beginning of the next two, in at most 12 seconds. That is 2 requests in most cases, and needs no key.
  - The guide bridges a long wait with another sentence each time, in one of the ways of `Moment`. When the internet is asked first, it says that it looks there. It says only once at each place that the articles can be tapped (Denis).
  - Only hits whose title or beginning has more than half of the words are read and offered (`fits`), because the search also finds texts that have them only somewhere. Words like "house" or "church" don't count, because thousands of places have them. When the words are the name of the place, a hit more than 30 km away is another place. The AI that answers gets the names of all that were found, and ends its answer with the line `FITTING:` and the numbers of those that have to do with the question, the place or its town. Only these are offered, when the answer is there. Without this line, those whose name fits the words of the search. It costs a few words more in the same call. Whether each AI follows it well was never tried with a real key. Articles about a year are left out, and a year alone isn't searched. No article is better than one about something else (Denis).
  - The AI answers from them, or asks for one more article in the same way, or writes `SEARCH:` with search words. `AnswerSteps` decides what comes next: Wikipedia twice at most, then the internet. `WebFacts` then makes one search, and the AI answers from the pages. So a question costs at most four calls of the AI. Without a key for the internet, an AI that asks for the same article again is asked once more, and then it has to say what it found (`AnswerStep.LastTry`).
  - The search adds the name of an article to the words. `AnswerSteps` chooses the one that they are about: the place, the article that was told, or one that was read. With the wrong one, it would find something else.
  - What was found stays below the answer and can be tapped, also after an internet search (Denis). The pages stand below it. When the guide goes back (`QuestionState.isGoingBack`) or the story goes on by itself, `Asking` closes the questions at once (Denis), but not while a finger is on the screen or the user writes. A message about a problem, and an answer that only the next place of a tour waits for, stay until the last touch (`MainActivity.touch`) is 10 seconds ago, or longer when Android's setting for more time asks for it.
  - When nothing is asked, `Asking` counts 10 seconds without a touch and calls `Questions.onSilence`: first the guide says that there is no hurry, the next time it goes back (`Quiet`). Meanwhile the small model writes the sentence that leads back to this story (`GuideWords.link`), from the last two sentences that were heard. It costs a small call of the AI each time. Without it, a sentence that is there already is said. `Narrator.backToCut` then goes on where the story was cut. The sentences that are there already are written when a story begins, so that they are ready in time. The articles are only in the questions, not on the page of the place (Denis), behind one button that opens the list (`FoundArticles`, Denis).
  - The internet comes only when Wikipedia has nothing (Denis). Opening hours, prices and events are never taken from Wikipedia, so a question about them skips the other articles. The AI knows the date, to leave out events that are over.
  - The second and the third call have only the beginning of the article, to save money. The switch doesn't matter, because the question is the wish to know. Without a key, the line only brings up a hint. Whether each AI follows this well was never tried with a real key.
- Questions get the facts of the place too. Stories and answers never take opening hours, prices or events from Wikipedia.
- The voice tells only the story. `Details` shows below it what the search and the map have found.
- `Opening` gives each new story another kind of beginning. Only this is sent, and never a text from another story, so that no two stories get mixed.
- The voice never says that information can be old. The screen shows it once, in small letters below the text.
- Pages are kept for three days. Another language, another AI, or another profile for a tapped place, then costs only a new summary.
- Denis chose Tavily on 25 December 2026. Google Search with Gemini [needs billing](https://aistudio.google.com/docs/pricing), and [its terms](https://ai.google.dev/gemini-api/terms) forbid saving the results or mixing them with other text. Claude's own search costs 1 US cent each.
- The formats come from the documentation. A real key was never used.
- [Guide for the key](guides/tavily-key.md)

## How the AI guide works

- Every card of a place without a Wikipedia article has the button "Guide". Only a tap on it asks, never the map, a walk or an opened card.
- `PlaceGuide` first checks that the AI has a key, so that no search is wasted. Then `WebFacts.pages` asks Wikipedia (`PlaceMentions`), because the searches of the internet leave it out: for the whole name together with the town, in the languages of the country, of the user and in English, for at most 5 seconds. Without a town it isn't asked. When an article is about this very place, the internet isn't asked. Otherwise the paragraphs that name the place are added, and one search follows with the chosen service, with name, address and town. The tap is the wish to search, so the switch for the AI internet search doesn't matter. Pages are kept for three days and shared with the summary.
- If nobody knows address and town, the names of the two nearest places from Wikipedia say where it is.
- The AI for the stories tells it for the profile, with the prompt `StoryPrompt.guide`. It may use its own knowledge here, because there is no article. It must be sure of it, and say honestly when it doesn't know the place. Hours, prices and events come only from the pages.
- The screen shows the pages that the guide has read, and says that it can be wrong. Without a key for the search, or when the search fails, it says so, and the guide tells only what Wikipedia and the AI know.
- The story is saved like all others. Another profile costs a new story, but no new search.
- No real key was used, so nobody has checked yet how often the AI knows small places.

## How a tap on anything on the map works

- The map is a picture, so the app reads the name under the finger from it. `TapPicture` cuts out the map around the tap, three times as large as on the tiles, and `MlKitNameReader` finds the words. `nameAt` puts the words of one name together and takes the one under the finger, or the one below a symbol. A pin of the app comes first.
- The reader is [ML Kit](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) with its model in the app, so it needs no internet and costs nothing. Only names in Latin letters can be read. It is only built in for 64-bit phones, to keep the APK small. Without it, the app asks for all places near the tap.
- `TappedPlaces` then looks for this name: first among the places on the map, then with one question to Geoapify around the tap. Names may differ in a few letters, because the reader makes mistakes. If Geoapify doesn't know the name, it is asked for the town, and the card shows the name alone.
- Geoapify may take up to 20 seconds. After one second the card opens with the name, Google Maps, the web search and the guide. The answer completes this card later, and only then the internet search starts, because it needs the town. The town alone holds up the card for three seconds at most.
- The user waits, so nothing waits for the end of something else: the name shows as soon as it is read, the town is asked together with the place, the pages show before the AI has read them, and the summary shows sentence by sentence. Connections stay open for the next question, and the reader of names is loaded before the first tap. The time on a real phone with real keys was not measured.
- Without a name, everything that Geoapify knows near the tap is offered, up to eight places. The categories are those of [its documentation](https://apidocs.geoapify.com/docs/places/), without roads, rails and mere buildings. Below zoom 15.5, the app only asks the user to zoom in.
- Tested on 25 December 2026 on a simulated phone with real map pictures: 50 of 52 taps in a crowded old town found the right name. `MapNamesTest` keeps what the reader saw. Speed on a real phone was not measured.
- If the AI internet search is on, the card starts one search with name, address and town. Without address and town nothing is searched, because any restaurant with this name could be found. The AI writes a summary in the tone of the profile, and must name its pages. A summary without a page is dropped. Paragraphs from Wikipedia are added at the same time, for the summary only: `FactsPrompt` never takes opening hours, prices or events from them. It is kept for three days, like the other pages.
- "Listen" is only there with a summary, and reads it as it is, so it costs nothing more.
- The button for Google Maps is on every card, from the first moment. `MapsLink` opens [its app](https://developer.android.com/guide/components/google-maps-intents) with the name around the point, or with the point alone. Without the app, [a web address](https://developers.google.com/maps/documentation/urls/get-started) opens in the browser. Neither needs a key or costs anything, and nothing comes back from Google.
- The formats come from the documentation. No real key was used.

## How the usual map works

- The setting "Names on the map" has four choices: as on the signs, in the language of the profile, in a fixed one, or the pictures of OpenStreetMap, whose names are always as on the signs. The first is the usual one. An address of the user's own for pictures counts at once.
- `LanguageMap` takes the style "Liberty" of OpenFreeMap and changes only what the names say. For a language, first comes the name in this language, then the local name if the user can read its letters, then one in Latin letters. OpenStreetMap has the names of sights and large places in many languages, and those of streets rarely.
- High houses are drawn flat, because they hide names and cost battery.
- `DrawnMap` only shows. Fingers, pins, following and turning stay in the app, so both maps behave the same. The map is redrawn only when something changes, and not while the screen is off.
- A tap needs no reader here, because the map knows its names. `nameAt` takes the nearest place, and a street only without one. The search at Geoapify also gets the local, the Latin and the English name, and the card keeps the name that the map shows.
- Checked in December 2026: OpenFreeMap needs no key, sets no limit and allows apps. It promises nothing about being reachable, so the pictures of OpenStreetMap are one tap away. The [German](https://openstreetmap.de/germanstyle/) and the [French](https://www.openstreetmap.fr/usage/) tile servers have one language each and only allow uses without profit. Others need an account or cover one country.

## How a saved area works

- Everything is in `core/area`, and `app/area` has only the pages and the work in the background. Each area is a folder in `files/areas`, not in `SafeStore`: all of it can be loaded again.
- **Answers, not a second app.** `AreaFolder` keeps the answers of the web under their address. `AreaHttp` and `WebFiles` ask the internet first and take the saved answer when that fails. So lists, cards, texts, pictures and the map work with the same code as always. `NearbyArticles`, `NearbySights` and `OpeningHours` ask `SavedAreas` for the places, because no walk asks from exactly the same point.
- **Saving.** `AreaFinder` finds up to 300 places with a few requests, in the same languages as on a walk. `AreaSaver` then loads the map, the articles with pictures, the sights, the translator and last the stories. Each answer is saved at once, so it goes on where it was after a stop, a new start or a lost network. `AreaWork` runs in the app and with `AreaJob`, so Android lets it go on. Without mobile data allowed, it waits for Wi-Fi.
- **The map.** `MapParts` reads the style and works out the tiles from zoom 6 to 14, the symbols and the letters that the names need. Missing letters are answered with nothing, because the map would otherwise leave out all names of a tile. The pictures of OpenStreetMap are never saved, because their server forbids it. The area then has no map, and the page says so.
- **Room.** `AreaSize` guesses the size before. 50 MB must stay free on the phone.
- **30 days.** `SavedAreas.warn` and `clean` run at the start of the app and once a day. An area is only deleted at least a day after its warning, with internet, and two days after the last visit. An old area where the user is now is `due`, and `AreaWork` updates it. Only a refresh with "Also write new AI stories" pays anything (`isRewrite`). `rewritten` remembers which are done, so nobody pays twice after a break.
- **Stories.** They are in the usual file of `AiStories`, which keeps those of saved areas however many there are. An old story stays until the new one is complete. `AiStories.style` changes only with settings that change a story. So the app knows when to offer new ones, and "Not now" counts until the next such change.
- **From a backup.** An area is only a name on the list until the user taps "Load". If it had stories, a sheet asks again and shows the costs, with the switch off (`loadListed`).
- **Another language.** `SavedArea.language` says for which language the places were chosen. `mapLanguage` says it for the names on the map. When one of them differs, `changeLanguage` loads the articles and the letters that are missing. The map and the pictures come from the folder.
- **An update** deletes the old answers only when all new ones came. Until then, and after a failure, the old map, pictures and texts stay. An area without a map gets one with the next update after the user has chosen a map that may be saved.

## How the map follows and turns

- **Follow** is the start: the own position stays in the middle, also after a zoom, and map and list show the places around the user.
- **Look around:** only the user moves the map. A finger on the map switches to it. `LookAround` asks Wikipedia and Geoapify for the middle of the map, once it has stood still for a second and no saved search covers it. What was found on the way stays, up to 300 places. The list starts with the places next to the middle, and the distance is always the one from the user. A tap on a place in the list moves the map there. While the map follows, it zooms out instead until both are visible.
- **Search:** `PlaceSearch` waits 400 ms after the last letter and drops the request for older words. It asks for articles whose name begins with the words, and with fewer than three of them also searches in the texts. Only articles with a point on the map count. `FoundPlace.zoom` shows a country from further away than a town. `MapViewModel.goTo` then moves the map as if the user had looked around. Without an own position, the list has no distances, and "Back to me" shows the map that waits for the position. `SearchHistory` keeps the last ten in a file on the phone, not in a backup.
- **Compass:** `CompassSource` tells where the user looks. `lookingDirection` works for a phone that lies in the hand, one that is held up and one that is tipped to a side, and `calm` takes out the trembling. It runs only while the map is visible, because it costs battery. The beam of the blue dot follows it, and the map from 8 degrees on, see `steadyTurn`. Otherwise it would be drawn without a pause in the swinging hand of someone who walks.
- **Turning without a compass:** `WalkingDirection` works out where the user walks to. It takes the direction that the phone reports with a position, if the user is faster than 0.6 m/s and the phone is sure of it. Otherwise it takes the way since an earlier position, once that is 12 m long and longer than the position is inexact. Changes under 10 degrees don't count, and a turn of more than 60 degrees needs a second position that agrees. Someone who stands keeps the last direction.
- The same direction tells left from right in `Place.side`. It must be fresh there, because someone who stands may have turned round: after a minute without walking, the walking direction no longer counts.
- `MapView.turn` is the direction at the top. Tiles are placed as if north were at the top, and the drawing is turned as a whole. Pins are placed one by one, so they stay upright. A tap next to a pin is turned back first, so names are read while they are level. Only tiles that touch the turned screen are loaded. While the user looks around, only the button turns the map.
- Both modes share `NearbyArticles` and `NearbySights`, so they also share the saved answers and the pauses after a failure.

## How the screens are built

- `Theme.kt` holds every colour, the shapes and the font [Figtree](https://github.com/erikdkennedy/figtree) (Open Font License, in the app, so it needs no internet). The theme is always light.
- `MainActivity` holds the lifecycle, the permissions, what other apps give back, and the choice of the page. Each group of pages is a class of its own that extends `Pages`: `StartPage`, `PhotoPages`, `YourPlacesPages`, `SettingsPages`, `VoicePages` and `SharingPages`. `StoryParts` is what a place and an object share. `OtherApps` opens every other app and says so when that fails. They keep nothing that must stay, because that is in the view models.
- `StartScreen` puts a panel over the lower edge of the map, or next to it when the phone is turned. It knows nothing about places. `PlaceSection`, `StorySection` and `QuestionSection` fill it. The edge between both is read only while laying out, so that a moving finger doesn't build the screen again. What is folded says how high it is, so nothing is cut off with large text. `PanelFold` tells the content which of both to show.
- The tiles of the map are drawn paler with a colour matrix. The reader of names gets the original picture.
- `symbolOf` finds the symbol of a pin from the short description in Wikipedia, or else the title. Without a match, the pin has a general one.
- The player doesn't say which word it speaks. `spokenSentence` estimates the sentence from the played part of the sound.
- The opening screen shows only at a real start, and a tap skips it. The app already works behind it.
- `FullPicture` shows the picture of a place, or a photo of the user, on the full screen. `PictureZoom` in `core` decides how it is enlarged and moved. The card knows the address of a picture with up to twice the pixels, if Wikipedia names one (`responsiveUrls`), and only the full screen loads it. `CardState` remembers that it is open, because a turned phone has another layout. For a photo, `PhotoViewModel` does, and it opens the photo again with up to 4,096 points for zooming in. While a wide picture is open, `MainActivity` lets the screen turn with the phone, whatever its rotation lock says.

## Usage and budgets

`Usage` holds the meters of all services, and `Allowance` is what the user permits one of them. Every request of the AI, of Google's voice, of Geoapify, of OpenWeather and of the internet search asks its `Allowance` first, also the test of a key.

- Costs are kept in millionths of a dollar, because the services charge in dollars. Each AI has its own number. The one that older versions kept for all of them belongs to Claude now.
- A budget keeps the amount and the currency as typed, and follows the rate of the day.
- Each AI starts with a budget of 5 in the currency of the global settings, or a round number of about the same worth, such as 500 yen, and 5 dollars while that is automatic or for a currency without such a number. A profile's own currency only changes how it is shown, never how much it is. A limit that the user changed in an older version stays.
- `Currencies` has the list and finds the automatic one. Versions up to 0.97 wrote down the dollar also when nobody had chosen it, so a saved dollar becomes the automatic one, and every other currency stays.
- DeepSeek and Tavily tell the real numbers of the account with the user's normal key: the credit left, and the searches used. The page asks for them each time it comes to the screen, and never saves them (`LiveAccounts`). They don't change the budgets, because they count other apps too.
- Claude and ChatGPT tell costs only to an admin key, and only for days that are over. For Gemini there is no request we know of. So their costs stay an estimate, and a button opens the page with the real ones. Checked on 28 December 2026.
- The page shows the prices of each service. After checking them again, change `PRICES_CHECKED` too.
- Google's voice costs nothing up to 1 million characters a month. Without a budget it stops at 950,000.
- Exchange rates come from [Frankfurter](https://frankfurter.dev/), which collects them from central banks. It needs no key and has no monthly limit. The app asks at most twice a day, only while the global settings or the guided start are open and the currency is not the dollar. It asks for all currencies, so nobody learns which one is used. A real answer was read on 2 January 2027.

## Limits of the outside services

**Geoapify.** [3,000 credits a day are free](https://www.geoapify.com/pricing/), without a payment card and also for apps. A search costs 5 credits by our count: one for each 20 places. Toilets, accessible toilets, drinking water, benches, cash machines, pharmacies, police and hospitals cost 1 each. A tap on the "i" of the map asks for all but the accessible ones, 7 credits at a new place, and nothing for 30 days around it. Before the first search for police or a hospital in a country, and near its borders, 1 more for the country. The name of Geoapify and OpenStreetMap must be shown.

**Tavily.** [1,000 searches a month are free](https://docs.tavily.com/documentation/api-credits), without a payment card.

**OpenWeather.** [1,000,000 questions a month and 60 a minute are free](https://openweathermap.org/price), also for commercial use, and more are refused without costs. The past is only in One Call, which needs a payment card, so photos from the phone have no weather. The current weather, the forecast in steps of 3 hours and the air are free, the one for each hour is not (checked on 31 December 2026). [Its rules](https://openweathermap.org/faq) want "Weather data provided by OpenWeather", a link and its logo in the app. The logo is the file from the head of [its website](https://openweathermap.org), drawn four times as large and otherwise unchanged. OpenWeather offers no other file and names no rules for its size or colours. Its letters are black, so it stands on white on the dark page of a photo. A postcard shows it at the bottom (checked on 30 December 2026).

**Google voice.** 5,000 bytes for each text and [200 requests a minute](https://docs.cloud.google.com/text-to-speech/quotas). [Free up to 1 million characters a month, then $30 per million](https://cloud.google.com/text-to-speech/pricing), charged automatically. Google's [spend caps](https://docs.cloud.google.com/billing/docs/how-to/budgets-spend-caps) don't cover this service yet.

**Wikipedia.** Requests that identify the app properly get 200 per minute, unidentified ones only 10 [4]. The `User-Agent` must name the app, its version and a contact. On error 429, wait as long as `Retry-After` says, or at least 5 seconds. Nearby search covers a radius of 10 to 10,000 m and returns up to 500 results [5].

**All phones share the limit of Wikipedia.** Wikimedia counts the requests of an app that identifies itself [by the contact in its `User-Agent`](https://wikitech.wikimedia.org/wiki/REST_Gateway/Rate_limiting), not by the address of the phone. Every WikAiWalk names the address of this repository, so the 200 requests a minute are for all users together. In April 2026 Wikimedia [decided to keep it like this](https://phabricator.wikimedia.org/T422471). Pictures have limits of their own. For one user this is enough, for many at the same time it is not: the app then waits as after error 429. Ways out are in [issue 151](https://github.com/denisimmoos/WikAiWalk/issues/151) (checked on 30 December 2026, in the public pages of Wikimedia; nobody was asked).

**Map tiles.** The standard OpenStreetMap server requires an own `User-Agent`, visible attribution and caching for at least 7 days when the server's caching headers can't be read. It forbids loading areas in advance and offline downloads, and can block an app without notice [6]. `WebFiles` keeps each tile as long as the server's headers allow, or 7 days, and then asks with its `ETag`. Only visible tiles are loaded. So it is no longer the usual map. That of [OpenFreeMap](https://openfreemap.org) has no such limit for looking. For an area without internet, it allows up to 3,000 tiles and 50 MB, and `AreaSaver` stops there (checked on 29 December 2026). OpenMapTiles and OpenStreetMap want their names in a corner of the map, and OpenFreeMap likes it too. [OpenStreetMap allows](https://osmfoundation.org/wiki/Attribution) to fold them into an "i" button there after five seconds, or when the user moves the map. Any corner is allowed. `CornerCredits` does this in the lower left corner of the big map, and `CreditsButton` in the upper right corner of the small ones (checked on 1 January 2027).

**Licences.** Wikipedia texts are under CC BY-SA. Each story names and links its article, and says that an AI has retold it. Images have their own licences, so the card shows author and licence with its image. The small pictures in the list lead to that card.

**Privacy.** During a walk with the vibration on, the Wikipedia server also gets the position with the screen off, about every 300 to 600 m. The position, or the middle of the map when the user looks around, goes to the Wikipedia server and, through the map section shown, to the map server. The AI gets the article, the prompt and questions, never the position or the route. Google gets the text that its voice reads, if the user has added a key for it. Geoapify gets the point that the user taps, if the user has added its key. It also gets the point of a place, not of the user, when the user opens a photo of that place. Only with small sights switched on, or after a tap on the "i" of the map, it also gets the position to within about 10 m, or after a search the middle of the town that was found. OpenWeather gets the place that the user has searched for, or the middle of the map after a long move by hand, as long as the map shows the weather there. It gets the position to within about 1 km when the user takes a photo with the app, and while the map is open and shows the weather, every 10 to 30 minutes and after a tap on it, on an automatic tour every 15 minutes, also with the screen off, and the position of a place, not of the user, for a postcard of it or of a tour, only with its key. Tavily gets the name of a place and its town, only after "Listen" and only with its key. For a tapped place without a pin, it gets name, address and town at once. After a tap on "Guide", Tavily and the AI get name, address and town of that place, or the names of two places next to it. If the user chooses DeepSeek, it gets the same as the AI or as Tavily, and [keeps it in China](https://cdn.deepseek.com/policies/en-US/deepseek-privacy-policy.html). The setting says so. Google Maps gets a place only when the user opens it there. The picture of the map is read on the phone. Translating also happens on the phone. Google learns which languages are loaded. ML Kit sends Google [technical data](https://developers.google.com/ml-kit/android-data-disclosure) about the phone, the reading and the translating, such as model, speed and errors. Wikidata gets the number of the place. Wikipedia gets the words that the user types into the search for a place, and search words made from a question that the article of a place can't answer. Whoever saves an area tells Wikipedia and the map server where it is, and Geoapify too if the opening hours are wanted. The microphone is on only while the page "Recording the place" is open. No service gets a recording. It leaves the phone only when the user shares it or saves it in a backup. No service gets the way or the steps of a walk. They leave the phone only on a postcard that the user sends, without the steps and the times at the places, or in a backup when the user has switched that on.

## When something fails

[FAILURE_TESTS.md](FAILURE_TESTS.md) names the tests for each row.

| Failure | What the user gets |
|---|---|
| A story of an automatic tour fails | The usual message for its cause. The place is not tried again on this tour, and the tour goes on with the next one |
| The guide has no sentences in the language of the profile, because there is no AI or no internet | The phone vibrates shortly, and the panel shows the English words. The tour goes on and ends as always |
| The guide can't say its sentence at the end of a tour | The phone vibrates shortly, and the panel shows the words and the buttons |
| No forecast on an automatic tour | The guide says nothing about the weather, and the tour goes on. Sunrise and sunset need no internet |
| The guide can't say its sentence about the sky | The phone vibrates shortly, and the panel shows the words for 30 seconds |
| No position while the way is drawn | The way has a dotted gap |
| No exact position allowed for the two feet | A line says that they need it, and Android asks for it |
| No step counter, or no permission for it | Only the distance. The settings say why |
| Android ends the app while a way is drawn | At the next start, a walk asks whether to keep it, also one that an automatic tour goes on with before its first story. A tour is in the history |
| The map of a postcard doesn't come | The postcard has the way and the numbers on a plain ground |
| The postcard of a tour can't be drawn or written | A message with a button to try again |
| The guide can't speak on a postcard, or the video can't be made | A message with two buttons: try again, or send the postcard as a picture |
| The place was not heard yet, or its story is no longer kept | A line says to listen first, with a button for it. The postcard can go out as a picture |
| No weather for a postcard | The line has only the date and the time |
| The date of a photo is unknown | The photo says "No date yet", and the user can choose one. The postcard has none |
| Android ends the app while the camera is open for a postcard | The question comes back, and the photo goes onto the postcard |
| The story of a place that was tapped on an automatic tour fails | A short line names the place, and the story before goes on. A later tap tries it again |
| No position on an automatic tour | The clock goes on, and the panel says what is wrong with the position. The next story starts when it is back |
| An automatic tour without the permission for the exact position | A line says that the tour needs it, and Android asks for it |
| The phone lost the key for decrypting | The settings ask for the AI key again. The rest goes on. |
| No AI key, wrong key, limit reached | One warning, then the plain article. While it plays, a line always says that it is the plain article, why, and what the service says. While the app is not on the screen, the warning is a notification. The user can choose silence instead of the plain article, and then the app always shows why. |
| The budget of the AI is reached, the user has stopped it, or it is only allowed on Wi-Fi | No request. The same warning as for a missing key, with a button to the usage page or the settings. No internet search either, because nobody could read its pages |
| The budget of Google's voice or Geoapify is reached, or the user has stopped them | No request. The phone's voice reads, or saved sights are shown. A stopped Geoapify shows no sights |
| A service starts to cost money, or its budget is reached | One message a month for each service, or a day where the budget is for a day, as a notification while the app is not on the screen. After a change of the budget, it comes again |
| DeepSeek or Tavily don't tell the real numbers | A line with the reason and a button to ask again. No old number is shown. The count of the app and the budgets go on |
| No exchange rate | The last known one, with its date. Without any, everything is shown in dollars. Budgets go on counting |
| The service doesn't know the model | As for a missing key, with a button to the settings |
| The cheapest model fails at a small job, such as a summary, a name or the guide's short lines, or its answer can't be used | The chosen model does it, once. If that fails too, the message of the first failure. It isn't asked without internet, key or budget |
| The AI breaks off after the first words | The whole sentences are spoken, and a message says that the story ends early. It is not saved. |
| AI too slow (over 20 s) or no internet | The plain article if it is saved, otherwise a message |
| No internet in a saved area | Its places, articles, pictures and map, with the voice of the phone. A blue line says so, and how old the area is when it is older than 30 days |
| Wikipedia is too busy. It says so with status 429, or with status 200 and an error such as `cirrussearch-too-busy-error` | It is asked again after the time it wants, or after 5 seconds. A busy search doesn't hold up the text of a place. While an area is chosen or saved, the page says so and the app tries again by itself, and only asks for the languages that failed |
| Saving an area is interrupted: no Wi-Fi, no internet, the app ends | It goes on by itself where it was. What is there can be used already |
| The phone is full while an area is saved | It stops, and the page says so, with "Go on". Before the start, the page says when there is not enough room |
| Some places, the map, the translator, the hours or the stories of an area can't be loaded | The rest is saved. The page says what is missing, and there is no "Ready for offline". What an update can't load again stays from before |
| The AI fails while it writes an area's stories anew | The old stories stay, and the page says why. The next try writes only the rest |
| A weak signal: the phone says it is connected, but neither the AI nor the article comes | The saved story of an older version of the article is told, if there is one |
| The description of a saved area can't be understood | The area is gone from the list, and its files are deleted at the next cleaning |
| Wikipedia not reachable | The list shows saved places, and the app tries again with growing pauses |
| Geoapify can't be reached, refuses the key, or its free credits are used up | Saved sights, and a line above the list with the reason. The places from Wikipedia stay, and the app tries again with growing pauses |
| Toilets, drinking water, benches, cash machines, pharmacies, police or hospitals can't be looked up | What is saved for this area or was found of another kind stays. The guide says why, with "Try again" or the way to the key, and a button that looks for the same in Google Maps. Coming back to the app tries again |
| There is no position yet when the button for them is tapped | The app waits for the first one, and then asks |
| The country for the emergency numbers isn't known, or has no confirmed number | Without a position, the last country with its time. Without one, or as well, the user chooses the country. Missing numbers are named, never guessed |
| The country has no texts, or isn't known | General advice and the money are shown, and the guide says what is missing. Without a position, the last country, and the user can choose another one |
| The language of the profile isn't written yet, and the phone can't translate it or would need mobile data | The page is in English and says why, with "Load now" or "Try again" |
| The phone has no app for calls | A short message says so. The number stays on the screen |
| The internet search fails, is slow, has no key or no free searches left | The story is told without it, and a line on the card says why |
| The internet search finds nothing current | The story doesn't mention it, and a line on the card says so |
| A tap on the map finds nothing, or Geoapify can't be asked | The card shows the name that was read. A line says why there is nothing more, with a button for the key if it is missing. Google Maps opens with the name, or with the point |
| The name under the finger can't be read | All places near the tap are offered |
| No summary for a tapped place | The card has no "Listen". It says why, and the buttons for the web and Google Maps stay |
| The AI guide has no search key, or the search fails or finds nothing | The AI tells what it surely knows, or says that it doesn't know the place. A line says why there are no pages |
| Wikivoyage or the travel advice can't be reached for the page about a country | The AI writes from the other one, and the page says that one is missing, with "Try again". Without both, the AI isn't asked, and the general advice is there |
| The AI fails on the page about a country, or there is no internet or key | The saved text stays. Without one, the general advice and the money are there, and a message says why |
| Wikivoyage can't be reached for "Listen in your style" | What was found before stays, otherwise there is no box. When the text of the article can't be loaded after a tap, the card says why, as with Wikipedia |
| The AI fails at "Listen in your style" | As with every story: a message, and the plain article or silence, as the user has set it |
| The AI guide can't ask the AI | A message says why. There is no plain article to read, so it stays silent |
| Wikidata doesn't name the website, or doesn't answer | The button on the card opens a search for the place |
| A wrong address for the search | It is not saved, the old one counts, and a line says why |
| The search for a place has no internet or a failure | A line says why, with "Try again". The last searches and the starred places can still be opened |
| The search for a place finds nothing | A line says so, with a button for the web search |
| The country of the point is unknown | The own language and English are searched. A message leads to the setting for the country |
| Error 429 | Wait as asked. No request in between. |
| Wikipedia gives an answer the app can't read | The list shows saved places, and the app tries again with growing pauses |
| GPS weak or off | The accuracy is shown. A message after 60 s without a position. The last places stay on the map and in the list. |
| No compass in the phone | The map turns the way the user walks. The blue dot has a beam only while that is known. |
| The phone can't vibrate, or Android doesn't allow the service | The setting says so when there is no motor. Without the service, the list still shows the sights |
| Phone call or other audio | Pause, and go on afterwards if the interruption was short |
| Headphones removed | Pause |
| The phone is full, and a change can't be saved | It waits in the memory, with a message on the start screen. The app tries again with the next change and when the user comes back |
| The phone is full, and what a service costs can't be counted | The service is not asked, and the message says why. It is never called a reached budget |
| A file of the user is there, but can't be read | It is tried three times. Then nothing writes over it until the next start, no backup is made without it, and a message says so. If it fails at the next start too, it is kept as `…-broken`, and the app begins anew with it |
| The phone's own voice fails in the middle of a story | The good parts are played to their end. Then a message with the text to read, and a notification while the screen is off |
| The player hasn't moved for a while on a busy phone, and gives up | `StuckSpot`: it begins again at the same spot, twice. Only then comes the message of a failed voice |
| The chosen voice fails, for example without internet | The phone's own voice reads the rest of the story |
| Google's voice fails or its free characters are used up | The phone's own voice reads, and a line says why |
| A new address for Wikipedia or the map doesn't work | It is tried once before it is saved. If it fails, the old one stays, and a message says why |
| An own address stops working later | The usual message, with a button that brings the usual address back. The app then asks the new server at once |
| The map can't be loaded | Saved tiles, and a message. The symbols can still be tapped, and stories go on. The app tries again after 15 s. The map of OpenFreeMap asks again by itself, at once when a network is back. A button changes to the other map |
| The phone can't draw the map of OpenFreeMap | The pictures of OpenStreetMap. If the user has chosen a language, a line says why it isn't there |
| A report can't be sent, or nothing confirms it | A message, and the sheet stays open for another try. Never a thank you |
| No introduction or image for a place | The card says so and still has "Listen" |
| A question gets no answer, or only a part | The reason stands below the question, and the story goes on |
| The story changes, or is stopped or skipped in the notification, while Ask is open | The questions stay with the place on the screen, and the next one is about it. On a tour the guide leads back after some silence |
| The app is closed while an answer or an article from Ask is told | The voice goes on. When the app opens again, the place and its questions are open |
| The beginning of the cut sentence can't be found | The story goes on from an earlier sentence of the same part, so nothing is left out |
| Other articles for a question can't be read | The app goes on with the internet search. Without a key for it, the AI says that it couldn't find it. A line says that Wikipedia didn't answer |
| The internet search for a question fails | The reason stands below the question, and the AI says that it couldn't find it |
| No app for speech, or no permission for the microphone | The question can be typed |
| The translator can't load a language or fails | The original is shown and read, and a line says why, with a button to try again |
| A key in the guided start is refused, or can't be tested | A message says why, for each reason. The step can be tried again or skipped |
| A shared file or a backup is damaged, too new, not readable or has another password | Nothing changes, and a message says which of these it is |
| The phone can't save the keys of an import | Nothing changes, and a message says so |
| A backup fails: the folder is gone, there is no space, the password is lost | The older ones stay. A message on the start screen and in the backup settings says why, with a button to repair it. The daily one also sends a notification |
| Photos can't all be saved with a backup, for example without space | The backup itself is there. A message says so, with "Try again", and the next daily backup goes on with the rest |
| A photo is on the phone, but can't be opened or read | All others are saved. A message says that some can't be opened, and the notification comes only once. A deleted photo brings no message |
| A folder in a cloud still shows only a part of its files | Nothing is deleted, nothing counts as lost, and no second folder is made. The next time looks again |
| The folder for the photos is on the internet, and there is no Wi-Fi | The backup itself is saved. A line says that the photos wait, and Android goes on when there is Wi-Fi |
| Android ends the app while photos are saved or come back | It goes on with the next photo. Half a file is written again |
| The user goes back without choosing the folder of the photos, or Android ends the app meanwhile | Everything else is imported. A window says how many photos are missing and stays until there is a folder, or the user taps "Later". The page for backups goes on saying it. A folder that is chosen later is looked through too |
| The photos of an imported backup are in another folder, or some are missing or damaged | Everything else is imported, and all good photos come back, however many are damaged. A message says how many are missing, and the user chooses the folder again or goes on without them |
| The phone is full while photos come back | A message says how many are back. Choosing the folder again goes on from there |
| The phone has no app to choose a file or a folder | A message says so |
| The translator doesn't know a language, for example Basque | The original is shown and read, and a line says so |
| No app for the camera, or the phone refuses it | A message says so. A photo from the phone still works |
| A photo can't be saved or opened | A message says so, and the lists stay as they are |
| Android ends the app behind the camera | The photo still finds its place |
| The AI doesn't know the place on a photo | It says so. The user takes another photo or chooses the place. The app never guesses for it |
| The AI names a place far away from the photo | A warning with the distance, and the places nearby to choose from |
| Geoapify has no key or doesn't know the street of a photo | The page is as without it |
| Wikidata or Geoapify can't say if a place has a new name | The photo is as without the hint, and the app asks again the next time. The pencil works |
| The AI can't say how a place is called today, or knows no newer name | The sheet says why, with "Try again" or the way to the key. The list and the field work without it. If only the internet search fails, the AI answers from what it knows, and a line says so |
| OpenWeather has no key, refuses it or can't be reached | The photo is as without it. It tries again for a while when only the connection is lost. The setting "Weather" says why the last photo has none |
| OpenWeather can't be asked for the map | The last weather stays for up to 2 hours, then nothing is on the map. The window after a tap says why, with "Try again", and so does the setting |
| Only the forecast or the air doesn't come | The window shows the rest. Without the forecast it says so, with "Try again" |
| The AI can't be asked about a photo | The reason, with the way to the key, the costs or the settings. The photo stays, and the place can be chosen by hand |
| The place on a photo has no article, or Wikipedia doesn't answer | Its name with the usual card for places without an article, or with Google Maps and the web search |
| A photo was deleted in the phone | A sign in the list and a line in the viewer. It is never sent. It can be removed from the list |
| The phone doesn't let the app delete a photo | A message says so, and the photo stays in the list. After a no to Android's question, a short line says that nothing was removed |
| A photo has no position, or the phone keeps it back | A line says so, and the AI or the user finds the place as before |
| Wikipedia knows nothing around the photo or doesn't answer | A line says so. The app tries again by itself, and the AI can still help |
| The AI doesn't know a thing | It says so and asks for a photo with the sign. The photo can be kept without a name |
| A photo can't be copied for sharing | The others are shared, and a line says that some are missing. If there is none, a message says why |
| The microphone isn't allowed | A window says so and leads to the settings of the app. Everything else works |
| Another app uses the microphone, or the phone is full | A window says so, with a way to try again. What was recorded until then is kept |
| The user leaves the app while it records | The recording stops and is kept |
| Android ends the app while it records | The next start adds to the photo what was recorded |
| A recording can't be made louder | It is kept as it was recorded |
| A video with a sound can't be made | The photo or the postcard goes out without its sound, and a message says so |
| The file of a sound is gone or damaged | A window says so when it should play. The sound can be removed and recorded again |
| A sound is missing in a backup | Its photo still comes back |
| No app can open a link | A line says so |
| A voice names its country in an unusual way | It is offered without the country |
| No voice for the language | A message that says how to install it, with the text on screen |
| Android ends the app | The story stops. The next start shows the list again. |
| No image for a place | Wikidata is asked once. Then a clear placeholder, with name, distance and direction next to it |
| The sharp picture for the full screen doesn't come | The one of the card stays, also when zoomed in |
| A slow image | The voice doesn't wait. The image is asked for once, apart from the text, and comes later or not at all |

## Sources

1. [Google Play target API level](https://developer.android.com/google/play/requirements/target-sdk)
2. [Android Gradle Plugin releases](https://developer.android.com/build/releases/gradle-plugin)
3. [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
4. [Wikimedia rate limits, Wikimedia Enterprise](https://enterprise.wikimedia.com/wikimedia-api-rate-limits/)
5. [Geosearch parameters](https://www.mediawiki.org/wiki/API:Geosearch); the limits come from the built-in help of another MediaWiki site, so confirm them on Wikipedia
6. [OpenStreetMap tile usage policy](https://operations.osmfoundation.org/policies/tiles/)
