# The country: customs and good to know

What stands behind the info button. The AI that the user has chosen writes it for every country, from two sources (Denis, 2 January 2027). Until 0.96.1 the texts were in the app, written in advance for 21 countries.

## Sources

| Source | What the AI gets of it |
|---|---|
| [Wikivoyage](https://en.wikivoyage.org/), English, CC BY-SA 4.0 | "Respect", "Talk", "Eat", "Drink", "Stay healthy", "Cope", and the parts on holidays, culture, money and tips. Up to 33,000 letters |
| [Travel advice of the British government](https://www.gov.uk/foreign-travel-advice), Open Government Licence 3.0 | "Laws and cultural differences". Up to 9,000 letters |

## What is in the app

Money, languages, plug and the side of the road never come from the AI (Denis). In 0.96.2 it wrote long sentences there, partly in English, and no plug.

| What | From where |
|---|---|
| Money | Java's own list, in the language of the user |
| Languages | `country-facts.txt`, from the official languages in CLDR, by hand for about 40 countries. At most 4 |
| Plug and volts | `country-facts.txt`, from the article "Mains electricity by country" of the English Wikipedia, 2 January 2027. Where it names several voltages, the one of a household was chosen by hand |
| National day | `holidays.txt`. The date was chosen by hand from the article "National day" of the English Wikipedia, 2 January 2027. Where a country has several, one was taken: 9 July for Argentina, 26 January for India, 30 July for Morocco, 11 November for Poland. Overseas parts of France and the USA have the day of that country |
| Holidays | `holidays.txt`, the days off in the whole country until 2036, from the Python library [holidays](https://github.com/vacanza/holidays) (MIT licence). Holidays of single regions are missing |
| Side of the road | `country-facts.txt`, checked against "Left- and right-hand traffic" of the English Wikipedia |

| For mothers and fathers | `family-facts.txt`, 41 countries, see below |

`tools/make-holidays.py` writes `holidays.txt`. Run it again when a country changes a day, and before 2036.

The national day comes first and always has its date (Denis). Then come the next three holidays. The AI writes their names in the language of the user, but not their days. Days that follow the moon can be a day earlier or later, and the page says so. 8 places have no national day on the list: the United Kingdom, Western Sahara, the Antarctic, Montserrat, Pitcairn, Saint Helena, South Georgia and the British Indian Ocean Territory. There the AI gives one with its date, or none (Denis).

Without a word about clothes in the sources, the page says "Dress appropriately." (Denis).

Tap water and shops are by the AI, but it can only choose one of a few answers, such as "sunday closed", and the app writes the words (`CountryAnswer`). In 0.98.2 the page said "Mostly closed" for shops that are closed on Sundays only (Denis). A day on which nobody rests in this country is refused. Each answer is the usual one in the country: a town or a shop can differ.

Where an article says something about shops and tap water, in any part of it, the sentence goes to the AI with its heading. Before 0.99.2, most of them never reached it. Looked at with the real articles of 19 countries on 2 January 2027, among them Israel, Iran, Egypt, the Emirates, Spain, Greece, Japan, Nepal and the USA.

`core/src/main/resources/country-sources.txt` has the address of each country on both sites, made on 2 January 2027. 13 have no travel advice, among them the United Kingdom.

Wikivoyage answers "too many requests" (429) to whole networks at times. The app asks one question per country, waits as long as the answer says, up to 30 seconds, and tries 4 times at most.

## For mothers and fathers

At the end of the page (Denis, 2 January 2027). `family-facts.txt` holds only what an official page says, all looked up on 2 January 2027:

| What | From where |
|---|---|
| Child seats | The WHO's road safety country profiles of 2023, and the British travel advice for Oman, Panama and Uruguay, GOV.UK for the United Kingdom. "No" in these profiles is left out, because it may be out of date. The USA and Canada are only "needed", as it differs from state to state |
| Child seats in taxis | GOV.UK for the United Kingdom |
| Trains | The railways: National Rail, Trenitalia, Renfe, Deutsche Bahn, SBB, ÖBB, SNCF, JR Central, Amtrak, Irish Rail, DSB, CP, ČD. For Belgium, the Netherlands and Poland the [European Consumer Centre Germany](https://www.evz.de/en/topics/transport/train/travelling-with-children/). In Germany, older children travel free with an adult on long-distance trains, which isn't shown |
| Breastfeeding in public | United Kingdom: NHS. Ireland: [HSE](https://www2.hse.ie/babies-children/breastfeeding/tips-techniques/in-public). USA: [NCSL](https://www.ncsl.org/research/health/breastfeeding-state-laws.aspx). Poland: [commissioner for human rights](https://bip.brpo.gov.pl/pl/content/zawstydzanie-matki-karmi%C4%85cej-dziecko-w-miejscu-publicznym-jest-niezgodn%C4%85-z-prawem-form%C4%85-nier%C3%B3wnego). France: [a bill of the National Assembly](https://www.assemblee-nationale.fr/dyn/17/textes/l17b0677_proposition-loi.pdf) says that no law forbids it. Italy: [health institute ISS](https://www.epicentro.iss.it/allattamento/politiche-di-protezione). Germany: [research service of the Bundestag](https://www.bundestag.de/blob/436874/562f377b30a97efb9d18ad95112eedb3/wd-7-092-16-pdf-data.pdf). Singapore: answer of the Ministry of Home Affairs in parliament. Denmark: a decision of the equality board in 2013, [as reported](https://cphpost.dk/2013-06-03/general/restaurants-can-just-say-no-to-breasts-equality-board-rules/) |

No official page on breastfeeding was found for an Arab country. The chosen AI fills in what is missing, in the same question that writes the page (Denis). It says what is usual and never names a law, because a wrong one could hurt a mother. How people breastfeed there is always asked, as a custom matters as much as the law. These lines have the note "From your AI, not checked". What it isn't sure of is "Unknown, ask the locals".

Pages from before 0.99.1 get only these lines, with the small question for gaps. `VERSION` stays, so nobody pays for a page twice.

The tip about changing tables in big supermarkets is for the countries of Europe and comes from Denis, not from a source.

## Rules for the AI

1. Only what the sources say. Where they say nothing, it writes "-", and the page shows that (Denis). Only tips, festivals and the gaps described below and the lines for mothers and fathers may come from what it knows, never laws.
2. A custom of one place, such as a mosque, is no rule for the whole country.
3. A law is one only when a source calls it so.
4. Nothing of the profile but its language: no style, interests, age or position (Denis).
5. 3 to 6 tips of each kind (Denis). 4 or 5 stay 4 or 5. Only below 3 may it add well-known customs, never laws. If there are still fewer than 3, the app asks once more, without the sources.
6. Every line must make sense alone. In 0.96.2 it told visitors of Germany not to keep their hands in their pockets: Wikivoyage names that as a rule on signs at some memorials. Rules of single sites stay out now.
7. The yellow box is only for countries where most visitors meet strict rules, such as in a mosque.
8. The app uses the model that the user has chosen in the global settings. It never takes another one by itself (Denis).
9. Festivals that are not on the list may come from what the AI knows (Denis), but only with a day that is the same every year and that it is sure of.
10. At most two laws, in 15 words.
11. Every line is true on any day of the year, because a page is kept for weeks (Denis). Nothing about today or the season. If something holds only on some days, in Ramadan, in one region or at one kind of place, the line says so, or it is left out.

The app checks rule 11 as far as it can (`CountryInfo.isAlwaysTrue`): lines with words like "today" or "currently", and lines that call something closed without saying when, are left out and asked for once more. It knows these words in English, German, Spanish, French and Italian. It can't see a region or Ramadan that the AI has forgotten.

| Line | What could go wrong the same way | What stops it |
|---|---|---|
| Shops, tap water | "Closed", "Mostly good" | Fixed answers, and a second question |
| Tips, meeting, eating, traditions, laws | "Restaurants are closed", "Today is a holiday" | The check, and rule 11 |
| Clothes | A scarf is for mosques, not for the street | Rule 11 only |
| Mothers and fathers | A long line that is cut before its condition | It is left out instead of cut |
| National day, festivals | A day that moves every year | The list in the app. From the AI only days that stay the same |
| Money, languages, plug, side of the road | Nothing that changes with the day | The lists in the app |

The lines are described in `CountryPrompt`. What the AI writes beside them is left out.

## When it is written

| What | When |
|---|---|
| A country for the first time | The page is open, there is internet, a key and budget, and at least one source answers |
| Again | After "Write it again" or "Try again", and when the page is opened and the text is older than the days in Global settings: 7 to 30, 14 at first (Denis) |
| "Write everything again" in Global settings | Each country when it is opened next, with new sources. Nothing is deleted, and "Undo" takes it back |
| An old text, and no new one can be written | The old one, with its date. The next look tries again |
| One source missing | The app waits a moment and asks it once more. If it is still away, the page is written from the other one and says so. When the page is opened again, the app asks the missing one by itself, once while it runs, and writes the page anew from both |
| Gaps | If meeting, eating, traditions, tap water, shops, the names of the holidays or tips are missing, the app asks the AI once for these lines alone, without the sources, so it costs next to nothing. What the articles say about shops and water goes with it, when that is asked. Laws are never asked for like that. Pages that were saved before 0.99.2 get this question once. What the AI isn't sure of stays "-" (Denis, 2 January 2027: on the first opening much was empty, and there after loading again) |
| It breaks off | Nothing is saved, and the sources are kept for 7 days |
| No internet | The saved text. For another part of the same country, the one that is there. Otherwise general advice |

It costs about 0.1 US cents with Claude Haiku 5.5, 3 with Sonnet 5.6, 5 with Opus 5.6 and 10 with Fable 5.2, worked out from the length of Turkey's sources.

`CountryPrompt.VERSION` goes up when saved texts aren't good enough any more. Then each is written anew when it is opened.

## Listen in your style

The box below the note tells the article of Wikivoyage about the town or the country in the style of the profile. It is a story like that of a place, and nothing of it goes into the written info, which stays the same for every profile. See "Listen in your style" in [REQUIREMENTS.md](REQUIREMENTS.md). A story costs about 0.1 US cents with the cheapest Claude and up to about 9 with the dearest, worked out and not measured. It is saved with the version of its article, so the same one is not paid for twice.

## The fixed words

Headings, the general advice and the note about the AI stand in `strings.xml` in English and in `country-info-de.txt`, `-es`, `-fr` and `-it`: the English text, a tab, the other language. Claude wrote them, no native speaker has read them. ML Kit translates them on the phone for every other language, and its mark stands below.

## Languages by region

In Switzerland, Italy and Spain, people greet each other in other languages in some regions, so the first tip and some customs follow the region (Denis). `language-places.txt` has about 300 towns with their language, and the nearest one decides. Right at a language border it can be wrong. The positions are those of Wikipedia and Wikidata. The ones of Galicia, Ponferrada and Puebla de Sanabria were written by hand, to about 1 km.
