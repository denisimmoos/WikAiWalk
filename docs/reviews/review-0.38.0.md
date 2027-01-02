# The whole code: bugs, inconsistencies and duplicates

2026-12-26, version 0.38.0. Source: pull request [#77](https://github.com/denisimmoos/WikAiWalk/pull/77).

## Found and fixed

- The app searched the internet, which costs a search, before it noticed that the AI has no key.
- Places described as "Gemeinde auf der Insel …" were shown as sights.
- A damaged saved file or answer is now handled the same way everywhere.
- Text that Google refused to speak counted as used characters.
- A phone clock that was far ahead once could stop the monthly counts for ever.
- A voice engine could stay in memory after nobody waited for it any more.

Copies brought into one place: the meaning of an error status, hiding a key in a message, reading saved files, the words of a description, switches, dates and the buttons to the key guides.

## Tested

All unit tests and lint.

## Not tested

The new models with real keys, and a real phone.
