# Tests for every failure

Each row belongs to the same row in "When something fails" in [ARCHITECTURE.md](ARCHITECTURE.md). The names are those of the tests, so a search in the repository finds them. "Phone" means that only a real phone can show the last part.

| Failure | Tests | Phone |
|---|---|---|
| The phone lost the key | `a lost Keystore entry asks for the key again`, in `KeysTest` and `KeySettingTest` | |
| No AI key, wrong key, limit reached | `every problem before the first word leads to the plain article, and is news only once`, `the plain article always says that it is one, and why`, `with the screen off, a problem of the AI is a notification, and the plain article plays`, `the user can prefer silence, which always says why` | |
| Budget reached, stopped, or only on Wi-Fi | `at the limit nothing is sent until the next month, or until the user changes it`, `a service that is switched off gets no request`, `with the AI only on Wi-Fi, mobile data brings the plain article and the reason` | Real mobile data |
| Budget of Google's voice or Geoapify | `stops before the free characters are used up, and starts again next month`, `stops at the free credits of the day` | |
| A service starts to cost money | `a message comes once a month for each service, until the budget changes`, `the first costs bring a message, also as a notification while the app is away` | |
| No real numbers from DeepSeek or Tavily | `every failure has its reason, and an old number never stays`, `a slow service is given up`, `DeepSeek and Tavily tell their real numbers, and a failure has a reason and another try` | A real key |
| No exchange rate | `rates are loaded once in half a day, and kept without internet`, `a budget follows the rate, and still counts without one` | |
| Wrong model | `tells the failures apart, and never shows the key`, `every cause has its own text` | |
| The AI breaks off | `a story that breaks off ends with a whole sentence and a message`, `a story that ends early says why, also when it is over`, `an empty or broken story is not saved` | |
| AI too slow, or no internet | `20 seconds of silence are too long, a long story is not`, `no internet and no text`, `a changed article is asked for again, but the old text helps without internet` | |
| No internet in a saved area | `without internet, places, texts, cards, pictures and the map come from the saved area`, `a town is saved after a search, and works without internet` | Flight mode |
| Wikipedia is too busy | `a search that is too busy is asked again after 5 seconds`, `a busy search doesn't hold up the text of a place`, `error 429 waits as long as asked`, `a broken server of one language doesn't hide the others, and one that never works doesn't stop saving`, `one language that fails doesn't hide the others, and the next try asks only that one`, `a busy Wikipedia is asked again by itself, while counting and while saving` | |
| Saving an area is interrupted | `it waits for Wi-Fi, also after a new start, and Android wakes it then`, `new stories that were interrupted go on with the next one`, `an update after a stop is not taken for the work before it`, `the end of one job doesn't stop the other` | A real network |
| The phone is full while an area is saved | `a full phone stops it, and what is there stays` | |
| Parts of an area can't be loaded | `one place that fails is counted, and an update brings it without losing the others`, `an update that brings no map or no picture keeps the old one`, `a translator that never answers doesn't hold up the area`, `opening hours are there without internet, and their failure stops nothing`, `a failure that nobody has thought of doesn't end the app` | |
| The AI fails while it writes an area's stories anew | `a story is written anew when the user wants it, and the old one stays until then`, `new stories that the AI has stopped are not paid for twice at the next try` | A real key |
| A weak signal | `with a weak signal, the story of an older article is told instead of a failure` | On a walk |
| The description of a saved area can't be understood | `an area whose description is broken takes no space for ever` | |
| Wikipedia not reachable | `without internet the saved places stay, and the app tries again after a pause`, `without internet the position still works` | Flight mode on a walk |
| The search for a place fails or finds nothing | `without a connection nothing is asked, and it says why`, `after too many requests the next word waits as long as Wikipedia says`, `nothing found is said only after both searches`, `without a result or without internet, the page says what to do` | Flight mode, and a real search |
| Geoapify fails | `failures have a reason and growing pauses, and a new key is tried at once`, `with a key for Geoapify, small sights and opening hours are shown, and a failure hides no place` | |
| The sources of the page about a country fail | `without the sources the AI must not guess`, `one source is enough, and the page knows that the other one is missing`, `Wikivoyage gets the time that it asks for` | |
| The AI or the internet fails on the page about a country | `a connection that breaks off while the AI writes costs no second question to the sites, and another language neither`, `without internet nothing is asked, and the text for another part of the country helps`, `a failure of the AI keeps what was written before` | A real key |
| Wikivoyage has nothing or can't be reached for "Listen in your style" | `TravelGuidesTest` | Flight mode |
| Toilets, drinking water, benches, cash machines, pharmacies, police and hospitals can't be looked up, or there are none | `a failure of one kind isn't shown with the next one`, `a failure is explained, can be tried again, and Google Maps still helps`, `nothing nearby offers a wider look, and then Google Maps` | A real key |
| A country without texts, and a language that isn't written yet | `a country without texts has general advice and its money`, `a language without texts is written by the translator, and the page is English until then` | The real translator |
| The country for the emergency numbers isn't known, or a number isn't confirmed | `without a position, the last country is named with its time`, `without a position, another country can be chosen`, `where no number is confirmed, the app says so`, `near a border, what works in both countries comes first` | A real border |
| The internet search fails or is slow | `every failure has its reason and its service, and the next try is not blocked`, `the search runs next to the story, which neither waits for it nor says what it finds`, `stops at the free searches, and the test of a key costs none` | A real search |
| The internet search finds nothing | `nothing found is not made up, and without its town a place is not searched` | |
| The map with names in a language is not reachable, or the phone can't draw it | `the map can have names in a language, and a tap takes the name from it`, `a phone that can't draw the other map shows the usual one and says why`, `the login page of a hotel is no style` | |
| A tap on the map finds nothing | `the name under the finger goes to Google Maps, at once and also when nobody knows the place`, `without the app of Google Maps, the browser opens it`, `when nothing is found or nobody can be asked, there is a reason`, `without the internet search, a tapped place has no Listen, but still Google Maps, and several can be chosen` | A real tap |
| The name under the finger can't be read | `on the real map, nearly every tap finds its name`, `without the internet search, a tapped place has no Listen, but still Google Maps, and several can be chosen` | A real tap |
| No summary for a tapped place | `a summary without a page is dropped, and without an address nothing is searched` | |
| The AI guide without a search | `without a search the AI still answers, and the reason is known` | A real search |
| The AI guide without the AI | `without the AI nothing is searched`, `the guide's story is told instead of the article, and can be told again`, `the AI guide tells about a place without an article, and only a tap asks` | |
| Wikidata names no website | `a place without a website opens a search, also at another address for a profile`, `Wikidata names website and town, and says when it doesn't know them` | |
| A wrong address for the search | `the address of the search is checked, and a missing placeholder is added where it is clear`, `the search for places without a website can be changed, also per profile` | |
| The country is unknown | `where the app doesn't know the country, it asks for it once` | |
| Error 429 | `error 429 waits as long as asked`, `error 429 without a time waits 5 seconds`, `a very long wait is handed to the caller` | |
| An answer the app can't read | `broken answers are reported and not repeated`, `without internet the saved places stay, and the app tries again after a pause` | |
| A story or the position fails on an automatic tour | `a story that fails is not tried again, and the tour goes on`, `an old position starts no story`, `without the exact position, no tour begins` | |
| The guide has no sentences in the language of the profile | `a guide without words in the language of the profile writes them, and the tour still ends`, `a guide that has only words for the screen doesn't hold up the tour`, `without an answer to a question that was only written, the tour still ends` | |
| The guide can't speak, or no position while the way is drawn | `without an answer, or with half of one, there is only the English text for the screen`, `without a position for a while there is a gap that doesn't count` | A real walk |
| GPS weak or off | `without any position the search is called lost after a minute`, `lost position is said`, `switched off location shows a message and recovers` | |
| Phone call or other audio | `a call pauses the story, and it goes on afterwards`, `after a call of a quarter of an hour, the story still goes on` | A real call |
| The player hasn't moved for a while | `a player that was stuck for a moment goes on, and the story isn't lost`, `it goes on twice from the same spot, and again as often once the story has moved` | |
| Headphones removed | `removed headphones pause the story` | Real headphones |
| The phone is full, and a change can't be saved | `on a full phone the changes wait with a message, and are saved when there is room`, `a full phone has a message on the start screen until the changes are saved` | A really full phone |
| The phone is full, and costs can't be counted | `a full phone is never called a reached budget, by none of the six services` | |
| A file of the user can't be read | `no failed read leads to an overwritten file of the user`, `the user's own names are never overwritten when they can't be read`, `what can't be read at two starts is kept under another name, and the app can save again`, `no backup is made of only a part of the data`, `a file that can't be read has a message on the start screen` | |
| The phone's own voice fails in the middle | `a voice that fails in the middle says so after the good parts`, `with the screen off, a voice that fails in the middle is a notification` | |
| The chosen voice fails | `when the chosen voice stops working, the phone's own one goes on` | |
| Google's voice fails | `when Google's voice fails, the phone's voice reads and the app says why`, `after a failure it is not asked for a minute, unless a key works` | |
| A new address doesn't work | `a wrong address is not saved, a working one is, and one tap resets it` | |
| An own address stops working | `when an own address stops working, one tap on the start screen resets it` | |
| The map can't be loaded | `without the map and Wikipedia, a place can still be heard from its card`, `without a connection an old file is good enough, and the app doesn't ask all the time` | |
| The usual map can't be drawn or loaded | `a phone that can't draw the other map shows the usual one and says why`, `the map can have names in a language, and a tap takes the name from it` | Smooth on a real phone |
| A report can't be sent | `a report has its six fields, and counts only with a receipt`, `with a key the AI tells the story, in the language of the profile` | |
| No introduction or image | `without the map and Wikipedia, a place can still be heard from its card` | |
| A question gets no answer | `without an answer there is a reason, and the story goes on`, `an answer that breaks off is spoken as far as it goes`, `without a key for the search, an AI that never answers is a problem, and not a promise to look` | |
| The app is closed while an answer or an article from Ask is told | `an article goes on when the app is closed and opened again, and stopping it keeps its text` | The notification and the lock screen |
| Other articles for a question can't be read | `an article that can't be read doesn't take the other one away`, `when Wikipedia fails and there is no internet search, a line says so and the AI still answers`, `a slow or busy Wikipedia doesn't let the user wait for long`, `without another article, the internet is asked at once` | |
| Nothing is asked, and the AI can't write the way back to the story | `without the AI the way back is a sentence that is there already`, `the way back that fits the story is used only when it is one short sentence` | |
| The beginning of the cut sentence isn't found | `a sentence without a pause before it belongs to the one before`, `odd files don't break it` | |
| No app for speech | `a typed question is answered, and the story goes on` | Speaking a question |
| A voice names its country in an unusual way | `a voice that names its country in the old way is still offered` | |
| No voice for the language | `a language without a voice is reported`, `a missing voice offers to install one and shows the text` | |
| No camera app, or no room for a photo | `a phone without a camera or without room says so`, `a camera that writes nothing, and a photo that can't be opened, are no photos` | A real camera |
| Android ends the app behind the camera | `a photo finds its place although Android has ended the app behind the camera` | |
| The AI doesn't know the place on a photo | `an unknown place can be chosen by hand, and the photo can be taken again` | Real photos |
| The AI can't be asked about a photo | `each problem of the AI has its message, and the photo stays`, `without a key, the user chooses the place or adds the key, and comes back to the photo` | |
| The place on a photo has no article | `a place far from here without an article can be looked up elsewhere`, `a place without an article has its name, here with a card and elsewhere for a search` | |
| A photo was deleted in the phone | `a photo that is gone says so, and a cancelled camera changes nothing` | |
| The phone doesn't let the app delete a photo | `photos are kept by place, and can be looked at and removed`, `a photo from the phone is deleted there too, once Android has asked`, `of several photos, Android asks only about those of other apps, and a no keeps all of them` | Android's own question |
| A photo has no position, or the phone keeps it back | `zeros and impossible numbers are no position`, `the position is read from the file, also when only the original has it` | The switch in Android's photo picker |
| Wikipedia knows nothing around the photo or doesn't answer | `without sights around the photo or without Wikipedia, the AI can still help` | |
| No weather for a photo | `without internet it tries again, but not when the weather may have changed`, `a refused key is asked once and never shown`, `without the weather, a photo is as before, and one from the phone never asks for it` | A real key |
| No new weather for the map | `without internet the last weather stays for a while and then goes`, `a refused key is not asked every few minutes`, `a new key instead of a refused one is tried at once`, `without internet the window shows the last weather, and tries again`, `a refused key is explained in the window`, `without the forecast the window says so`, `without a key, or switched off, nothing is on the map and nobody is asked` | A real key |
| The AI doesn't know a thing | `an unknown object asks for its sign, or is kept without a name` | Real photos |
| A photo can't be copied for sharing | `several photos can be ticked and shared, also of several places` | Android's list of apps |
| Photos can't all be saved with a backup | `a full folder is a problem of the photos only, and is solved by itself when there is room`, `photos go into the backup in the chosen size, and a full folder can be tried again` | A real full folder |
| A photo can't be opened or read for the backup | `a photo that can't be opened is told, and one that was deleted is not`, `photos that break off never keep the others out of the backup` | |
| A folder in a cloud is still loading | `a cloud that is still loading loses no photo, and is tidied up later`, `the folder of the photos is not made twice while a cloud is still loading`, `a folder that is still loading after the last look is not complete` | A real cloud |
| A backup runs into the one before | `a backup that begins while the one before is tidied up keeps all its photos` | |
| The folder for the photos is on the internet, and there is no Wi-Fi | `photos wait for the Wi-Fi when the folder is in a cloud` | A real cloud |
| Android ends the app while photos are saved or come back | `what was interrupted goes on later, and half a file is written again`, `a full phone stops, and it goes on from there` | Many photos on a phone |
| No folder is chosen for the photos of a backup, or the app was ended meanwhile | `without the folder of the photos the app goes on, says so and asks again`, `the photos also come when Android has ended the app while the user was choosing the folder` | The real list of folders |
| Photos of an imported backup are elsewhere, missing or damaged | `without the right folder they wait, and what is missing is told`, `the photos of a backup come back from the folder, and go on without those that are missing`, `damaged photos of a backup never keep the others from coming back` | |
| The phone is full while photos come back | `a full phone stops, and it goes on from there` | |
| Nothing can be recorded, or the recording is interrupted | `each way in which nothing is recorded has its message, and the photo is as before`, `a call or leaving the app keeps what was heard until then`, `what was recorded until Android ended the app is still there` | A real microphone |
| A video with a sound can't be made | `a phone that can't make the video sends the photo and says so` | A real video |
| A postcard can't be written, because the phone is full | `after hearing it, the user sends it with the voice, also at the second try on a full phone`, `the postcard of a tour goes to other apps with its links` | |
| A sound is missing in a backup | `a photo comes back without its sound, and the sound follows when the folder has it` | |
| The translator fails, or doesn't know a language | `what can't be translated says so`, `without internet or when it takes too long, loading ends`, `card and story load a language together, and the story doesn't wait for ever` | The real translator |
| A shared file or a backup can't be read | `damaged, foreign and newer files are told apart`, `values that somebody has typed into a file can't break the app`, `a shared profile can't lead the app to another server` | |
| The keys of an import can't be saved | `when the phone can't save the keys, nothing has changed` | |
| A backup fails | `when a backup fails, the old ones stay and the reason is known, also after a restart` | A real folder |
| The AI names a place far away from the photo | `a place far away comes with a warning and the places nearby` | Real photos |
| No app can open a link | `a link that no app can open says so` | |
| Android ends the app | `when Android ends the service, the story stops too`, `everything survives a restart`, `heard places survive a restart` | Android ending the app |
| No image for a place | `without an image in the article, Wikidata is asked`, `without a licence or an answer there is no image, but still the text` | |
| The sharp picture for the full screen doesn't come | `holding the picture of a place shows it on the full screen, with zoom, until the X or the way back` | Flight mode |
| The phone is turned while a picture is open | `a wide picture turns with the phone until it is closed`, `holding an open photo shows it on the full screen, which turns with the phone, and the X leads back to the photo`, `a tall picture leaves the screen as the phone wants it` | The rotation lock of a real phone |
| A slow image | `a late picture changes only the notification, not the sound` | |
| Wikidata or Geoapify can't say if a place has a new name | `after a failure it asks again the next time`, `without a key there is no hint, but the user can type a name and take it back` | A real key |
| The AI can't say how a place is called today | `after a failed search the AI still answers, and the next try searches again`, `when the AI fails or knows nothing, the sheet says so and the list stays` | A real key |

## All at once

`EnduranceTest` uses the real app in a made-up world.

- **A walk of 4 hours:** 160 stories, one after the other. Memory, saved data, files and threads must stop growing.
- **Random taps:** 1,000 steps on each of the oldest and the newest Android version. A third of all answers fail in one of eight ways, the voice fails too, the phone is turned, the location goes off, and strange texts are typed. The app must not crash, must not keep closed screens in memory, and must tell a story afterwards.

The simulated phone doesn't show battery use, real sound or real networks. The skill `test-plans` says how to check those on a walk.
