# Stability, backups and the user's data

2026-12-28, version 0.56.0. Source: the issues 113 to 120, all closed.

This review was asked for by Denis. Each finding became an issue with its cause, a test and a suggested fix.

## Found

- Two damaged photos one after the other stopped a backup from bringing back the good ones. ([#113](https://github.com/denisimmoos/WikAiWalk/issues/113))
- A photo that couldn't go into the backup was not named, and it held up the others. ([#114](https://github.com/denisimmoos/WikAiWalk/issues/114))
- Two backups at the same time could lose photos. ([#115](https://github.com/denisimmoos/WikAiWalk/issues/115))
- Photos of old backups could be deleted while a cloud folder was still loading. ([#116](https://github.com/denisimmoos/WikAiWalk/issues/116))
- A full phone was not reported when nothing could be saved. ([#117](https://github.com/denisimmoos/WikAiWalk/issues/117))
- Settings, keys or places could be lost when a file could not be read once. ([#118](https://github.com/denisimmoos/WikAiWalk/issues/118))
- When the voice stopped in the middle of a story, nothing was said. ([#119](https://github.com/denisimmoos/WikAiWalk/issues/119))
- A story didn't go on after a question when another place had been tapped before. ([#120](https://github.com/denisimmoos/WikAiWalk/issues/120))

## Not tested

A real phone, a real cloud folder, and a real error of the phone's storage.
