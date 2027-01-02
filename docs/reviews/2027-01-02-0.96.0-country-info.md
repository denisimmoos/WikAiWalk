# The country: customs and good to know

2 January 2027, versions 0.96.0 and 0.96.1. Only the new function was checked: the texts, the languages by region, the panel, the search, and in 0.96.1 the languages and the signs on the map.

## Found and fixed

After the test app was sent:

- After a search, the list of hospitals and police said "Only your country is searched". It is about the town that was found, so it says "this country" now.
- TalkBack still called the map one of toilets, fountains and benches, and the button didn't say that the country is behind it.
- What belonged to "All" is out of the code.

## Not fixed

- 21 countries have texts. The others show general advice and the money.
- Right at a language border, the nearest town can speak the other language. The user can switch.
- The languages were not read by native speakers, and the real translator was not tried with these texts.

## Tested

The tests of the new function, on Android 12 and 17, and its pictures. The whole app was checked with 0.96.3, where the AI writes the texts instead.

## Not tested

- A real phone and real keys.
- The texts with somebody from each country.
