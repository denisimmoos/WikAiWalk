---
name: app-screens
description: How to build WikAiWalk screens in the look of the app. Use when adding or changing a screen, dialog, message or setting.
---
# Screens

`docs/mockup-2` shows the look: light, modern, few lines, round shapes.

## Mockup first

- Something new that Denis can see is drawn before it is built, as a picture that opens on a phone, in the look of the app and with its real words.
- Name what you have decided yourself. Ask what is open in plain words, with an example of what the user would see.
- Build it only after the OK.
- Every mockup goes into the repository as a picture, never as a link to Claude: the skill `keep-reviews`.

## Gestures

- A tap does the usual thing at once, holding offers more. The photo button opens the camera, holding it opens the photos of the phone.
- Several things are removed by holding one, choosing more or "Select all", and then removing them. No "Clear all" button. "Undo" stays for a few seconds.
- A gesture that nobody can see gets one line of text where it works, such as "Hold a place to remove it".
- Removing one thing never takes another along. Photos and stars stay when a place leaves Heard.

## Building

- Colours, shapes and font only from `ui/Theme.kt`. Red belongs to the global settings, green to the profiles, blue to the two feet and the sights, yellow to the starred places. Yellow is also for the one thing to do next, such as "Listen".
- Take the parts that exist: `RoundButton`, `Pill`, `BigButton` and `SmallText` from `ui/Controls.kt`, `SubScreen`, `TopicCard`, `SettingRow` and `NamedField` from `settings/SettingParts.kt`.
- A list that is longer than the screen gets a search, `SearchList` from `settings/ListSearch.kt`.
- One screen shows one state object and sends events. No logic in the screen.
- Every screen has a loading, empty and error state, in plain words that say what to do next.
- Warnings use one shared `Message` with title, text and up to two actions. The friendly guide belongs to it. A question before something is lost uses `Confirmation`.
- Works with the largest font, with TalkBack and when the phone is turned. Every icon without a word needs a description.
- What is open stays open when the phone is turned. Another layout may forget it.
- Texts live in `strings.xml`, in simple English.
- A new global setting is a row in one of the topics and shows its value there. "Reset all" asks first and keeps profiles and keys.

## Nothing comes and goes

A button that can't be used for a moment turns grey and stays where it is. Hiding it makes the others move below the finger, and Denis took the missing feet for an error. A short message never lies on an "Undo".
