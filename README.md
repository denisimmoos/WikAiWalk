<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/logo/logo-on-dark.png" />
    <img src="docs/brand/logo/logo-on-light.png" width="520" alt="WikAiWalk: Your travel guide, al gusto" />
  </picture>
</h1>

<p align="center">
  <img src="docs/video/WikAiWalk-presentation.gif" width="320" alt="The WikAiWalk story: a stick figure called Denis walks through an old town, his phone buzzes near a clock tower, one tap and his guide tells the story" />
  <br />
  🔊 With sound: <a href="docs/video/WikAiWalk-presentation.mp4">watch the video</a> (2 min)
</p>

WikAiWalk shows the places around you that have a Wikipedia article. Tap one, and an AI retells the article the way you like it, while a voice reads it to you. You look at the building, not at the phone.

> [!NOTE]
> **About this project:** this app is entirely vibe coded: it was written with AI. It is still being tested on real walks, so expect rough edges.

<img src="docs/screenshots/map.jpg" width="240" alt="Map with the weather at the upper left, a blue dot for you, a blue pin for a sight, the green button of the profiles and the blue one with two feet, and the list of places below" /> <img src="docs/screenshots/place.jpg" width="240" alt="A place with its picture, the small share button on it, a short text, Listen and Ask" />

<sub>Maps in the pictures: OpenFreeMap © OpenMapTiles, data from OpenStreetMap</sub>

## 🚀 Quick start

1. Open the app, confirm that you are an adult, and follow the guided start. Every key in it can be skipped.
2. Allow your location. Choose "Precise".
3. Tap a place, in the list or on the map.
4. Tap **Listen**. Put the phone away, the story goes on.

It works without an account and without a key. Your phone's voice then reads the plain article. For stories made for you, add a key of an AI. The [guides](docs/guides/README.md) show each step, and **Paste** puts the copied key in. You can add keys later too, with **Guided start** in the **Global settings**.

<img src="docs/screenshots/start.jpg" width="240" alt="First screen of the guided start, with import, language and guide" /> <img src="docs/screenshots/start-key.jpg" width="240" alt="Guided start, the step for the key of an AI" />

> [!TIP]
> **Hold it!** Some things in WikAiWalk are behind a long press: on **Listen**, on the two feet, on a picture, on the camera, on a profile. Be curious and try it. Holding **Listen** or the **two feet** starts an [automatic tour](#-automatic-tour).

## Contents

Tap a feature to open it.

| Feature | In one line | More |
|---|---|---|
| [Map and places](#map-and-places) | See what is around you, and the weather. | [OpenWeather](docs/guides/openweather-key.md) |
| [Stories](#stories) | An AI retells the article, a voice reads it. | [Keys for the AI](docs/guides/README.md) |
| [Automatic tour](#-automatic-tour) | Hold the two feet on the map, walk, and each story starts by itself. The guide warns you of rain. | [OpenWeather](docs/guides/openweather-key.md) |
| [Your way and your tours](#-your-way-and-your-tours) | See where you walked, and send it as a postcard. | |
| [Your guide](#your-guide) | Facts, history or a bunny for children. | |
| [Questions](#questions) | Interrupt the guide and ask. | |
| [Your places](#your-places) | Star a place and find it again. | |
| [A place as a postcard](#a-place-as-a-postcard) | Send a place with its map, and the guide tells the story. | |
| [Photos](#photos) | Find out what you see, and keep your photos by place. | [Keys for the AI](docs/guides/README.md), [OpenWeather](docs/guides/openweather-key.md) |
| [Without internet](#without-internet) | Save an area on Wi-Fi and walk there offline. | |
| [Languages](#languages) | Articles from other countries in your language. | |
| [Current facts](#current-facts) | Opening hours, website, Google Maps. | [Geoapify](docs/guides/geoapify-key.md), [Tavily](docs/guides/tavily-key.md) |
| [Costs](#costs) | A budget for each service, and real numbers where there are some. | |
| [Backup](#backup) | Everything in one locked file, also for a new phone. | |

### Map and places
The upper half is the map. Pull the white panel down to see more of it. You are the blue dot, and its beam shows where you look. The sights are blue pins.

<details>
<summary><code>Look around, weather, turn the map, tap a name, vibrate near a sight</code></summary>

**A pin or a row in the list**\
Shows the place with a picture and a short text. It also says if the place is ahead or on your left. Hold the picture to see it on the full screen. Nothing speaks before you tap **Listen**.

**Drag the map**\
Shows the places where you look. The small round button at the left, **Back to me**, returns to you.

**Search a place or a town**\
The magnifying glass at the upper left. Type "Florence", and the map goes there and lists its places. A sight opens at once. It finds what has a Wikipedia article, so no street addresses.

**Weather**\
Above the magnifying glass, with a [free key from OpenWeather](docs/guides/openweather-key.md). A tap asks again and shows the next hours. Swipe up for the next days. Search for a town or move the map far away, and you see the weather there, until you tap the target button. How far the map must move and how often it asks by itself are in the **Global settings** under **Weather**, and so is the choice between °C and °F.

**Arrow or N**\
The map turns the way you walk. A tap on the arrow puts north at the top, a tap on the **N** lets it turn again.

**Names in your language**\
In the **Global settings** under **Languages**, **Names on the map**. As on the signs at first. 58 languages are free, or the map follows your profile.

**A name on the map**\
A restaurant or a shop without a pin can be tapped too. This needs a [free key from Geoapify](docs/guides/geoapify-key.md).

**The country, toilets, pharmacies and more**\
The white "i", below the search, shows how the locals like it: customs, clothes, tips and more, in your language. Your AI writes it once for each country, from Wikivoyage and the British travel advice. In the **Global settings** under **Country info**, choose after how many days it is written anew, 7 to 30. "Listen in your style" below it tells you the Wikivoyage article about the town or the country, in the style of your profile. The map shows what is around you, and the symbols list toilets, water, benches, cash machines, pharmacies, the police and hospitals. A tap on the wheelchair shows only accessible toilets. The baby shows where a changing table is, and opens Google Maps for places to nurse. Tap one in the list, and Google Maps leads you there. The red button shows the emergency numbers of the country, also without internet, and a tap opens your phone app with the number. The button appears with a [free key from Geoapify](docs/guides/geoapify-key.md). At its end, mothers and fathers find breastfeeding in public, child seats and trains.

**Vibrate near a sight**\
Has its own card in the **Global settings**, behind the red button. The phone vibrates within 50 m of a sight, also with the screen off. Choose short, twice, long or off, and how soon the same sight may vibrate again: after 5 minutes at first. While you stay there, it keeps still.

<img src="docs/screenshots/weather.jpg" width="240" alt="The weather over the lower half of the map: rain is likely in the afternoon, the next hours, wind and sunset" /> <img src="docs/screenshots/weather-days.jpg" width="240" alt="After a swipe up: also the rest of today and the next four days" />

<img src="docs/screenshots/map-large.jpg" width="240" alt="The map with the white panel folded down" /> <img src="docs/screenshots/map-japanese.jpg" width="240" alt="The coast around San Sebastián with Japanese names" />
</details>

### Stories
Every story is written for your profile from the Wikipedia article.

<details>
<summary><code>AI, length, voice and the lock screen</code></summary>

**AI service**\
In the **Global settings** under **Stories**. Claude, ChatGPT, Gemini or DeepSeek, with your own key. The cheapest model is chosen at first.

**Read along**\
Tap it while the guide speaks: the panel grows, and the text follows the voice in large letters.

**Longest story**\
From 30 seconds to 5 minutes.

**Voice**\
Tap a voice to choose and hear it. The voices of your phone are free. Google's voices sound more natural and need a [key](docs/guides/google-voice-key.md).

**Pause**\
On the place, in the notification and on the lock screen. The buttons of your headphones work too. A call pauses the story, and it goes on afterwards.

**When the AI doesn't answer**\
The app says why and reads the plain article. Tap the guide to ask the AI again.

<img src="docs/screenshots/story.jpg" width="240" alt="A story while it is told, the current sentence in bold" />
</details>

### Your guide
Three profiles come with the app. Change them, or describe your own guide in your own words.

<details>
<summary><code>Profiles, listeners and the whole prompt</code></summary>

**Green button**\
Lists the profiles. Tap one to choose it. **Edit** opens it, and that guide is then the chosen one.

**Describe your guide in your own words**\
For example "I love old bridges" or "Talk like a sailor". Each profile can have its own language, voice and length.

**Who's listening?** and **How many of you?**\
Tell the AI if it talks to children, adults or seniors, and to how many. Children and teenagers use the app only with a parent or legal guardian.

**The whole prompt**\
In the **Global settings** under **Stories**. Shows everything that the AI gets.

**Clone and share**\
Hold a profile to copy it or to share its settings as a file. **Share all** puts all of them into one file. Your keys never go into it. For a new phone, use a [backup](#backup).

**Import**\
Tap a `.wikaiw` file, or **Import a file** below the profiles. On a new phone, **Import** is on the first screen.

<img src="docs/screenshots/profiles.jpg" width="240" alt="The three profiles that come with the app" /> <img src="docs/screenshots/profile.jpg" width="240" alt="Hoppy the Bunny, a profile for children" /> <img src="docs/screenshots/share.jpg" width="240" alt="Sharing a profile as a file without keys" />
</details>

### Questions
**Ask** stops the story. You speak or type, get a short answer, or a longer one if you ask for it, and the guide picks up the story at the sentence you interrupted. Then the questions close by themselves, or with **Back**, and **Ask** shows them again. If you ask nothing, the guide gives you a little more time and then goes on. How long it waits is in the **Global settings** under **Questions**. When the article of the place doesn't have the answer, the app reads other Wikipedia articles, for example the one about the architect, and shows one button that opens the list of them. Tap one, and the guide tells it like a place, with your profile, and you can interrupt again. Only when they don't help either, or when you ask about prices or events, your AI searches the internet and shows the pages. That needs a [free key from Tavily](docs/guides/tavily-key.md), or DeepSeek.

<details>
<summary><code>Picture</code></summary>

<img src="docs/screenshots/question.jpg" width="240" alt="A question about a building and the short answer" />
</details>

### Your places
The star next to a name saves a place. The yellow button on the map opens all of them, and those you have heard. Swipe a heard place to the left to remove it, or hold it to select several. **Undo** brings it back. Its star and its photos stay.

<details>
<summary><code>Picture</code></summary>

<img src="docs/screenshots/your-places.jpg" width="240" alt="Your places with three stars" />
</details>

### A place as a postcard
Tap the small share button on the picture of a place. Your photo comes on the left, the map on the right, with the country, the day, the time and the weather. Once you have listened to the place, the guide tells its story on the postcard, and it goes out as a video. Before that, or if you like, it is a picture.

<img src="docs/screenshots/place-postcard.jpg" width="240" alt="The postcard of the Kursaal with a photo, the map, the day and the weather, and the guide who tells the story" />

<details>
<summary><code>The picture, the story, places without Wikipedia</code></summary>

**A picture for the left?**\
Choose one of your photos of this place, take one now or choose one from your phone. A new photo is kept with the place, as always. **Without a picture**, the guide waves.

**The guide tells the story**\
In the same words that you have heard, by the profile you have chosen. After a change of the profile, listen to the place once more. **Listen to it** plays it first. Untick it to send only a picture. A sound that you recorded with the photo doesn't go along.

**Links**\
The message with the postcard has links to the place on the map, to Wikipedia and to WikAiWalk.

**A place without a Wikipedia article**\
Can be a postcard too, also with what the guide says about it. A place of which the app knows only the name has no map on it, because you may be standing there.
</details>

### Photos
The dark blue camera button takes a photo. Hold it to choose one from your phone instead. An AI can tell you which place it shows, or what the thing in it is: a statue, a painting, a museum piece, a sign or a chair. Your photos are then kept with their places.

<img src="docs/screenshots/photos.jpg" width="240" alt="Your photos, sorted by place, with room for new ones" />

<details>
<summary><code>Find a place or a thing, names and dates, sounds, weather, share, remove</code></summary>

**Which place is this?**\
Tap **Ask the AI**, or choose the place yourself. The AI only suggests, and you confirm. Then the place opens as usual, with its article, **Listen** or **Guide**. The AI needs your [key](docs/guides/README.md). Choosing yourself needs none.

**A photo that knows where you stood**\
Shows the sights around that spot on a small map, free and without a key. Your phone asks if the app may have the location of the photo. Without it, the AI can still help.

**What is this thing?**\
The same **Ask the AI**. You get a short text at once, from Wikipedia if there is an article, and then **Listen** and **Ask**. If there is a sign next to the thing, take a photo with the sign in it: the AI reads it. It never guesses who made a thing or how old it is, and it can be wrong.

**On a place**\
Take the photo while the place is open, and tap **Save it to** with its name. **Your photos of this place** on its card opens the ones you have.

**Your places**, **Photos**\
Shows all your photos by place, with a camera for another one. **Add a photo** takes one or chooses one from your phone. Things have their own row, **Objects**. Swipe through the photos, or change their place.

**Remove a photo**\
Open it and tap **Remove**. For several, tap **Select** or hold a photo, tick them and tap the red button. They go **Only from WikAiWalk** at first. Choose **Delete it from the phone too**, and they are gone from your gallery as well. For a photo that came from your phone, Android asks you once more.

**Another name for a place**\
Open a photo and tap the pencil next to the name. The new name then stands on all photos of this place, on the map and on postcards. Choose from the names in the list, type your own, or tap **Ask the AI** for the name of today. If OpenStreetMap already has a newer name than Wikipedia, the app offers it. This needs a [free key from Geoapify](docs/guides/geoapify-key.md), the pencil doesn't.

**A photo without a name**\
**No name yet** and **No place yet** have the pencil too. Type a name, also without internet. **Find out** stays there for later.

**The right date**\
A photo from your phone keeps the date that is written in it. If it has none, it gets the date of its file. Is it wrong? Tap the calendar next to the date and choose the day and the time. It changes only in WikAiWalk.

<img src="docs/screenshots/photo.jpg" width="240" alt="An open photo with its name, the pencil, the date, the calendar and the buttons below" /> <img src="docs/screenshots/photo-date.jpg" width="240" alt="Choosing the day and the time of a photo" /> <img src="docs/screenshots/photo-remove.jpg" width="240" alt="Removing a photo only from WikAiWalk, or from the phone too" />

**On the full screen**\
Hold an open photo. Two fingers enlarge it, and a wide one turns with the phone. The **X** leads back.

**Close together**\
In the same list. Photos taken within about 150 m of each other stand together, with a small map.

**Share**\
Share one photo from its page. Or tap **Select** or hold a photo, tick several and share them at once. The copies you send don't say where and when you took them.

**Share postcard**\
On an open photo, or after **Select**. For each place, one of the photos becomes a postcard. Below it stand the name, the country, the day, the time, the weather and a few sentences. It goes out with your photos. A single photo goes out as its postcard, with a link to the place on the map.

**Add sound**\
Open a photo and tap it to record what is around you: waves, seagulls, bells. Up to 5 minutes. Then play it below the photo, or remove it with the bin. To remove several, tap **Select**, tick the photos, tap the red button and choose **Only the sounds**.

**Share with sound**\
When a photo has a sound, you choose whether it goes along. The photo or postcard is then sent as a video that plays it.

**Show on the map**\
Leads from a photo to its spot on the map. **Back to the photo** returns.

**The weather**\
With a [free key from OpenWeather](docs/guides/openweather-key.md), a photo you take with the app keeps the weather of its place and time.

**From your phone**\
Photos that you have already can be added too. A photo that is only in a cloud can't be deleted from here, and the app says so.

New photos are in the gallery of your phone, in the album **WikAiWalk**. The [backup](#backup) of the app can save them too. Sounds are only inside WikAiWalk, so remove a photo there and its sound is gone too.
</details>

### Without internet
Save an area on Wi-Fi, and its map, places, articles and pictures work there without internet. Your phone's voice reads.

<details>
<summary><code>Saving, updating and deleting an area</code></summary>

**Save an area**\
Search a town and tap the small arrow in front of its name, or open **Saved areas** in the **Global settings**. Pinch the map to choose how large the area is, up to 10 km. The page shows about how many MB it takes.

**If you want**\
AI stories, opening hours and loading with mobile data. All three are off at first, and the page shows what the stories cost.

**Update**\
The arrow becomes an update button. It loads everything again for free. New AI stories are a switch there.

**After 30 days**\
An area is deleted by itself. The app tells you three days before. It never does it without internet or while you are there: then it updates the area by itself. Your stars, photos and AI stories stay.

<img src="docs/screenshots/search-town.jpg" width="240" alt="Florence after a search, with the small arrow in front of its name" /> <img src="docs/screenshots/area.jpg" width="240" alt="Saving the area around Florence, with a frame on the map and the size in MB" />
</details>

### Languages
The app also searches the Wikipedia of the country you are in. Your phone translates it into the language of your profile.

<details>
<summary><code>Translation and other Wikipedias</code></summary>

**Original**\
On a translated place. Shows the text in its own language, and back.

**Translation**\
[Google Translate](https://cloud.google.com/translate) does it, on your phone and free. Each language is loaded once, about 35 MB.

**Wikipedias**\
In the **Global settings** under **Languages**. Choose which ones the app searches.
</details>

### Current facts
Opening hours and prices come from the internet and the map, always with their source. The voice tells only the story. **For your visit** below it shows the facts. A small note reminds you to check before you go.

<details>
<summary><code>Website, Google Maps, opening hours and the AI guide</code></summary>

**Google Maps** and **Website**\
On every place. If it has no website, your browser searches for it. Both need no key.

**Opening hours**\
From OpenStreetMap, with the date. They need a [free key from Geoapify](docs/guides/geoapify-key.md).

**Guide**\
On a place without an article. The AI looks for more about it, first in Wikipedia and then on the internet, and tells you. It can be wrong, and the app says so.

**Internet search**\
Off at first. Adds current facts to a story, with a [free key from Tavily](docs/guides/tavily-key.md) or with DeepSeek.
</details>

### Costs
The app is free. You pay an AI service only for what you use with your key.

<details>
<summary><code>Budgets, real costs and Wi-Fi</code></summary>

**Usage and costs**\
In the **Global settings**. A bar for each service shows what this phone has used.

**Budget**\
At first about 5 dollars a month for each AI, shown in your currency. The app stops there. Google's voice stops before it costs anything, unless you set a budget.

**Currency**\
In the **Global settings**. Chosen automatically at first, from your language and the country of your phone. You can choose another one, and each profile can have its own.

**Only on Wi-Fi**\
Uses the AI only on Wi-Fi.

**Real numbers**\
The app counts the amounts itself. DeepSeek also tells how much credit you have left, and Tavily how many searches you have used. For the AI services, a button opens the page with your real costs. The bill of the service is what counts.

<img src="docs/screenshots/settings.jpg" width="240" alt="Global settings with the bar for the costs on top" />
</details>

### Backup
**Global settings**, **Backup**. Saves everything in one encrypted file, at once or every day. Your photos come along if you want.

<details>
<summary><code>Folder, password, photos and import</code></summary>

**Password**\
6 to 32 characters. A longer one is safer. Nobody can open a backup when it is forgotten.

**Your backups are in**\
The folder **Documents/WikAiWalk** on your phone. The app makes it by itself, and the backups stay there when you remove the app. **Change** takes another folder, also one on the internet.

**Daily backup**\
Runs once a day. The latest 7 are kept, or as many as you set.

**Include photos**\
Off at first. **Smaller** looks good on a phone, **Original** keeps every detail, and the page shows how much space each needs. The photos lie beside the backups in the folder **WikAiWalk photos**, each only once and locked. The sounds of the photos are saved there too. Keep this folder together with the backups. If your folder is on the internet, photos go there only over Wi-Fi.

**Include tours**\
Off at first. They say where you walked and when.

**Import**\
Replaces everything, or only adds what is missing. Also the way to a new phone. For the photos, the app then asks you for the folder with your backups. Then they come back into the album **WikAiWalk**, each with its place.

<img src="docs/screenshots/backup.jpg" width="240" alt="Backup with a password, now or every day" />
</details>

## 🔒 Privacy and permissions

There is no account, no advertising and no server of ours. Profiles, places, tours, photos, sounds and settings stay on your phone. Keys are encrypted there. They leave it only to their own service, or in a backup, which is always locked with a password. Photos leave it only when you share them, ask the AI about one or include them in the backup. Sounds leave it only when you share them or include the photos in the backup. The stories you have heard are kept there for your postcards. The way of a tour leaves it only on a postcard that you send, or when you include the tours in the backup.

| Who | Gets what |
|---|---|
| Wikipedia | Your position, or the middle of the map when you look around. While the vibration is on or an automatic tour runs, also with the screen off. The position in a photo, if you choose one that has it, and the name of what the AI sees in a photo. The words you type to search a place. For a question that the article of a place can't answer, search words made from it. When you save an area, where it is |
| OpenFreeMap | The part of the map you see, also around a photo, and the areas you save |
| The AI you choose | The article, or the name and town of a place without one, your profile and your questions. When you ask it about a photo, that photo, without the time and the position in it, and the names of the places around you or the photo. When you ask it for the name of a place, the names and the first sentences about it. Never your exact position |
| Google | With a key for its voice, the text it reads. From the translator and the reader of map names, technical data such as the model of your phone |
| Geoapify | Only with a key: the place you tap, the place on a photo you open, and where you took a photo if the AI doesn't know the place. With **small sights** switched on, or after a tap on the white "i" below the search, also your position, to within about 10 m. When you save an area with opening hours, where it is |
| OpenWeather | Only with a key: your position to within about 1 km, when you take a photo with the app, and every 10 to 30 minutes while the map is open and shows the weather. On an automatic tour every 15 minutes, also with the screen off. The position of a place, not yours, when you have searched for it or moved the map there, for a postcard of it or of a tour, and when you hear it on a tour |
| Internet search, Tavily or DeepSeek | Only with a key: name, address and town of a place. For a question that Wikipedia can't answer, search words made from it |
| Frankfurter | Nothing about you. It sends the exchange rates |

The app has the full text in the **Global settings** under **Legal**, with the terms and all licences. More details are in the [architecture](docs/ARCHITECTURE.md#limits-of-the-outside-services).

<details>
<summary><code>Picture</code></summary>

<img src="docs/screenshots/legal.jpg" width="240" alt="The page Legal with its six entries" />
</details>

<details>
<summary><code>Permissions of the app</code></summary>

| Permission | For |
|---|---|
| Location, precise or rough | To find places around you, the next one on an automatic tour, and to draw your way |
| Internet and network state | To load articles, pictures, the map and stories |
| Service in the foreground, wake lock | To go on with the screen off |
| Notifications | To pause a story from the lock screen. The app also works without it |
| Vibration | To tell you that a sight is near |
| Physical activity | Only to count your steps, if you want that. The app also works without it |
| Start after switching on the phone | To go on with the daily backup, also with its photos |
| Microphone | Only to record a sound for a photo. The phone asks you the first time. The app also works without it |

The microphone is on only while you see **Recording the place**, and the recording stops when you leave the app. The app has no permission for the camera or your photos. When you speak a question, your phone's own speech input listens. Your phone's own camera takes the photos, and in its gallery the app only gets the ones you choose. Where they were taken, it only gets when you allow it there.
</details>

## 🐞 Common issues

<details>
<summary><code>Plain article, no vibration, no opening hours, no weather, no voice</code></summary>

| Problem | Fix |
|---|---|
| I hear the plain article instead of a story | The red message says why. Often there is no key, no credit at the service, or the AI is busy. A subscription such as Claude Pro doesn't pay for a key. Tap the guide in the message to try again. |
| The app doesn't vibrate | Check that vibration is on in the settings of your phone. The same sight vibrates again only when you have left it and the time in **Vibrate near a sight** is over. |
| It has stopped vibrating | It stops after you swipe the app away, after 30 minutes in one place, or after 10 if you haven't walked yet. It rests in a car or a train and while a tour is paused. Open the app again. It also stays still while your position is too rough. |
| No opening hours | They come from OpenStreetMap, where many places have none. **Website** or **Google Maps** often helps. |
| No weather on the map or on my photo | It needs a key from OpenWeather. A new key can take up to two hours before it works. Check the switches in the **Global settings** under **Weather**. Only photos that you take with the app get the weather. |
| No voice for my language | Install one in the settings of your phone, under text-to-speech. The app shows a button for it. |
</details>

Something else? [Report a bug](https://github.com/denisimmoos/WikAiWalk/issues/new/choose). Never write a key or your position into it.

## 📥 Get the app

There is no version to download yet. To build it yourself, you need JDK 21 and the Android SDK:

```
./gradlew :app:assembleRelease
```

The APK is then in `app/build/outputs/apk/release`. It needs Android 12 or newer and a phone with an arm64 processor.

For the development: [requirements](docs/REQUIREMENTS.md), [plan](docs/PLAN.md), [architecture](docs/ARCHITECTURE.md), [mockups](docs/mockup-2), [reviews](docs/reviews), [test protocols](docs/test-plans) and the [skills](.claude/skills) that Claude follows. New work goes to the branch `development`, `main` holds released versions.

## 📜 License

[Apache License 2.0](LICENSE). The parts of others in this app have their own licenses, see [third-party notices](THIRD-PARTY-NOTICES.md). Google's ML Kit, which translates and reads names on the map, is not open source.

## 🏅 Credits

- [Wikipedia](https://www.wikipedia.org) and its authors, for the articles. They are under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), and each story links to its article.
- [OpenStreetMap](https://www.openstreetmap.org/copyright) and its contributors, [OpenMapTiles](https://www.openmaptiles.org) and [OpenFreeMap](https://openfreemap.org), for the map
- [Natural Earth](https://www.naturalearthdata.com), for the borders of the countries.
- [Figtree](https://github.com/erikdkennedy/figtree) by Erik Kennedy, for the font.

## 🚶 Automatic tour

Hold the **two feet** on the map, or **Listen** at a place. Put the phone away and walk. The next story starts by itself when you are within 50 m of a new place, but never while another one is running.

<img src="docs/screenshots/tour-start.jpg" width="240" alt="The start of a tour: the clock says 60 minutes, and the guide says what weather is coming" /> <img src="docs/screenshots/tour.jpg" width="240" alt="A story on an automatic tour: Listen has become a clock with 48 minutes left, with the small skip button below it" /> <img src="docs/screenshots/tour-walk.jpg" width="240" alt="Between two stories: the way walked on the map, places around, and the places already on this tour" />

- **Tap the clock** for a pause. The time waits too.
- **Hold the clock** or the **two feet** to stop. **Undo** brings the tour back.
- **The small button below it** skips a story.
- **Tap any place on the map** to hear it at once.

<details>
<summary><code>Tap a place, rain and sun, more minutes, how long</code></summary>

**Tap a place on the way**\
Also one that is far away. The guide tells it at once, and it belongs to your tour. Then the map comes back to you, and the story before goes on. Heard enough of it? Tap the little guide beside the skip button.

**The weather that is coming**\
At the start, the guide says what to expect, with a remark that fits it. From 27 °C on, it reminds you of sun cream and of drinking. This needs a [free key from OpenWeather](docs/guides/openweather-key.md).

**Rain and sunset**\
Between two stories, the guide tells you when the sun rises or sets soon. With the key, it also warns you when rain, snow or a thunderstorm is likely. Choose how many minutes before in the **Global settings** under **Weather**.

**More minutes**\
Five minutes before the end, a **+** appears below the clock, and the guide asks if you want to walk on. It never interrupts a story for that. Each tap on **+** adds 10 minutes, and **−** takes them away again.

**How long**\
In the **Global settings** under **Tours**: from 15 minutes to 3 hours, 60 minutes at first. There you also choose how much a tap on **+** adds, up to 30 minutes. When the time is up, the last story is told to its end.

**The map**\
A tour starts with the map that follows you and turns with you. The arrow puts north at the top. No place comes twice on the same tour. A new tour tells it again.

<img src="docs/screenshots/tour-tapped.jpg" width="240" alt="A tapped place on a tour, with the little guide beside the skip button to end its story" /> <img src="docs/screenshots/tour-last-minutes.jpg" width="240" alt="The last five minutes: a yellow + beside the skip button, below the clock" /> <img src="docs/screenshots/weather-setting.jpg" width="240" alt="The settings of the weather: how long before the guide speaks of the sun and of rain" />
</details>

## 👣 Your way and your tours

An automatic tour draws your way on the map and saves it by itself. You don't want to keep it? Tap **Delete tour** on the page at its end. On any other walk, tap the **two feet** on the map. A second tap asks if you want to keep the way.

<img src="docs/screenshots/way.jpg" width="240" alt="The way as a blue line on the map, with 0.5 km and 486 steps beside the stop button" /> <img src="docs/screenshots/tours.jpg" width="240" alt="The Tours tab: a map with the way and three numbered places, and below it the tour with its times" /> <img src="docs/screenshots/tour-postcard.jpg" width="240" alt="The postcard of an automatic tour with its map and places, and what to leave out" />

<details>
<summary><code>Kilometres and steps, the history, a postcard of your tour</code></summary>

**How far**\
You see the distance while you walk. With **Count my steps**, also the steps. Your phone asks you once if the app may count them.

**Your places, Tours**\
All your tours, the newest first. The map shows the way and the places, each with the time when its story began. Open the tour to see also the weather at each place, if you have a key for OpenWeather. Tap a place to open it again.

**Share as a postcard**\
A postcard with the map and the places. It says in which country, on which day and at what time you began, and how the weather was. The text below it has a link to each place. You can leave out the links or the way. The single places have no times. On the postcard of a way that you drew yourself, up to three of your photos fit too.

<img src="docs/screenshots/tour-large.jpg" width="240" alt="An open tour: the map, the minutes, kilometres and steps, and the places with their time and weather" />

**Kilometres or miles**\
In the **Global settings** under **Places and internet**, for the whole app.

Your tours stay on your phone. **Include tours** puts them into the backup too, and is off at first.
</details>

## 💌 Greetings from Paris

<p align="center">
  <img src="docs/video/WikAiWalk-greetings-from-paris.gif" width="320" alt="Denis, the stick figure, saves Paris on Wi-Fi, walks there without internet, records the birds at the Seine and sends the children a postcard with their song" />
  <br />
  🔊 With sound: <a href="docs/video/WikAiWalk-greetings-from-paris.mp4">watch the video</a> (1 min 33 s)
</p>

[![Tests](https://img.shields.io/github/actions/workflow/status/denisimmoos/WikAiWalk/checks.yml?branch=development&label=tests)](https://github.com/denisimmoos/WikAiWalk/actions/workflows/checks.yml) [![Security](https://img.shields.io/github/actions/workflow/status/denisimmoos/WikAiWalk/security.yml?branch=development&label=security)](https://github.com/denisimmoos/WikAiWalk/actions/workflows/security.yml) [![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-blue)](LICENSE) [![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#-get-the-app) [![Vibe coded](https://img.shields.io/badge/vibe%20coded-with%20AI-blueviolet)](#contents)
