---
name: fixed-facts
description: Check what is written into the code of WikAiWalk but changes in the world, such as currencies, emergency numbers, holidays, AI models, prices and free limits, when it was last checked more than 6 months ago, and correct it. Use before a release, when work on the app goes on after a break, when Denis asks whether something is still right, and when a list with facts is added or changed.
---
# Fixed facts older than 6 months

Denis, 2 January 2027: what stands in the code and is older than 6 months is checked, and corrected when it is no longer right.

`docs/FIXED_FACTS.md` has every such fact, with its place, its source and the day it was last compared with that source. That day counts, not the age of the file.

## What is due

```
awk -F' *[|] *' -v old="$(date -d '6 months ago' +%F)" -v now="$(date +%F)" '$5 ~ /^20/ && ($5 < old || ($6 ~ /^20/ && $6 < now)) {print $2 " | " $3 " | " $5 " | " $6}' docs/FIXED_FACTS.md
```

It prints what was checked too long ago, or has reached the day in "Ends". Nothing printed: nothing to do, go on with the work.

## Check

1. Only what is due. Read its source itself, today. What you remember is no source, and neither is a saved copy of a page that is older than the last check.
2. Compare line by line, by a script where there is one. Look also for what is new, not only for what is wrong.
3. Right: set today's date in the table, and in the other places that the row names.
4. Wrong: correct the code, its test, and every text that says the same. Search for the old value in `strings.xml`, `docs`, `README.md` and the other skills.
5. The source can't be reached, or two sources disagree: leave the value and the old date, and tell Denis.
6. Run the tests of what you changed. Then one pull request with the changes, apart from other work. It says for each fact what was compared and what is different.

## What may be corrected without asking

| Fact | Do |
|---|---|
| Currency, plug, language, side of the road, holiday, price, free limit, address, name of a voice | Correct it, and tell Denis what was different |
| Emergency number | Only by the rules in `docs/EMERGENCY_NUMBERS.md`. Show Denis every changed number |
| A new AI model, or one that has gone | Suggest it with its price. The list, the usual model and what the user has chosen change only with a yes, see `chosen-ai-model` |
| A service that now costs something, or has new terms | Tell Denis first |
| What Denis decided, such as the national day of Argentina | Stays |

The merge needs Denis's yes, as always.

## New facts

A change that writes a new fact into the code adds its row to the table in the same pull request. It isn't a fact of this kind when it can't change, such as the metres of a mile, when it is a decision about the app, or when the app asks for it itself, such as exchange rates. Libraries have Dependabot.
