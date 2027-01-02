# Mockup 0.36.1

How the app looks, chosen by Denis on 25 December 2026: light and modern. Places and texts are examples for San Sebastián. The map is a sketch; the app shows OpenStreetMap. 0.36.1 is the oldest version in the history of this repository.

| | | |
|---|---|---|
| ![](screens/01-app.png) Opening screen | ![](screens/02-places.png) Places around you | ![](screens/03-place.png) A place |
| ![](screens/04-listening.png) A story is told | ![](screens/05-ask.png) A question | ![](screens/06-guide.png) A place without an article |
| ![](screens/07-settings.png) Global settings | ![](screens/08-profiles.png) Profiles | ![](screens/09-profile.png) Current profile |
| ![](screens/20-translated.png) The text in the user's language | ![](screens/21-original.png) The original | ![](screens/22-waiting.png) While it translates |
| ![](screens/10-answer.png) The answer | ![](screens/11-reset.png) The guide asks first | ![](screens/12-look.png) Looking around on the map |

## The text in another language

![](screens/214-translation.jpg)

A German profile, and the original.

## In the code

The colours are in `ui/Theme.kt`, the icons in `res/drawable`.

## Added in the app

- A round button above them, which changes what is at the top of the map: the way the user walks, or north
- Buttons to zoom, for everyone who can't move two fingers on the map
- The name of the current profile at the lower edge of the map
- A line with pause and stop while a story goes on and another place is open
- Repeat, stop and speed below the story
- The panel stands next to the map when the phone is turned
- Bigger pictures than in the mockup, as Denis wished. A tap shows the whole picture, inside the lower half
- The yellow star button in place of the green one, and "Edit" below a round green button in the list of profiles. They are not in the pictures here
