# Reviews and test plans

What was checked in WikAiWalk, what was found, and what was never tested. Newest first.

- A **review** says what Claude found in the code and what was fixed.
- A **test plan** says what Denis could try on the phone with a version.
- [FAILURE_TESTS.md](../FAILURE_TESTS.md) names the automatic test for each failure.

The reviews up to 0.91.0 were written down on 1 January 2027, from the pull requests, issues and reports of their time. No review was done with a real phone or real keys.

## Reviews

| Date | Version | Review |
|---|---|---|
| 2027-01-02 | 0.98.0 | [Currency, tours in a profile, and the joined parts of the country page](2027-01-02-0.98.0-currency-and-country.md) |
| 2027-01-02 | 0.97.1 | [Listen in your style, and what came with it](2027-01-02-0.97.1-listen-in-your-style.md) |
| 2027-01-02 | 0.96.3 | [The country by the AI: no internet, costs and battery](2027-01-02-0.96.3-country-by-ai.md) |
| 2027-01-02 | 0.96.0 | [The country: customs and good to know](2027-01-02-0.96.0-country-info.md) |
| 2027-01-02 | 0.94.0 | [Every Android version, before `main`](2027-01-02-0.94.0-every-android-version.md) |
| 2027-01-02 | 0.94.0 | [Emergency numbers](2027-01-02-0.94.0-emergency-numbers.md) |
| 2027-01-02 | 0.93.1 | [Cash machines, pharmacies, police and hospitals](2027-01-02-0.93.1-pharmacies-police-hospitals.md) |
| 2027-01-01 | 0.91.2 | [Ask and the article of another place](2027-01-01-0.91.2-ask-mixup.md) |
| 2027-01-01 | 0.92.2 | [Toilets, drinking water and benches](2027-01-01-0.92.2-toilets-water-benches.md) |
| 2027-01-01 | 0.91.0 | [Full review of 0.91.0](2027-01-01-0.91.0-full-review.md) |
| 2027-01-01 | 0.91.0 | [The whole code: clean-up, costs and the user's data](2027-01-01-0.91.0-clean-up.md) |
| 2027-01-01 | 0.91.0 | [Ask in every situation](2027-01-01-0.91.0-ask.md) |
| 2027-01-01 | 0.89.1 | [Battery and efficiency](2027-01-01-0.89.1-battery.md) |
| 2027-01-01 | 0.89.1 | [The branch `test`](2027-01-01-0.89.1-test-branch.md) |
| 2026-12-31 | 0.86.1 | [The whole app at 0.86.0](2026-12-31-0.86.1-whole-app.md) |
| 2026-12-31 | 0.79.2 | [The whole app after 0.79.1](2026-12-31-0.79.2-whole-app.md) |
| 2026-12-30 | 0.73.2 | [The whole app before a release](2026-12-30-0.73.2-before-release.md) |
| 2026-12-29 | 0.69.1 | [Three reviews of the whole app: 0.69.1, 0.71.1 and 0.72.1](2026-12-29-0.69.1-whole-app.md) |
| 2026-12-28 | 0.56.0 | [Stability, backups and the user's data](2026-12-28-0.56.0-stability.md) |
| 2026-12-28 | 0.52.0 | [The whole app with the new photo pages](2026-12-28-0.52.0-whole-app.md) |
| 2026-12-27 | 0.50.1 | [The app and every text in it](2026-12-27-0.50.1-texts.md) |
| 2026-12-27 | 0.48.0 | [Two reviews of the whole app](2026-12-27-0.48.0-whole-app.md) |
| 2026-12-26 | 0.43.0 | [The whole app: bugs, inconsistencies and battery](2026-12-26-0.43.0-bugs-and-battery.md) |
| 2026-12-26 | 0.38.0 | [The whole code: bugs, inconsistencies and duplicates](2026-12-26-0.38.0-code.md) |
| 2026-12-25 | 0.24.1 | [Every failure on purpose, and a walk of 4 hours](2026-12-25-0.24.1-failures.md) |

## Test plans

A plan is a list of steps, not a proof that somebody did them. The last column has only what Denis reported and what is written down. Empty means: nothing written down, not "passed". Some versions were replaced by the next one on the same day.

<details>
<summary><code>All 115 plans, 0.39.0 and later</code></summary>

| Date | Plan | Reported |
|---|---|---|
| 2027-01-02 | [0.98.1](../test-plans/2027-01-02-0.98.1.md) |  |
| 2027-01-02 | [0.98.0](../test-plans/2027-01-02-0.98.0.md) |  |
| 2027-01-02 | [0.97.1](../test-plans/2027-01-02-0.97.1.md) |  |
| 2027-01-02 | [0.97.0](../test-plans/2027-01-02-0.97.0.md) |  |
| 2027-01-02 | [0.97.0, renewing the country info](../test-plans/2027-01-02-0.97.0-country-renewal.md) |  |
| 2027-01-02 | [0.96.4](../test-plans/2027-01-02-0.96.4.md) |  |
| 2027-01-02 | [0.96.3](../test-plans/2027-01-02-0.96.3.md) | "-" at clothes and at traditions. Denis wanted a sentence for clothes, and the national day with its date and the next holidays. Changed in 0.96.4 |
| 2027-01-02 | [0.96.2](../test-plans/2027-01-02-0.96.2.md) | No plug, texts too long, partly in English, and nonsense about Germany. At least 3 tips and at most 6 wanted. Changed in 0.96.3 |
| 2027-01-02 | [0.96.1](../test-plans/2027-01-02-0.96.1.md) |  |
| 2027-01-02 | [0.96.0](../test-plans/2027-01-02-0.96.0.md) | No few words, the info in the language of the profile, an "i" on the map, and all symbols on the map at once. Changed in 0.96.1 |
| 2027-01-02 | [0.95.1](../test-plans/2027-01-02-0.95.1.md) |  |
| 2027-01-02 | [0.95.0](../test-plans/2027-01-02-0.95.0.md) | Happy with it, good to merge. No details given |
| 2027-01-02 | [0.95.0, idea 2](../test-plans/2027-01-02-0.95.0-idea-2.md) | Chosen by Denis |
| 2027-01-02 | [0.95.0, idea 1](../test-plans/2027-01-02-0.95.0-idea-1.md) | Not chosen |
| 2027-01-02 | [0.94.1](../test-plans/2027-01-02-0.94.1.md) |  |
| 2027-01-02 | [0.94.0](../test-plans/2027-01-02-0.94.0.md) | Tried, and good to merge. No details given |
| 2027-01-02 | [0.93.1](../test-plans/2027-01-02-0.93.1.md) |  |
| 2027-01-02 | [0.93.0](../test-plans/2027-01-02-0.93.0.md) |  |
| 2027-01-01 | [0.92.3](../test-plans/2027-01-01-0.92.3.md) |  |
| 2027-01-01 | [0.92.2](../test-plans/2027-01-01-0.92.2.md) |  |
| 2027-01-01 | [0.92.1](../test-plans/2027-01-01-0.92.1.md) |  |
| 2027-01-01 | [0.92.0](../test-plans/2027-01-01-0.92.0.md) | Toilets are found with a real key. The choices broke into two lines, so they became symbols |
| 2027-01-01 | [0.91.2](../test-plans/2027-01-01-0.91.2.md) |  |
| 2027-01-01 | [0.91.1](../test-plans/2027-01-01-0.91.1.md) |  |
| 2027-01-01 | [0.91.0](../test-plans/2027-01-01-0.91.0.md) |  |
| 2027-01-01 | [0.90.0](../test-plans/2027-01-01-0.90.0.md) | "It went well" (Denis). Two problems in Ask, changed in 0.91.0 |
| 2027-01-01 | [0.89.3](../test-plans/2027-01-01-0.89.3.md) |  |
| 2027-01-01 | [0.89.2](../test-plans/2027-01-01-0.89.2.md) | Denis asked about the lines that lead back to the story. Changed in 0.90.0 |
| 2027-01-01 | [0.89.1](../test-plans/2027-01-01-0.89.1.md) |  |
| 2027-01-01 | [0.89.0](../test-plans/2027-01-01-0.89.0.md) |  |
| 2027-01-01 | [0.88.3](../test-plans/2027-01-01-0.88.3.md) |  |
| 2027-01-01 | [0.88.2](../test-plans/2027-01-01-0.88.2.md) |  |
| 2027-01-01 | [0.88.1](../test-plans/2027-01-01-0.88.1.md) |  |
| 2027-01-01 | [0.88.0](../test-plans/2027-01-01-0.88.0.md) |  |
| 2027-01-01 | [0.87.6](../test-plans/2027-01-01-0.87.6.md) |  |
| 2027-01-01 | [0.87.5](../test-plans/2027-01-01-0.87.5.md) |  |
| 2027-01-01 | [0.87.4](../test-plans/2027-01-01-0.87.4.md) |  |
| 2027-01-01 | [0.87.3](../test-plans/2027-01-01-0.87.3.md) |  |
| 2027-01-01 | [0.87.2](../test-plans/2027-01-01-0.87.2.md) |  |
| 2027-01-01 | [0.87.1](../test-plans/2027-01-01-0.87.1.md) |  |
| 2027-01-01 | [0.87.0](../test-plans/2027-01-01-0.87.0.md) |  |
| 2027-01-01 | [0.86.5](../test-plans/2027-01-01-0.86.5.md) |  |
| 2027-01-01 | [0.86.4](../test-plans/2027-01-01-0.86.4.md) |  |
| 2027-01-01 | [0.86.3](../test-plans/2027-01-01-0.86.3.md) |  |
| 2027-01-01 | [0.86.2](../test-plans/2027-01-01-0.86.2.md) |  |
| 2026-12-31 | [0.86.1](../test-plans/2026-12-31-0.86.1.md) |  |
| 2026-12-31 | [0.86.0](../test-plans/2026-12-31-0.86.0.md) |  |
| 2026-12-31 | [0.85.0](../test-plans/2026-12-31-0.85.0.md) |  |
| 2026-12-31 | [0.84.0](../test-plans/2026-12-31-0.84.0.md) |  |
| 2026-12-31 | [0.83.1](../test-plans/2026-12-31-0.83.1.md) |  |
| 2026-12-31 | [0.83.0](../test-plans/2026-12-31-0.83.0.md) |  |
| 2026-12-31 | [0.82.0](../test-plans/2026-12-31-0.82.0.md) |  |
| 2026-12-31 | [0.81.0](../test-plans/2026-12-31-0.81.0.md) |  |
| 2026-12-31 | [0.80.0](../test-plans/2026-12-31-0.80.0.md) |  |
| 2026-12-31 | [0.79.2](../test-plans/2026-12-31-0.79.2.md) |  |
| 2026-12-31 | [0.79.1](../test-plans/2026-12-31-0.79.1.md) |  |
| 2026-12-31 | [0.79.0](../test-plans/2026-12-31-0.79.0.md) |  |
| 2026-12-31 | [0.78.1](../test-plans/2026-12-31-0.78.1.md) |  |
| 2026-12-30 | [0.78.0](../test-plans/2026-12-30-0.78.0.md) | Denis found problems. Corrected in 0.78.1 |
| 2026-12-30 | [0.77.0](../test-plans/2026-12-30-0.77.0.md) |  |
| 2026-12-30 | [0.76.4](../test-plans/2026-12-30-0.76.4.md) |  |
| 2026-12-30 | [0.76.3](../test-plans/2026-12-30-0.76.3.md) |  |
| 2026-12-30 | [0.76.2](../test-plans/2026-12-30-0.76.2.md) |  |
| 2026-12-30 | [0.76.1](../test-plans/2026-12-30-0.76.1.md) |  |
| 2026-12-30 | [0.76.0](../test-plans/2026-12-30-0.76.0.md) |  |
| 2026-12-30 | [0.75.0](../test-plans/2026-12-30-0.75.0.md) |  |
| 2026-12-30 | [0.74.1](../test-plans/2026-12-30-0.74.1.md) |  |
| 2026-12-30 | [0.74.0](../test-plans/2026-12-30-0.74.0.md) |  |
| 2026-12-30 | [0.73.4](../test-plans/2026-12-30-0.73.4.md) |  |
| 2026-12-30 | [0.73.3](../test-plans/2026-12-30-0.73.3.md) |  |
| 2026-12-29 | [0.73.2](../test-plans/2026-12-29-0.73.2.md) |  |
| 2026-12-29 | [0.73.1](../test-plans/2026-12-29-0.73.1.md) |  |
| 2026-12-29 | [0.73.0](../test-plans/2026-12-29-0.73.0.md) |  |
| 2026-12-29 | [0.72.1](../test-plans/2026-12-29-0.72.1.md) |  |
| 2026-12-29 | [0.72.0](../test-plans/2026-12-29-0.72.0.md) |  |
| 2026-12-29 | [0.71.2](../test-plans/2026-12-29-0.71.2.md) |  |
| 2026-12-29 | [0.71.1](../test-plans/2026-12-29-0.71.1.md) | "Wikipedia can't be reached" on "Save an area", on a phone. Repaired in 0.71.2 |
| 2026-12-29 | [0.71.0](../test-plans/2026-12-29-0.71.0.md) |  |
| 2026-12-29 | [0.69.1](../test-plans/2026-12-29-0.69.1.md) |  |
| 2026-12-29 | [0.69.0](../test-plans/2026-12-29-0.69.0.md) |  |
| 2026-12-29 | [0.68.0](../test-plans/2026-12-29-0.68.0.md) |  |
| 2026-12-29 | [0.67.0](../test-plans/2026-12-29-0.67.0.md) |  |
| 2026-12-29 | [0.66.0](../test-plans/2026-12-29-0.66.0.md) |  |
| 2026-12-29 | [0.65.0](../test-plans/2026-12-29-0.65.0.md) |  |
| 2026-12-29 | [0.64.1](../test-plans/2026-12-29-0.64.1.md) |  |
| 2026-12-29 | [0.64.0](../test-plans/2026-12-29-0.64.0.md) |  |
| 2026-12-29 | [0.63.0](../test-plans/2026-12-29-0.63.0.md) |  |
| 2026-12-28 | [0.62.0](../test-plans/2026-12-28-0.62.0.md) |  |
| 2026-12-28 | [0.61.0](../test-plans/2026-12-28-0.61.0.md) |  |
| 2026-12-28 | [0.60.0](../test-plans/2026-12-28-0.60.0.md) |  |
| 2026-12-28 | [0.59.1](../test-plans/2026-12-28-0.59.1.md) |  |
| 2026-12-28 | [0.59.0](../test-plans/2026-12-28-0.59.0.md) |  |
| 2026-12-28 | [0.58.0](../test-plans/2026-12-28-0.58.0.md) |  |
| 2026-12-28 | [0.57.1](../test-plans/2026-12-28-0.57.1.md) |  |
| 2026-12-28 | [0.57.0](../test-plans/2026-12-28-0.57.0.md) | A key could not be pasted in the settings. Changed in 0.57.1 |
| 2026-12-28 | [0.56.0](../test-plans/2026-12-28-0.56.0.md) |  |
| 2026-12-28 | [0.55.0](../test-plans/2026-12-28-0.55.0.md) |  |
| 2026-12-28 | [0.54.0](../test-plans/2026-12-28-0.54.0.md) |  |
| 2026-12-28 | [0.53.1](../test-plans/2026-12-28-0.53.1.md) |  |
| 2026-12-28 | [0.53.0](../test-plans/2026-12-28-0.53.0.md) | The AI named a street far away for a photo. Changed in 0.53.1 |
| 2026-12-28 | [0.52.1](../test-plans/2026-12-28-0.52.1.md) |  |
| 2026-12-28 | [0.52.0](../test-plans/2026-12-28-0.52.0.md) |  |
| 2026-12-27 | [0.51.0](../test-plans/2026-12-27-0.51.0.md) |  |
| 2026-12-27 | [0.50.1](../test-plans/2026-12-27-0.50.1.md) |  |
| 2026-12-27 | [0.50.0](../test-plans/2026-12-27-0.50.0.md) |  |
| 2026-12-27 | [0.49.0](../test-plans/2026-12-27-0.49.0.md) |  |
| 2026-12-27 | [0.48.0](../test-plans/2026-12-27-0.48.0.md) |  |
| 2026-12-26 | [0.47.0](../test-plans/2026-12-26-0.47.0.md) |  |
| 2026-12-26 | [0.46.0](../test-plans/2026-12-26-0.46.0.md) |  |
| 2026-12-26 | [0.45.1](../test-plans/2026-12-26-0.45.1.md) |  |
| 2026-12-26 | [0.45.0](../test-plans/2026-12-26-0.45.0.md) |  |
| 2026-12-26 | [0.44.0](../test-plans/2026-12-26-0.44.0.md) |  |
| 2026-12-26 | [0.43.0](../test-plans/2026-12-26-0.43.0.md) |  |
| 2026-12-26 | [0.42.0](../test-plans/2026-12-26-0.42.0.md) |  |
| 2026-12-26 | [0.41.0](../test-plans/2026-12-26-0.41.0.md) |  |
| 2026-12-26 | [0.40.0](../test-plans/2026-12-26-0.40.0.md) | The map did not turn on Denis's phone. Changed in 0.41.0 |
| 2026-12-26 | [0.39.0](../test-plans/2026-12-26-0.39.0.md) |  |

</details>
