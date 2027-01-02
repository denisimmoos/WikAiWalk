# Emergency numbers

A wrong number is worse than none. So a number is in `core/src/main/resources/emergency-numbers.txt` only when two sources agree, and the app says what is missing.

A line is: country, the number that reaches all three services, police, ambulance, fire brigade. `-` means none, or none that differs from the first.

## Sources, 2 January 2027

| Source | What it has |
|---|---|
| [Travel advice of the British government](https://www.gov.uk/foreign-travel-advice), "Getting help", by its [content API](https://content-api.publishing.service.gov.uk/) | Number and service, 226 countries and areas, not the United Kingdom |
| [Android's list](https://android.googlesource.com/platform/packages/services/Telephony/+/refs/heads/main/ecc/input/eccdata.txt), revision 2 | Number and service, 227 countries and areas |
| [libphonenumber](https://github.com/google/libphonenumber) 9.0.46, `isEmergencyNumber` | Numbers without their service, 238 countries and areas |

## Rules

1. The travel advice names a number for a service: it counts when Android or libphonenumber has it too.
2. The travel advice names another number for that service: the ones of the two others don't count.
3. The travel advice names nothing for it: the number counts when Android and libphonenumber agree. Both come from Google, so this is weaker.
4. 112 reaches everything in the European Union, Iceland, Liechtenstein and Switzerland. In Norway it is the police.

`tools/make_emergency_numbers.py` applies them. It prints every country where the sources differ.

## By hand

- Left out although Android and libphonenumber agree, because the travel advice says that there is no such number, or names an ordinary phone number: Marshall Islands, Liberia, South Sudan, both Congos, Gambia, the ambulance in Djibouti, ambulance and police in São Tomé, ambulance and fire brigade in Ethiopia. North Korea, because nobody else confirms it.
- Somalia is left out. The borders in the app count Somaliland as a part of it, which has its own numbers.
- Gibraltar 999: [its police](https://www.police.gi/news/new-999-emergency-number-1251). Jersey 999: [its government](https://gov.je/StayingSafe/EmergencyPlanning/pages/reportinganemergency.aspx). The ambulance in Sri Lanka, 1990: the travel advice and [the service](https://www.1990.lk/about-us/). Åland as Finland, Saint-Barthélemy as Saint-Martin.
- Bonaire, Saba and Sint Eustatius have 911. The borders in the app count them as the Netherlands, so `EmergencyCountries` knows where they are.

218 countries and areas have a number, 191 of them for all three services.

## Again

Look through the sources again after 6 months, see the skill `fixed-facts`. Then change the date in `emergency_source` in `strings.xml`, above and in [FIXED_FACTS.md](FIXED_FACTS.md).
