---
name: plain-ui
description: How to build WikAiWalk screens before the design stage, with plain standard components. Use when adding or changing a screen, dialog, message or setting.
---
# Plain screens

The functions come first. `docs/mockup` shows which functions, settings and texts a screen has. Its colours, pictures and layout wait for the design stage.

- Material 3 standard components with the default theme. No own colours, fonts, icons sets, shapes or animation.
- One screen shows one state object and sends events. No logic in the screen, so the design can later be replaced without touching functions.
- Every screen has a loading, empty and error state, in plain words that say what to do next.
- Warnings use one shared `Message` type with title, text and up to two actions. The friendly guide is added there later, in one place.
- Works with the largest font, with TalkBack and when the phone is turned.
- Texts live in `strings.xml`, in simple English.
- Each settings page has a reset. "Reset all" asks first and keeps profiles and keys.
