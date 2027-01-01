# WikAiWalk

Android walking tours from Wikipedia, retold by an AI for the user's profile. Read `docs/REQUIREMENTS.md` before changing behaviour, and `docs/ARCHITECTURE.md` before adding a library or a component.

## Rules

- The design is light and modern, as in `docs/mockup-2`. Colours, font and shapes come from `ui/Theme.kt`, buttons and pills from `ui/Controls.kt`. A new look needs a word from Denis: a mockup first, built after the OK. Use the skill `app-screens`.
- Think about what makes the user's life easier, in every change. Denis wants to hear good ideas: the skill `easier-for-users`.
- Fix bugs right away, without asking. Ask only when it is a choice about how the app should behave.
- Stable before more. Don't start an issue while a bug labelled `stability` is open, unless Denis says so.
- Work on one issue at a time. What Denis asks for comes first, then the open issues in the order of the skill `github-issues`. Use the skill `implement-issue`.
- All decisions that can run without Android belong in the `core` module, with unit tests.
- Every outside service (GPS, Wikipedia, AI, voice, clock) sits behind an interface and has a fake for tests.
- A new request is tried once with the real service. Tests with made-up answers don't show what it really sends: the skill `test-coverage`.
- No failure may stop a story without a message or crash the app. Each one has a defined fallback in `docs/ARCHITECTURE.md`.
- Never commit, log or show an API key. Tests use fakes, never a real key.
- Work goes to the branch `development` through pull requests, merged only when Denis, after trying the test app, has said that it is good. Only a guide in `docs/guides` may be corrected there directly. `main` holds released versions: merge `development` into it only when Denis releases one.
- Never rename or delete a file in `docs/guides`, or delete the branch `development`: installed apps open the guides there.
- This repository is public. No private details in files, commits or issues: the skill `privacy`. New pictures for the README are shown to Denis before they go online.
- No APK on GitHub. Denis gets each version in the chat as WikAiWalk-test, with a test plan, and the normal app once that version has been tested thoroughly: the skill `test-plans`.
- Every review and every test plan is kept in `docs/reviews` and `docs/test-plans`, and never deleted: the skill `keep-reviews`.
- App name: WikAiWalk, exactly like that. Texts in the app are in simple English.

## Skills

| When | Skill |
|---|---|
| Always | `token-budget`, `privacy`, `easier-for-users` |
| Working on an issue | `wish-to-version`, `implement-issue`, `github-issues`, `branches` |
| Code | `story-playback`, `tour-and-weather`, `photos-and-postcards`, `wikipedia-api`, `ai-stories`, `ask-questions`, `separate-profiles`, `backups-and-data`, `app-screens` |
| Checking | `android-build`, `android-review`, `test-coverage`, `duplicate-code`, `battery`, `emulator-testing`, `keep-reviews` |
| For Denis | `test-plans` |
| Texts | `docs-style`, `readme-pictures` |
