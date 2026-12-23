# Requirements

## Decided by Denis

1. **Android app** called WikAiWalk. Android only, no iPhone version.
2. **Spots from GPS.** The app uses the GPS position and the Wikipedia API to find articles about places nearby.
3. **Popular spots pop up.** An algorithm picks spots of interest by how many times the Wikipedia article was visited.
4. **Tour.** It starts when the user starts it, mentions spots of interest while the user walks, and ends when the user stops it.
5. **Profiles.** Several profiles, each described in the user's own words, for example "surfer dude" or "very interested in history". The user chooses one.
6. **Language.** Each profile names its language, and the AI writes in it. Any language is possible.
7. **AI story and voice.** The article goes to an AI, which rewrites it for the profile. A voice reads it aloud.
8. **Map.** OpenStreetMap with the user's position and the spots. Tapping a spot opens it.
9. **Follow-up questions.** Below the map, by record button or keyboard.
10. **Image and symbol.** Every announced spot always shows an image, so the user recognises it, and a symbol on the map.
11. **Global settings** for AI keys, voice and more. They apply to every profile unless the profile overrides them.
12. **Global AI prompt**, editable. The profile's words are added to it.
13. **Formula** for what counts as an interesting spot, adjustable. Start values: a score from 0 to 100, announced from 50, with the weights visits 5, fits my profile 3, close to me 2 and detailed article 1. Extra rules in the user's own words are our proposal.
14. **Wiki GPS API address** is configurable, with a default.
15. **Reset buttons** bring settings back to their defaults.
16. **Opening screen** with logo and slogan, fading into the main screen. The **friendly guide** appears for warnings and important messages.
17. **AI services.** Claude first. Later also Gemini, ChatGPT and an own AI, for which the user enters address, key and model.
18. **Voice.** The first version uses the voice of the phone.
19. **Functions first.** The first version is conceptual: the functions work and are rock stable. The design follows later.

Points 10 (image) and 19 belong to the first version. The look of point 16 belongs to the design stage; the warnings themselves come earlier, as plain dialogs.

## Proposed by Claude, not confirmed point by point

- Tours go on with the screen off, and headphone buttons work.
- No spot is repeated, with 1 minute of quiet between stories.
- Every story links its Wikipedia article. The AI uses only facts from the article and says so when it does not know.
- When the AI fails, the app reads the plain article, or stays silent if the user prefers.
- Settings for story length, speaking speed, announcement distance, monthly AI limit and mobile data.

## Still open

The contact for Wikipedia. Denis chose the address of the repository, but it is private, so Wikipedia cannot open it. See the issue "Decisions needed from Denis".
