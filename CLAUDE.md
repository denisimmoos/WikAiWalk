# WikAiWalk

Android walking tours from Wikipedia, retold by an AI for the user's profile. Read `docs/REQUIREMENTS.md` before changing behaviour, and `docs/ARCHITECTURE.md` before adding a library or a component.

## Rules

- The design is light and modern, as in `docs/mockup-2`. Colours, font and shapes come from `ui/Theme.kt`, buttons and pills from `ui/Controls.kt`. A new look needs a word from Denis. Use the skill `app-screens`.
- Stable before more. Don't start an issue while a bug labelled `stability` is open, unless Denis says so.
- Work on one issue at a time, in the order of `docs/PLAN.md`. Use the skill `implement-issue`.
- All decisions that can run without Android belong in the `core` module, with unit tests.
- Every outside service (GPS, Wikipedia, AI, voice, clock) sits behind an interface and has a fake for tests.
- No failure may stop a story without a message or crash the app. Each one has a defined fallback in `docs/ARCHITECTURE.md`.
- Never commit, log or show an API key. Tests use fakes, never a real key.
- Work goes to the branch `development` through pull requests. Only a guide in `docs/guides` may be corrected there directly. `main` holds released versions: merge `development` into it only when Denis releases one.
- Never rename or delete a file in `docs/guides`, or delete the branch `development`: installed apps open the guides there.
- This repository is public. No private details in files, commits or issues.
- App name: WikAiWalk, exactly like that. Texts in the app are in simple English.
