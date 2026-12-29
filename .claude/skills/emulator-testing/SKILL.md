---
name: emulator-testing
description: How to check WikAiWalk in three steps, with unit tests, an Android emulator and Denis's phone, and what each can show. Use after a change to libraries, shrink.pro, services, permissions or vibration, and before saying that something works.
---
# Unit tests, emulator, phone

Say for each change which of the three were done.

## 1. Unit tests, always

They run the real screens with fakes on simulated Android 12 and 17. See the skill `android-build`. They don't see what R8 removes, real sound, real GPS or real services.

## 2. Emulator

Needed after a new library, a change to `app/shrink.pro`, and for services, notifications and vibration.

- The APK holds only the code for arm64 phones. For an x86_64 emulator, build once with `ndk.abiFilters += "x86_64"` and don't commit that.
- Without hardware support, as in a cloud container: `ANDROID_I_WANT_MY_TCG=yes emulator -avd <name> -no-window -no-audio -no-snapshot -accel off -gpu swiftshader_indirect`. An `aosp_atd` image with Android 13 starts in 2 to 6 minutes. Its screenshots are black, so read the screen with `adb shell uiautomator dump`.
- A `default` image with Android 13 takes about 11 minutes to start there, when nothing else runs. Start it first and work on something else meanwhile.
- For the map with names in a language, use a `default` image with `-gpu swangle_indirect`. There screenshots work, and `swiftshader_indirect` leaves out the names. Cut the connection with `adb shell "svc wifi disable; svc data disable"`.
- Install with `adb install -r -g`, set a position with `adb emu geo fix -1.9821 43.3172` (longitude first), and repeat it every few seconds.
- Look for `FATAL EXCEPTION` in `adb logcat`, and for `mlkit` to see that the readers are loaded.
- Screen off: `adb shell input keyevent KEYCODE_SLEEP`. Who vibrates: `adb shell dumpsys vibrator_manager`.
- An AOSP image has no voice and no Play services. Stop the emulator afterwards, and only the one you started.

## 3. Phone

Real walks, voices, keys, headphones, calls and battery. Denis does that with a plan, see `test-plans` and `field-test`. Say what stays unknown until then.
