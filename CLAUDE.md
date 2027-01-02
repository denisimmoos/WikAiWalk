# WikAiWalk

Android walking tours from Wikipedia, retold by an AI for the user's profile. Read `docs/REQUIREMENTS.md` before changing behaviour, and `docs/ARCHITECTURE.md` before adding a library or a component.

## Rules

- The design is light and modern, as in `docs/mockup-2`. Colours, font and shapes come from `ui/Theme.kt`, buttons and pills from `ui/Controls.kt`. A new look needs a word from Denis: a mockup first, built after the OK. Use the skill `app-screens`.
- Think about what makes the user's life easier, in every change. Denis wants to hear good ideas: the skill `easier-for-users`.
- Fix bugs right away, without asking. Ask only when it is a choice about how the app should behave.
- Stable before more. Don't start an issue while a bug labelled `stability` is open, unless Denis says so.
- Work on one issue at a time, in the order of the skill `github-issues`. What Denis asks for comes first. Use the skill `wish-to-version`.
- All decisions that can run without Android belong in the `core` module, with unit tests.
- Stories, answers and pages come from the AI model that the user has chosen, small jobs from the cheapest of the same AI, and from the chosen one when that fails. Never change that on your own: the skill `chosen-ai-model`.
- Every outside service (GPS, Wikipedia, AI, voice, clock) sits behind an interface and has a fake for tests.
- A new request is tried once with the real service. Tests with made-up answers don't show what it really sends: the skill `test-coverage`.
- No failure may stop a story without a message or crash the app. Each one has a defined fallback in `docs/ARCHITECTURE.md`.
- Never commit, log or show an API key. Tests use fakes, never a real key.
- Work goes to the branch `development` through pull requests, merged only when the checks are green (none run for texts alone) and Denis, after trying the test app, has said that it is good. Only a guide in `docs/guides` may be corrected there directly. `main` holds released versions: merge `development` into it only when Denis releases one.
- Never rename or delete a file in `docs/guides`, or delete the branch `development`: installed apps open the guides there.
- This repository is public. No private details in files, commits or issues: the skill `privacy`. New pictures for the README are shown to Denis before they go online.
- No APK on GitHub. Denis gets each version in the chat, with a test plan: the skill `test-plans`.
- Every version has its `review-<version>.md`, `test-protocol-<version>.md` and `mockup-<version>.md` in `docs/reviews`, `docs/test-plans` and `docs/mockup-2`. None is ever deleted, and there is no index. Mockups always as pictures, never as a link to Claude: the skill `keep-reviews`.
- Facts in the code that can change, such as prices and emergency numbers, are checked again after 6 months. Before a release, and when work goes on after a break, run the command in the skill `fixed-facts`.
- App name: WikAiWalk, exactly like that. Texts in the app are in simple English.

## Few tokens

- Search for the name or the text first, then read the lines around it. Read a file once.
- Never read `build/`, `.gradle/`, `*.apk`, `countries.bin` or the saved answers in `testFixtures` as a whole. `strings.xml` has more than 1,000 lines: search in it.
- Read `docs/ARCHITECTURE.md` by its headings, only the section of the task.
- Gradle with `-q`, and only the first error of a failed run. Run the tests that you touched, then everything once before the pull request. A test that has failed is repeated alone.
- Don't run again what has passed and hasn't changed.
- Several small questions go into one command. Long ones run at the same time when they don't disturb each other.
- No loops that wait. GitHub reports by itself when the checks have ended.
- Answers begin with the result. No repetition of what was just shown.

## Skills

| When | Skill |
|---|---|
| Always | `privacy`, `easier-for-users` |
| Working on an issue | `wish-to-version`, `github-issues`, `branches` |
| Code | `story-playback`, `tour-and-weather`, `photos-and-postcards`, `wikipedia-api`, `ai-stories`, `chosen-ai-model`, `ask-questions`, `separate-profiles`, `backups-and-data`, `app-screens` |
| Checking | `android-build`, `android-review`, `test-coverage`, `duplicate-code`, `battery`, `emulator-testing`, `keep-reviews`, `fixed-facts` |
| For Denis | `test-plans` |
| Texts | `docs-style`, `readme-pictures` |
