# Requirements

## Decided by Denis

1. **Android app** called WikAiWalk. Android only, no iPhone version.
2. **Spots from GPS.** The app uses the GPS position and the Wikipedia API to find articles about places nearby.
3. **All places, nearest first.** The app shows the real places around the user. Whole towns, districts and similar broad articles come last. Visits to an article don't count.
4. **Speaks only after a tap.** The user taps the interesting places to hear them. The app never starts a story by itself.
5. **Profiles.** Several profiles, each described in the user's own words, for example "surfer dude" or "very interested in history". The user chooses one. Three come with the app, written in English: Quick Facts (short and objective, chosen at first), History Expert (history and architecture, longer) and Hoppy the Bunny (a bewildered bunny for children). They can be changed and brought back, but not deleted. An update adds them and leaves the user's own profiles alone.
6. **Language.** Each profile names its language, and the AI writes in it. Any language is possible.
7. **AI story and voice.** The article goes to an AI, which rewrites it for the profile. A voice reads it aloud.
8. **Map.** OpenStreetMap with the user's position and the spots. Comes after the profiles and AI stories.
9. **Follow-up questions.** One button interrupts the story for a question, by record button or keyboard. The answer is short. Then the guide leads back to the story with a line in the style of the profile, each time in another way, and the sentence that was cut starts again from its beginning. In the last sentence, the guide only finishes this thought. When that sentence only says goodbye, a short goodbye follows the answer instead, and the story is over. After the end of a story, the guide only answers. When the AI fails, the story goes on with the cut sentence.
10. **Image and symbol.** Every place has a symbol on the map. One tap on it shows an image, so the user recognises the place, and a short introduction. A "Listen" button on that card is our proposal.
11. **Global settings** for AI keys, voice and more. They apply to every profile unless the profile overrides them. They are ordered by topic, with the costs at the top.
12. **Global AI prompt**, editable. The profile's words are added to it.
13. **Local language.** The app also searches the Wikipedia of the country, everywhere in the world. The country is that of the place itself, also when the user looks elsewhere on the map. If it can't be found out, the app asks for it. The user can choose the Wikipedias instead. Such an article is translated, see point 30.
14. **Wiki GPS API address** is configurable, with a default.
15. **Reset buttons** bring settings back to their defaults.
16. **Opening screen** with logo and slogan, fading into the main screen. The **friendly guide** appears for warnings and important messages.
17. **AI services.** Claude at first. The user can change to ChatGPT, Gemini or DeepSeek. Each service uses its cheapest model, and the user can choose another one, with a guess of what a story costs, or type the name of a newer one. Where the AI is chosen, a link opens a guide of its own to the key. All guides are in `docs/guides`, and the app opens them on the branch `development`, so they can change without a new version.
18. **Voice.** Google Chirp 3 HD reads, with the user's own key. Without a key, without internet or when Google fails, the voice of the phone reads.
19. **Contact for Wikipedia:** the address of this public repository.
20. **Functions first.** The functions work and are rock stable. The design came after them.
21. **More sources.** Opening hours and small sights come from OpenStreetMap through Geoapify, with the user's own free key. Hours are asked only after a tap on a place, small sights only when the user switches them on. More sources can follow.
22. **Website or web search.** A button on the card opens the place's own website, or a ready-made search for it. The address of the search is a setting, Google at first, and a profile can have its own.
23. **AI internet search.** If the user switches it on, the app searches the internet after "Listen", or after a tap on a place without a pin, for what is current: opening hours, prices, events. It never takes such facts from Wikipedia. It uses a free service, and shows page and date with every fact. Off by default, and a profile can overrule it.
24. **Bubbles** on the card of a place: opening hours, additional info, nice to know. Each one is only there when something was found. Below a story, **For your visit** shows opening hours, prices and events in full. The voice tells only the story. A small note below the text says that information can be old. It is never spoken.
25. **Tap anything on the map.** A tap on a restaurant, a shop or anything else with a name, also without a pin, shows what it is. The app takes the name under the finger. If the AI internet search is on and finds something, the card has a short summary with its sources, and "Listen" reads it aloud. A button on every card, also of places with a pin, opens Google Maps, next to the one for the website or web search.
26. **AI guide.** The card of every place without a Wikipedia article has the button "Guide" in place of "Listen". It asks the AI to find out more about the place. The guide tells it aloud in the style of the profile. It asks only after a tap on this button. The search uses Tavily or DeepSeek, as chosen in the settings. Without a key for it, the AI tells only what it knows, and says when it doesn't know the place.

27. **Design.** Light and modern, as in the [second mockup](mockup-2/README.md), with all its elements and icons. Three small round buttons lie at the upper right of the map: red for the global settings, blue for the profiles, yellow with a star for "Your places". In the list of profiles, a round green button with "Edit" below it opens a profile. The lower half has only the image and the text of a place, with bigger buttons "Listen" and "Ask" at the right, which reach up into the map. The name of the current profile stands small and slightly transparent at the lower edge of the map, above "© OpenStreetMap contributors".
28. **Own position in numbers.** Coordinates, accuracy and age are in the global settings. The main screen has only the blue dot, and a message when something is wrong with the position.
29. **Whole picture.** The picture of a place fills its frame. A tap shows all of it, still inside the lower half.
30. **Translated texts.** The text of a place and the plain article appear and are read in the language of the profile, or else of the app. Names of places stay as they are on the signs. A switch shows and reads the original. Translating is free and happens on the phone. Each language is loaded once, by itself only on Wi-Fi. On mobile data the app asks first.
31. **Vibration near a sight.** The phone vibrates when the user comes near a sight from Wikipedia, also with the screen off. It never speaks by itself. The global settings have a card of its own for it: off, short, twice and long. Short is the default. The same sight can vibrate again after 5 minutes at first, or after 15, 30, 60 minutes or a day (Denis), but not while the user stays there.
32. **Fast answers.** What is known about a tapped place appears at once. The rest is added as it arrives, and the summary while the AI writes it. When Geoapify needs longer than a second, the card opens with the name and its buttons.
33. **Listeners.** A slider says who is listening: kids, teens, young adults, adults or seniors. Adults is the default. A switch next to it means mixed ages. A second slider says how many: just me, two of us, or a group of three or more. Both are global, and each profile can have its own. They are building blocks of the prompt.
34. **The whole prompt.** The global settings show what the AI gets for the current profile, one card for each building block.
35. **Your places.** Every card has a star. "Your places" shows all starred places, and in a second list what was heard and when. A tap opens a place on the map again, also one that is far away. The lists stay on the phone, except in a backup.
36. **Search in lists.** The lists of languages, Wikipedias and countries have a search field. It finds a language by its English name, its own name, its name in the language of the phone, or its code.
37. **A map that turns.** What the user looks at over the phone is at the top of the map, also while standing still. A phone without a compass uses the way the user walks. A button above + and − puts north at the top instead, and back. Its icon shows which one is on: a red arrow or an N. Pins and their names stay upright. After dragging the map with one finger, it no longer turns until "Back to me". A zoom doesn't stop it.
38. **Left and right.** The list and the card say on which side a place is, for example "250 m, on your left". It counts from where the user looks, or without a compass from the way the user walks. More than 2 km away, or when the direction is unknown, they say "north-east" instead.
39. **Questions beyond Wikipedia.** The AI looks for an answer in the article first. When it isn't there, or when the user asks for something current, the app searches the internet with the service chosen for it, and the AI answers from the pages. It says that the answer is from the internet, and the pages are shown. If they don't help either, it says so and doesn't guess. The user hears and sees that a search is running.
40. **A panel that folds.** The white panel fills the lower half at every start. Its grip folds it down, by a drag or a tap, to the picture with the buttons, or to the nearest place while none is chosen. Listen and Ask stay on its edge. A question, a tap on the picture and a new warning open it again. While the app is open, it stays as the user left it.
41. **Share and clone profiles.** Holding a profile clones it or shares it as `<name>.json.wikaiw`. "Share all" puts all profiles into one file. Only settings are shared, never a key, so there is no password. Keys go to a new phone with a backup.
42. **Open a file.** A tap on a `.wikaiw` file in any app opens the import. It shows what is inside before anything changes. Of several profiles, each can be left out. A name that exists becomes a copy. A file with a password from version 0.48 or older still opens, but its keys are left out.
43. **Backup.** In the global settings, always with a password: at once, or every day into a folder of the user's choice. The newest daily ones are kept, 7 at first. A backup holds profiles, settings, keys, budgets, starred and heard places. The import replaces everything or only adds what is missing. A daily backup that fails is told on the start screen and as a notification.
44. **Guided start.** A new installation leads through the setup: language and guide, then one key on each screen (AI, Google's voice, internet search, Geoapify), and at last what is ready. Every key is tested at once and can be skipped. The first screen imports a backup or shared profiles. On a new phone, a backup is taken over completely, without a question. Whoever updates the app doesn't see it. "Guided start" in the global settings starts it again and keeps the keys.
45. **Names on the map.** As on the signs at first. The global settings offer the language of the profile or a fixed one, 58 in all. Only free maps from the data of OpenStreetMap are used, without a key. A place without a name in this language has its local name or one in Latin letters. The usual map is that of OpenFreeMap. The pictures of OpenStreetMap can be chosen instead, and an own address for pictures counts at once.
46. **Legal age.** Before anything else, the app asks once on every phone, also after an update: "I am at least 18 years old and of legal age where I live." Without the tick, there is no way on. The page links the terms and the privacy page. A backup doesn't bring the answer along.
47. **Legal.** The last entry of the global settings: imprint, privacy, terms of use, stories made by AI, location, sources and licences. The imprint has Denis's name, and an issue on GitHub is the contact. The list of the software comes from the libraries that are really in the app.
48. **Children and teenagers.** The bunny and the groups for children and teenagers stay (Denis). A small note says that under 18, the app is only for use under the supervision of a parent or legal guardian: in the guided start, below the profiles and in each profile. The terms say more.
49. **Report a story.** A small "Report" at the end of every AI story and answer, for every AI. The user picks one of four reasons and stays in the app. Only the text, the place, the AI, the reason and the version of the app are sent. The app says thank you only when the report has surely arrived. As long as there is no place for reports, there is no button.
50. **Before Android asks for the location.** The app says what it uses the location for, also with the screen off, and offers "Not now".
51. **Find a place by photo.** One small dark blue camera button to the left of Listen, or at the right edge while no place is open (Denis). The user takes a photo or chooses one from the phone. "Ask the AI" sends it, together with the names of the places nearby, but never the position. The AI suggests one place and says why, and the user confirms, chooses another one or takes another photo. Then the usual card opens. A place that isn't in the list is looked up in Wikipedia. One without an article has a card where the user stands if the photo was taken just now, otherwise links to Google Maps and the web search. Nothing is sent before the tap.
52. **Photos by place.** The photos stay in the gallery of the phone, and the app links them to their places (Denis). While a place is open, one tap saves a new photo to it. Its card says how many photos it has, and there is no button on its picture (Denis). "Your places" has a third tab with all of them. A photo can be opened, given another place and removed, the app's own ones also from the phone. They are not in a backup.

## Proposed by Claude, not confirmed point by point

- A story goes on with the screen off, and headphone buttons work.
- Every story links its Wikipedia article. The AI uses only facts from the article and says so when it does not know.
- When the AI fails, the app reads the plain article, or stays silent if the user prefers.
- The app is always light, also on a phone in dark mode. A symbol on each pin says what the place is. The spoken sentence is dark, the rest of the story grey; which one it is, is an estimate from the time.
- Settings for speaking speed, budgets for each service and mobile data.

## Changed after the first try, 23 December 2026

Denis tried version 0.7.1. The list showed towns and a district instead of the sights, because visits favour famous names and the English Wikipedia knew few places nearby. Denis then decided points 3, 4 and 13. Before that, the app had an automatic tour that announced places by a score of visits, closeness and detail. It is still in the history, last in version 0.7.1. The [mockup](mockup/README.md) still shows it.

## Changed after the first AI stories, 25 December 2026

- A slider sets the longest AI story, from 30 seconds to 5 minutes. It starts at 2:30. A profile can have its own.
- The user can choose a voice for each language. A tap on a voice chooses it and plays a sample at once. A profile can have its own.
- Denis chose Google Chirp 3 HD as the voice. The app counts the characters and changes to the phone's voice before Google's free million of the month is used up.
- The user can choose a woman or a man as the Google voice, and the pitch of every voice. A profile can have its own.
- A budget for each service in a currency of the user's choice, about 5 dollars a month at first for each AI and only what is free for the others. A page shows what each service has used, with a bar, a budget and a stop switch, and a message says when a service starts to cost money. A choice between Wi-Fi only and mobile data comes from the mockup.
- The map fills the upper half of the main screen, and more when the panel is folded. It shows the own position, which moves with the user, and follows it. The own position is a blue dot with a beam in the direction the user looks, the sights are blue pins.
- The first tap on a place, on the map or in the list, shows image and short text. Only "Listen" starts the audio.
- The map comes before the AI warnings and the follow-up questions.

## Still open

Nothing at the moment. New questions go into the issue "Decisions needed from Denis".
