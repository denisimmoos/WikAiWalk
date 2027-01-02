# Currency, tours in a profile, and the joined parts of the country page

2 January 2027, version 0.98.0. Two reviews with fixes, then a look at the fixes. Checked: the currency in the settings, at the first start and in a profile, the length of tours in a profile, the page about a country with its renewal and the filling of gaps, "Listen in your style", the second AI for small jobs, unused code and the size of the app.

## Found and fixed

- Bulgaria's money was the lev. It has had the euro since 2026, and older phones don't know that, so the app now corrects such countries.
- A long sentence of the AI about tap water or shops was left out, and then the short answer to the second question was ignored too. The gap stayed, although it was paid.
- "Back to me" while a travel guide of a searched town was open: the way back led to the country of that town, and not to that of the user.
- "Kolumbien" found nothing on an English phone. The search now knows the names in 16 languages.
- These names made the opening of the list slow. They are now made ready in the background.
- The privacy page said that exchange rates are only asked for after choosing another currency. Now it depends on the currency, also the automatic one.

## Checked, and good

- What a page about a country costs at most: one answer, and one small question for its gaps. When a source was missing, the page is written once more while the app runs. The chosen AI only takes over from the cheapest one at small jobs, and never at this page, so the two don't add up.
- An old text stays old: filling its gaps doesn't make it younger, and "Write everything again" with "Undo" costs nothing.
- A budget is the same money in every profile, whatever its currency.
- An older dollar becomes the automatic currency, and every other choice stays, also from a backup.

## Smaller

- No unused texts, pictures, functions or imports were left, apart from one import.
- The APK went from 20.95 to 20.82 MB. Gone are lists for reflection and debuggers, licences that were in it several times, a list of web domains for cookies, and the signature for Android 6 and older.
- Not done: loading the reader for names on the map through Google Play services. It saves almost 6 MB, but on phones without these services no name could be tapped.

## Not tested

- A real phone, a real AI key, and how fast the list opens on an older phone.
