---
name: app-screens
description: How to build WikAiWalk screens in the look of the app. Use when adding or changing a screen, dialog, message or setting.
---
# Screens

`docs/mockup-2` shows the look: light, modern, few lines, round shapes.

- Colours, shapes and font only from `ui/Theme.kt`. Red belongs to the global settings, blue to the profiles, green to one profile, yellow to the starred places. Yellow is also for the one thing to do next, such as "Listen".
- Take the parts that exist: `RoundButton`, `Pill`, `BigButton` and `SmallText` from `ui/Controls.kt`, `SubScreen`, `TopicCard`, `SettingRow` and `NamedField` from `settings/SettingParts.kt`.
- A list that is longer than the screen gets a search, `SearchList` from `settings/ListSearch.kt`.
- One screen shows one state object and sends events. No logic in the screen.
- Every screen has a loading, empty and error state, in plain words that say what to do next.
- Warnings use one shared `Message` with title, text and up to two actions. The friendly guide belongs to it. A question before something is lost uses `Confirmation`.
- Works with the largest font, with TalkBack and when the phone is turned. Every icon without a word needs a description.
- Texts live in `strings.xml`, in simple English.
- A new global setting is a row in one of the topics and shows its value there. "Reset all" asks first and keeps profiles and keys.
