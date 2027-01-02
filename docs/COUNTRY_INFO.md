# The country: customs and good to know

What stands behind the info button. The texts are in `core/src/main/resources/country-info.txt`, in the app, the same for every profile (Denis). No AI writes them while the app runs, so they work without internet and cost nothing.

20 countries have texts: Switzerland, Germany, Austria, Liechtenstein, France, Italy, Spain, Portugal, the United Kingdom, the Netherlands, Greece, Croatia, Turkey, Morocco, Egypt, the United Arab Emirates, Thailand, Japan, Indonesia and the United States. In every other country the app says that they are missing, and shows the general advice and the money.

## Sources, 2 January 2027

| Source | For |
|---|---|
| [Wikivoyage](https://en.wikivoyage.org/), "Respect", "Talk", "Buy" and others of each country, CC BY-SA 4.0 | Customs, clothes, tips, words |
| [Travel advice of the British government](https://www.gov.uk/foreign-travel-advice), "Laws and cultural differences" | Laws, clothes at religious places |
| Java's own list of currencies | The money of countries without a text |

The app names the first two below the texts. They were shortened by Claude. No local has read them yet.

## Rules

1. Only what a source says. Customs differ from person to person, so the texts say what is usual and never what people are.
2. No rule that isn't one. In many countries with a Muslim majority, a scarf is for the mosque and not for the street.
3. A law stands there only when the travel advice names it.
4. The most important thing comes first, for example the rules in a mosque.

## A line

`@CH` begins a country. Then, in this order:

| Line | Meaning |
|---|---|
| `= In a mosque` … `=` | What comes before everything else, with its own tips |
| `+` and `-` | What locals like, and what is better not done. 3 each |
| `meet:` `wear:` `eat:` `tradition:` `law:` | One or two sentences. `law:` can be left out |
| `event: 08-01 \| Name \| Note` | A day of every year, or from and to. With a year for one that moves |
| `fact: Title \| Text` | Money, languages, tap water, plug |
| `word: Meaning \| Word \| Language \| How to say it \| What the voice reads` | The last one only for other letters |
| `~fr French` | A language region. What follows replaces the first tip, the topics and the words |

Events that move are known for 2027 only. They need new dates every year.

## Languages by region

Switzerland, Italy and Spain have other words in some regions. `language-places.txt` has about 300 towns with their language. The nearest one decides, so right at a language border it can be wrong, and the user can switch. The positions are those of Wikipedia and Wikidata. The ones of Galicia, Ponferrada and Puebla de Sanabria were written by hand, to about 1 km.

## The voice

- It is always one of the word's own language, never that of the profile (Denis). Google's Chirp 3 HD first, then the phone.
- Chirp 3 HD has [no Swiss German, Catalan, Basque, Galician or Romansh](https://docs.cloud.google.com/text-to-speech/docs/chirp3-hd), and its Portuguese is that of Brazil. Android has no voice for Romansh, so there the button is missing.
- "Grüezi" is read by a German voice, which gets the sounds as `customPronunciations`. If Google refuses them, it reads the word as it is written. This was never tried with a real key.
- "How to say it" was written by Claude for readers of English.

## Again

Once a year and before a release: the events, the laws, and the date in `customs_source` in `strings.xml`.
