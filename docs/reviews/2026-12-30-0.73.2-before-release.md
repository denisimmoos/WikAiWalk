# The whole app before a release

2026-12-30, version 0.73.2. Source: pull request [#149](https://github.com/denisimmoos/WikAiWalk/pull/149).

## Found and fixed

- Loading an area from a backup could write paid AI stories without showing the costs.
- New stories that the AI stopped halfway were all paid for again at the next try.
- With a weak signal, the list said "story is ready", but the tap ended with a failure or the plain article.
- A saved area with a broken description could neither be seen nor deleted.
- "The 10 places" was also said where there are fewer.
- TalkBack couldn't move the frame on "Save an area", and read every sheet at the lower edge as one single button.
- "The photos wait for Wi-Fi" was also said when Android had only stopped the job.
- A long name of a profile lay under the camera button.
- The back and home buttons of the phone were white on white while a sheet was open.

## Tested

Seven new or longer tests. The release build on emulators with Android 12, 13, 14, 15, 16 and 17, from the first start to the map, a place, the plain article, the lists and the settings: no crash. A backup with a photo, made on 12, came back on 12 and 13.

Without a test of their own: how TalkBack reads a sheet, the message about Wi-Fi and the colour of the phone's buttons.

## Not tested

Android 12L, a real phone, a real AI key, a voice, TalkBack.
