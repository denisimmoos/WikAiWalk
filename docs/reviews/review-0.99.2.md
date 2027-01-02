# Review 0.99.2

2 January 2027, version 0.99.2. Only the change to the country info was looked at, not the whole app.

**Found and fixed**

- "Shops: mostly closed" had lost its day (reported by Denis). The AI now picks one of a few answers for shops and tap water, and the app writes the words.
- A day on which nobody rests in a country is refused, and so are lines that are only true today.
- Lines for mothers and fathers that are too long were cut at a comma and could lose a condition. They are left out now.

**Tested**

- The answers, the refused days, older saved pages and the page in the app, simulated.

**Not tested**

- What a real AI writes, and a real phone.
