#!/bin/sh
# Compresses a built APK again, as small as possible, and signs it with the test key of this computer.
# What is inside stays the same, without the signature for Android 6 and older. Usage: tools/pack-apk.sh <built APK> <new APK>. Needs ANDROID_HOME.
set -eu
tools="$ANDROID_HOME/build-tools/36.0.0"
"$tools/zipalign" -f -z -P 16 4 "$1" "$2"
"$tools/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --v1-signing-enabled false --v4-signing-enabled false "$2"
"$tools/zipalign" -c -P 16 4 "$2"
"$tools/apksigner" verify --print-certs "$2"
