# The country: customs and good to know

What stands behind the info button. The texts are in `core/src/main/resources/country-info.txt`, in the app, the same for every profile, in its language (Denis). No AI writes them while the app runs, so they work without internet and cost nothing.

21 countries have texts: Switzerland, Germany, Austria, Liechtenstein, France, Italy, Spain, Portugal, the United Kingdom, the Netherlands, Greece, Croatia, Turkey, Morocco, Egypt, the United Arab Emirates, Thailand, Japan, Indonesia, the United States and Colombia. In every other country the app says that they are missing, and shows the general advice and the money.

## Sources, 2 January 2027

| Source | For |
|---|---|
| [Wikivoyage](https://en.wikivoyage.org/), "Respect", "Talk", "Buy" and others of each country, CC BY-SA 4.0 | Customs, clothes, tips |
| [Travel advice of the British government](https://www.gov.uk/foreign-travel-advice), "Laws and cultural differences" | Laws, clothes at religious places |
| For Colombia: [Lonely Planet](https://www.lonelyplanet.com/articles/things-to-know-before-traveling-to-colombia) and [Frommer's](https://www.frommers.com/destinations/colombia/planning-a-trip/etiquette), because Wikivoyage couldn't be reached | Customs, clothes, tips |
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
| `~fr` | A language region. What follows replaces the first tip and the topics |

Events that move are known for 2027 only. They need new dates every year.

## The language of the profile

- German, Spanish, French and Italian were written by Claude in advance, in `country-info-de.txt` and so on. A line is the English text, a tab and the other language. A text that is changed in English needs its four lines again, otherwise the test `the languages written in advance have every text` fails, and the phone translates it until then.
- Every other language is translated on the phone by ML Kit, as the articles of Wikipedia are. It loads about 35 MB once, and asks first with mobile data. Until then the page is in English and says why. The mark of Google stands below it.
- No native speaker has read any of them yet.

## Languages by region

In Switzerland, Italy and Spain, people greet each other in other languages in some regions, so the first tip and some customs follow the region (Denis). `language-places.txt` has about 300 towns with their language, and the nearest one decides. Right at a language border it can be wrong. The positions are those of Wikipedia and Wikidata. The ones of Galicia, Ponferrada and Puebla de Sanabria were written by hand, to about 1 km.

## Again

Once a year and before a release: the events, the laws, and the date in `customs_source` in `strings.xml`.
