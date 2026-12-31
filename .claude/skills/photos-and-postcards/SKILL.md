---
name: photos-and-postcards
description: Denis's decisions about photos, their sounds, dates and names, about removing them, and about all postcards, with what other apps and Android do to them. Use for changes to the gallery, the camera button, sharing, sounds, videos or postcards.
---
# Photos and postcards

How it works is in `docs/ARCHITECTURE.md`, "How photos work" and "How sharing and backups work". The wishes are points 51 to 62, 68 and 70 of `docs/REQUIREMENTS.md`. Some of this is in versions after 0.79.1 that still wait for Denis, see `branches`.

## Decided by Denis

**Photos**
- They stay in the gallery of the phone, the app only links them. A tap on the camera button opens the camera, holding it opens the photos of the phone.
- Date: the one written in the photo, then the gallery's, then the file's. The user can change it, but only in the app. Without a date nothing is shown, never a wrong one.
- Weather: only for photos taken with the app. Those from the phone stay without.
- A photo without a name can be named with the pencil, also without internet. The app never changes a name by itself.

**Removing**
- The same question everywhere, for one and for several: "Only from WikAiWalk" is chosen first, "from the phone too" is the other choice.
- A photo stays when its place leaves "Heard". A sound can go alone, the photo stays.
- Android asks with a question of its own for photos that the app hasn't saved. Until the answer nothing leaves the list, and without a yes everything stays. Photos from a cloud can only leave the app.

**Sounds**
- They catch what is around, such as waves and birds, so no filter against noise. One for each photo, up to 5 minutes.
- The user ticks which sounds are shared.

**Postcards**
- All begin with the place and its country, then weekday, date, time and weather.
- A page shows each one before it is sent. Horizontal and vertical photos both work.
- The text with the links goes along only with a single picture. The link to the app is the README on `development`.
- Tour: way, places and distance, no steps and no times. No photos on the postcard of an automatic tour. No warning about where the way begins.
- A place as a talking postcard: picture on the left, map and links on the right. The voice and the words are those that the user has heard with the chosen profile, so nothing is paid again. The user has to listen first. A sound recorded with the photo is left out.
- While a postcard is made, only its own buttons stop it, and the screen stays on.

## What other apps and Android do

- Android advises against sending pictures and sounds together, so a photo with its sound becomes a video.
- Telegram is said to drop a text sent with several pictures, WhatsApp to repeat it below each. Not tried here.
- The photo picker can keep the position back, and writes zeros or nothing.
- Android may end the app while the camera is open. The place that the photo is for is saved before.

## Check

- The app never gives away the photo itself, only a new picture without the time and the position in it.
- If a video, a text or the weather fails, the picture still goes, and a message says so.
- Large pictures need memory: the app tests run with 1,536 MB. Look at each postcard as a picture, upright and wide, with a long name and in a language with long words.
- Only a phone shows chat apps, the microphone, real camera photos and Android's question before deleting.
