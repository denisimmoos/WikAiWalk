# The country by the AI: no internet, costs and battery

2 January 2027, version 0.96.3. Checked: the whole panel behind the "i" without internet and with a connection that breaks off, what is kept, what an area holds, and what costs money or battery.

## Found and fixed

- Without internet, the app tried both sites again and again before it said so. Now it says so at once.
- When the AI broke off, both sites were asked again at the next try. Their texts are kept now, also for a second language.
- With one site missing, "Try again" asked both. Now only the missing one.
- For another part of the same country, the saved text is shown when a new one can't be written.
- Wikivoyage often says "too many requests" for a few seconds. The app waits as long as it asks for, and tries 4 times at most.
- The AI took a rule from signs at single memorials for a custom of Germany. The rules for it are stricter, and what never changes isn't written by it any more.

## As it should be

- Emergency numbers, general advice, money, languages, plug and side of the road need no internet.
- Toilets and the others are kept for 30 days. Without internet an older answer nearby is shown.
- Half a page is never saved. A failure leaves the saved one.
- Nothing is fetched or written in the background, and nothing twice at the same time. The page is only written while it is open.
- A saved area has the texts of countries that were opened before. Nothing that costs is loaded ahead.

## Not fixed

- An area could also get its country and the toilets around in advance. That costs money, so Denis decides.

## Not tested

- A real phone. What the AI writes with a real key, only Denis has seen.
