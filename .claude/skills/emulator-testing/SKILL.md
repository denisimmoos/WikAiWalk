---
name: emulator-testing
description: How to check WikAiWalk in three steps, with unit tests, an Android emulator and Denis's phone, and what each can show. Use after a change to libraries, shrink.pro, services, permissions or vibration, and before saying that something works.
---
# Unit tests, emulator, phone

Say for each change which of the three were done.

## 1. Unit tests, always

They run the real screens with fakes on simulated Android 12 and 17. See the skill `android-build`. They don't see what R8 removes, real sound, real GPS or real services.

## 2. Emulator

**On GitHub, by itself and in parallel** (`.github/workflows/emulators.yml`, Denis, 2 January 2027). It starts the small app, goes through the first start, opens the map, a place, Listen, the country, the settings, and taps at random:

| Pull request to | What runs |
|---|---|
| `development` | Android 12 and 17, one round each |
| `main`, before a release, or started by hand | All app tests and three rounds on each Android from 12 to 17, and an update from the version in `main` |

`.github/scripts/use-app.py` taps by the words on the screen. When a label in it changes in the app, change it there too. What passed for a commit isn't run again. A random round that fails once: look for the cause in its log, then repeat that round alone.

**In a cloud container**, for everything that this doesn't try:

Needed after a new library, a change to `app/shrink.pro`, and for services, notifications and vibration.

- The APK holds only the code for arm64 phones. For an x86_64 emulator, build once with `ndk.abiFilters += "x86_64"` and don't commit that.
- Without hardware support, as in a cloud container: `ANDROID_I_WANT_MY_TCG=yes emulator -avd <name> -no-window -no-audio -no-snapshot -accel off -gpu swiftshader_indirect`. An `aosp_atd` image with Android 13 starts in 2 to 6 minutes. Its screenshots are black, so read the screen with `adb shell uiautomator dump`.
- A `default` image with Android 13 takes about 11 minutes to start there, when nothing else runs. Start it first and work on something else meanwhile.
- For the map with names in a language, use a `default` image with `-gpu swangle_indirect`. There screenshots work, and `swiftshader_indirect` leaves out the names. Cut the connection with `adb shell "svc wifi disable; svc data disable"`.
- Install with `adb install -r -g`, set a position with `adb emu geo fix -1.9821 43.3172` (longitude first), and repeat it every few seconds.
- Look for `FATAL EXCEPTION` in `adb logcat`, and for `mlkit` to see that the readers are loaded.
- Screen off: `adb shell input keyevent KEYCODE_SLEEP`. Who vibrates: `adb shell dumpsys vibrator_manager`.
- An AOSP image has no voice and no Play services. Stop the emulator afterwards, and only the one you started.

In a cloud container, also:

- **Slow:** one emulator at a time, and nothing heavy beside it. If Android restarts itself after the start, set `setprop ro.hw_timeout_multiplier 20` as root right after boot. The notification shade can lag by a minute.
- **Leave system parts alone:** without `com.android.phone` it crashes in a loop, and without the sensor service the app hangs, waiting for the compass.
- **Internet:** `cmd wifi connect-network AndroidWifi open`, then `settings put global http_proxy 10.0.2.2:<port of HTTPS_PROXY>`. The certificate of the container's proxy goes into the system store of the emulator as root, from Android 14 also into the one of the conscrypt apex. Never into the app. With the option `-http-proxy`, 10.0.2.2 can't be reached: use `adb reverse` and 127.0.0.1.
- **Wikipedia:** only the hosts that the session allows answer, often just the Catalan one. Choose that language and a town there. When it answers 429, use a stand-in server with made-up places, and say so in the report.
- **Voice:** a `google_apis` image with Android 14 has a real one, but needs minutes for a sentence. For the check, raise the app's time limits or add a small made-up voice in a scratch copy, and never commit that.
- **Tapping:** `uiautomator` can cut off the lowest part of the screen. Tap those buttons by position.
- **Gallery:** a file removed with `rm` stays in it until `content call --uri content://media/ --method scan_file --arg <path>`. On Android 13 the emulator couldn't open photos from the picker.

## 3. Phone

Real walks, voices, keys, headphones, calls and battery. Denis does that with a plan, see `test-plans`. Say what stays unknown until then.
