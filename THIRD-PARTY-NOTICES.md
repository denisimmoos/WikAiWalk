# Third-party notices

WikAiWalk contains or shows parts of other projects. The app itself is under the [Apache License 2.0](LICENSE). It shows the same list, and the texts of the licences, under **Legal** in its settings.

## In the app

| Part | From | License |
|---|---|---|
| Font Figtree, `app/src/main/res/font/figtree.ttf` | [The Figtree Project Authors](https://github.com/erikdkennedy/figtree) | [SIL Open Font License 1.1](docs/brand/font/OFL.txt) |
| Lettering of the logo, as drawn shapes | [Outfit](https://github.com/Outfitio/Outfit-Fonts) | SIL Open Font License 1.1 |
| Borders of the countries, `core/src/main/resources/countries.bin` | [Natural Earth](https://www.naturalearthdata.com) | Public domain |

## Logos of others

They belong to their owners and are not under the license of this app. They are shown unchanged, because the owners ask for it.

| Part | From | Why |
|---|---|---|
| Logo of OpenWeather, `openweather_logo.png` | [OpenWeather](https://openweathermap.org) | [Its rules](https://openweathermap.org/faq) want it next to the weather |
| Badge "powered by Google Translate", `google_translate_badge.png` | [Google](https://docs.cloud.google.com/translate/attribution) | Its rules want it next to every translation |

## Google ML Kit

`com.google.mlkit:translate` translates texts, `com.google.mlkit:text-recognition` reads names on the map. Both work on the phone. They are **not open source**. The [ML Kit terms](https://developers.google.com/ml-kit/terms) apply to them and to the libraries of Google Play services that they bring along.

THIS SERVICE MAY CONTAIN TRANSLATIONS POWERED BY GOOGLE. GOOGLE DISCLAIMS ALL WARRANTIES RELATED TO THE TRANSLATIONS, EXPRESS OR IMPLIED, INCLUDING ANY WARRANTIES OF ACCURACY, RELIABILITY, AND ANY IMPLIED WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.

## Libraries under the Apache License 2.0

The versions are in `gradle/libs.versions.toml`.

| Library | Project |
|---|---|
| `androidx.activity`, `androidx.compose`, `androidx.lifecycle` | [AndroidX](https://github.com/androidx/androidx) |
| `androidx.media3` | [AndroidX Media3](https://github.com/androidx/media) |
| `org.jetbrains.kotlin`, `org.jetbrains.kotlinx` | [Kotlin](https://github.com/JetBrains/kotlin), [coroutines](https://github.com/Kotlin/kotlinx.coroutines), [serialization](https://github.com/Kotlin/kotlinx.serialization) |

They bring others along under the same license: more of AndroidX, [Guava](https://github.com/google/guava), [OkHttp](https://github.com/square/okhttp), [Okio](https://github.com/square/okio), [JSpecify](https://github.com/jspecify/jspecify), [javax.inject](https://github.com/javax-inject/javax-inject), the [Error Prone annotations](https://github.com/google/error-prone), the [J2ObjC annotations](https://github.com/google/j2objc) and the [JetBrains annotations](https://github.com/JetBrains/java-annotations).

## Other libraries

| Library | Project | License |
|---|---|---|
| `org.maplibre.gl` | [MapLibre Native](https://github.com/maplibre/maplibre-native) | [BSD 2-Clause](https://github.com/maplibre/maplibre-native/blob/main/LICENSE.md) |

It brings others along: [MapLibre Java](https://github.com/maplibre/maplibre-java) (Apache License 2.0), [MapLibre Gestures](https://github.com/maplibre/maplibre-gestures-android) (BSD 2-Clause), [Gson](https://github.com/google/gson) and [Timber](https://github.com/JakeWharton/timber) (Apache License 2.0).

## Loaded while the app runs

- **Articles:** Wikipedia, [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). The app links the article below each text.
- **Pictures:** mostly Wikimedia Commons. Each has its own license, which the app shows with its author.
- **Opening hours, and the map of pictures:** © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), Open Database License. Searches by [Geoapify](https://www.geoapify.com).
- **Weather:** Weather data provided by [OpenWeather](https://openweathermap.org), Open Database License.
- **Map:** [OpenFreeMap](https://openfreemap.org) © [OpenMapTiles](https://www.openmaptiles.org), data from [OpenStreetMap](https://www.openstreetmap.org/copyright).
- **Exchange rates:** [Frankfurter](https://frankfurter.dev).
