---
name: readme-pictures
description: How to make the pictures of WikAiWalk in the README, with example data and without a phone. Use for new or changed pictures in docs/screenshots.
---
# Pictures for the README

The test `ReadmePictures` opens the real app with example places and draws its screens. It needs no emulator.

The map comes from `app/src/test/readme-map.js`, which draws the app's own style with MapLibre GL JS in Playwright's Chromium. It needs Node, and `NODE_PATH` has to lead to `playwright` and `maplibre-gl` (`npm install maplibre-gl` in a folder outside the repository).

```
./gradlew :app:testDebugUnitTest --tests '*ReadmePictures*' -PreadmePictures=docs/screenshots
```

Without `-PreadmePictures` it does nothing, so the checks on GitHub don't make pictures.

## Rules

- **Denis sees every new picture before it goes online.**
- The places are in San Sebastián, the pictures of them are drawn. No photo, because each has its own licence.
- The names of the map's sources stand below the first picture, because the app folds them away after five seconds.
- Never a real position, a real key or a screenshot from someone's phone.
- English, usual font size, 390 x 844 dp, JPEG. One idea for each picture, two pictures side by side at most.
- What a story says in a picture must be true.
- The picture shows every button that the user has on the phone. Some need a key or a camera, so give the drawn app both. The photo button was missing once.
- Look at each picture after making it. When a screen has changed, make its picture again in the same pull request.
- GitHub and the browser keep old pictures for a while. A link with the commit in it shows the new ones.
