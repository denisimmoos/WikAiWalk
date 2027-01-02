# Fixed facts

What is written into the app, but can change in the world. Each row was compared with its source on the day in "Checked". After 6 months it is checked again, by the skill `fixed-facts`. "Ends" is a day that is known in advance.

| Fact | Where | Source | Checked | Ends |
|---|---|---|---|---|
| Names and prices of the Claude models | `AiModels` | [Claude's prices](https://platform.claude.com/docs/en/about-claude/pricing) | 2027-01-02 | - |
| Names and prices of the ChatGPT models | `AiModels` | [OpenAI's prices](https://developers.openai.com/api/docs/pricing) | 2027-01-02 | - |
| Names and prices of the Gemini models, which ones need billing | `AiModels` | [Google's prices](https://aistudio.google.com/docs/pricing) | 2027-01-02 | - |
| Names and prices of the DeepSeek models, price of its search | `AiModels`, `DeepSeekSearch` | [DeepSeek's prices](https://api-docs.deepseek.com/quick_start/pricing) | 2027-01-02 | - |
| Which AI models see photos | `AiModels` | The pages of the models at each service | 2026-12-26 | - |
| Version of Claude's interface, and the models with a stand-in after the safety check | `Claude.kt` | [Claude's documentation](https://platform.claude.com/docs/en/api/versioning) | 2026-12-26 | - |
| Price and free characters of Google's voice | `Budget.kt`, `CharacterMeter` | [Google's price list](https://cloud.google.com/text-to-speech/pricing) | 2026-12-26 | - |
| Google's speakers and their languages | `GoogleSpeakers.kt` | [Chirp 3 HD](https://docs.cloud.google.com/text-to-speech/docs/chirp3-hd) | 2026-12-25 | - |
| Free credits of Geoapify | `CreditMeter`, `price_geoapify` | [Geoapify's price list](https://www.geoapify.com/pricing/) | 2027-01-02 | - |
| Free searches of Tavily | `SearchMeter`, `price_tavily` | [Tavily's credits](https://docs.tavily.com/documentation/api-credits) | 2026-12-26 | - |
| Free questions of OpenWeather | `WeatherMeter`, `price_weather` | [OpenWeather's price list](https://openweathermap.org/price) | 2027-01-02 | - |
| Steps to each key | `docs/guides` | The links in each guide | 2026-12-25 | - |
| Rules and limits of Wikipedia, the maps and OpenWeather | `docs/ARCHITECTURE.md`, "Limits of the outside services" | The links there | 2026-12-23 | - |
| Currencies with an exchange rate | `Currencies.KNOWN` | `https://api.frankfurter.dev/v2/rates?base=USD`, without metals, funds and coins of the internet | 2027-01-02 | - |
| Countries with a new currency, such as the euro | `Currencies.NEWER` | [Countries with the euro](https://european-union.europa.eu/institutions-law-budget/euro/countries-using-euro_en), and the list of ISO 4217 for the others | 2027-01-02 | - |
| Languages, plug, volts and side of the road of each country | `country-facts.txt` | See [COUNTRY_INFO.md](COUNTRY_INFO.md) | 2027-01-02 | - |
| National day of each country | `tools/make-holidays.py` | See [COUNTRY_INFO.md](COUNTRY_INFO.md) | 2027-01-02 | - |
| Holidays | `holidays.txt` | `tools/make-holidays.py` with the newest library | 2027-01-02 | 2036-01-01 |
| Pages of each country at Wikivoyage and in the travel advice | `country-sources.txt` | The two sites | 2027-01-02 | - |
| Towns where another language is spoken | `language-places.txt` | See [COUNTRY_INFO.md](COUNTRY_INFO.md) | 2027-01-02 | - |
| Emergency numbers | `emergency-numbers.txt`, date in `emergency_source` | See [EMERGENCY_NUMBERS.md](EMERGENCY_NUMBERS.md) | 2027-01-02 | - |
| Borders of the countries | `countries.bin` | [Natural Earth](https://www.naturalearthdata.com), with `tools/make_countries.py` | 2026-12-26 | - |
| Android version that Google Play asks for | `gradle/libs.versions.toml` | [Google Play](https://developer.android.com/google/play/requirements/target-sdk) | 2027-01-02 | - |

`PRICES_CHECKED` in `Budget.kt` is what the app shows below every price. It is the oldest "Checked" of all rows with a price or a free limit.
