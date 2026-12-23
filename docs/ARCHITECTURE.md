# Architecture

Facts marked with a source were checked on 23 December 2026. Check them again before relying on them for a release.

## Overview

```
GPS ──> Tour engine ──> Spot finder ──> Ranking ──> Story maker ──> Voice ──> Headphones
             │           (Wikipedia)    (formula)   (AI or plain)   (phone voice)
             └── saved state, so a tour survives a restart
```

| Module | Contains | Tested with |
|---|---|---|
| `core` | Plain Kotlin without Android: ranking, tour rules, prompt building, settings rules, reading API answers | Fast unit tests |
| `app` | Android: GPS, tour service, network, storage, voice, screens | Unit tests with fakes, a few tests on an emulator |

Two modules are enough. Split further only when one becomes hard to work in.

## Decisions

| Topic | Decision | Why |
|---|---|---|
| Language | Kotlin, Jetpack Compose, Material 3 | Android is the only target, and Kotlin has direct access to the background functions the app depends on |
| Android version | Runs from Android 12 (API 31), targets API 36 or newer | Google Play requires API 36 for new apps since 31 August 2026 [1]. Android 12 has its own combined location source. Denis tests on Android 17 (API 37). |
| Build | Android Gradle Plugin 9.5.x with Gradle 9.6 or newer, JDK 17 [2] | Current stable versions. Pin exact versions in `gradle/libs.versions.toml`. |
| GPS | Android `LocationManager` with the fused provider, behind `LocationSource` | No Google services needed. Can be swapped if field tests show poor positions. |
| Background | One foreground service, types `location` and `mediaPlayback`, started by the user's tap on "Start tour" | A location service can't be started from the background without the extra background permission, but one started while the app is visible may go on [3]. |
| Audio | Phone voice writes each part to a sound file; Media3 ExoPlayer plays it in a media session | Pause, repeat, headphone buttons and phone calls then work the usual Android way. Paid voices can use the same path. |
| Storage | Small JSON files behind `TextStore`, written so that a crash keeps the old file. DataStore for settings and profiles from step 8. | Survives restarts and crashes. The data is small and read as a whole, so a database (Room) would only add weight. Add it when something needs real queries. |
| Internet | Android's own `HttpURLConnection` behind `HttpClient`, kotlinx.serialization for the answers | One request at a time needs no networking library. The serialization works in `core` without Android. |
| Keys | Encrypted with a key from the Android Keystore, left out of backups | Keys never leave the phone except to their own AI service |
| Map | MapLibre with OpenStreetMap tiles | Open source, and the map address stays configurable |
| AI | One `StoryModel` interface, first implementation Claude | Decided by Denis. Gemini, ChatGPT and an own AI (address, key, model) follow behind the same interface. |

## The score of a spot

Each part goes from 0 to 1. The score is their weighted average, times 100.

| Part | Weight | 0 | 1 | Scale |
|---|---|---|---|---|
| Visits in 30 days | 5 | 10 or fewer | 10,000 or more | logarithmic |
| Fits my profile | 3 | | | unknown until step 10 |
| Close to me | 2 | 1,000 m or more | 0 m | linear |
| Detailed article | 1 | 1,000 bytes or less | 30,000 bytes or more | logarithmic |

An unknown part is left out, so it neither helps nor hurts. If nothing is left, the score is 50. Spots are announced from 50.

The limits come from real answers of 23 December 2026. Sights in San Sebastian had 40 to 530 visits, Monet's house in Giverny 1,364, the village of Hallstatt 4,484 and the city of San Sebastian 25,513. The limits are the same everywhere: a village then has fewer spots than a big city, and in a big city the best spot wins.

If several articles have exactly the same coordinates, only the most visited one counts. The others are mostly events or regions that carry the point of their town.

## How the tour decides

The rules are in `TourEngine.kt`. Values in the settings are marked with *.

- A spot is announced within 100 m*, from 50 points*, if the position is at most 15 s old and exact to 100 m*. After a story there is 1 minute* of quiet.
- On a tour the app reads the introduction of the article. "Listen" reads all of it.
- No spot is told twice on one tour. A new tour starts fresh until step 16 brings the setting "Repeat heard spots".
- A position that nobody can have reached (faster than 10 m/s) counts only after it was confirmed for 10 s.
- A story that has not begun is dropped when the user is more than 150 m away. One that failed is tried again after 3 minutes, one that a phone call kept from starting after 20 s.

## How the tour stays alive

- `TourService` starts with the tap on "Start tour" and runs until the tour ends. Android 17 silences background sound without such a service, and gives no error.
- Between two stories the media session shows "Your tour" as playing. The headphone buttons and the lock screen then keep working during the whole tour.
- While a story is prepared, a wake lock of at most 60 s keeps the phone awake. The player has its own while it plays.
- The heard spots are saved after every change. If Android ends the app, it offers to go on when it is opened again, for up to 6 hours. It never speaks unasked.
- The walk log is off by default. Its lines have the format of the test walks in `core/src/testFixtures/resources/walks`, so a problem on a real walk can become a test.

## Limits of the outside services

**Wikipedia.** Requests that identify the app properly get 200 per minute, unidentified ones only 10 [4]. The `User-Agent` must name the app, its version and a contact. On error 429, wait as long as `Retry-After` says, or at least 5 seconds. Nearby search covers a radius of 10 to 10,000 m and returns up to 500 results [5].

**Map tiles.** The standard OpenStreetMap server requires an own `User-Agent`, visible attribution and caching for at least 7 days when the server's caching headers can't be read. It forbids loading areas in advance and offline downloads, and can block an app without notice [6]. It is fine for our tests. Choose another tile provider before the app has many users.

**Licences.** Wikipedia texts are under CC BY-SA. Each story names and links its article, and says that an AI has retold it. Images have their own licences, so show author and licence with each image.

**Privacy.** The position goes to the Wikipedia server and, through the map section shown, to the map server. The AI gets the article, the prompt and questions, never the position or the route.

## When something fails

| Failure | What the user gets |
|---|---|
| No AI key, wrong key, limit reached | One warning, then the plain article, or silence if chosen |
| AI too slow (over 20 s) or no internet | The plain article if it is saved, otherwise the spot is tried again later |
| Wikipedia not reachable | The tour goes on with saved spots and tries again with growing pauses |
| Error 429 | Wait as asked. No request in between. |
| Wikipedia gives an answer the app can't read | The tour goes on with saved spots and tries again with growing pauses |
| GPS weak or off | No announcement while the accuracy is worse than the announcement distance. A message after 60 s. |
| Phone call or other audio | Pause, and go on afterwards if the interruption was short |
| Headphones removed | Pause |
| No voice for the language | A message that says how to install it, with the text on screen |
| Android ends the app | The saved tour is offered again when the app opens |
| No image for a spot | A clear placeholder with name, distance and direction |

## Sources

1. [Google Play target API level](https://developer.android.com/google/play/requirements/target-sdk)
2. [Android Gradle Plugin releases](https://developer.android.com/build/releases/gradle-plugin)
3. [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
4. [Wikimedia rate limits, Wikimedia Enterprise](https://enterprise.wikimedia.com/wikimedia-api-rate-limits/)
5. [Geosearch parameters](https://www.mediawiki.org/wiki/API:Geosearch); the limits come from the built-in help of another MediaWiki site, so confirm them on Wikipedia
6. [OpenStreetMap tile usage policy](https://operations.osmfoundation.org/policies/tiles/)
