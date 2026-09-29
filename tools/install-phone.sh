#!/usr/bin/env bash
set -euo pipefail

FDROID_APK="app/build/outputs/apk/fdroid/debug/app-fdroid-arm64-v8a-debug.apk"
GPLAY_APK="app/build/outputs/apk/gplay/debug/app-gplay-arm64-v8a-debug.apk"

if [ -f "$FDROID_APK" ]; then
    APK="$FDROID_APK"
elif [ -f "$GPLAY_APK" ]; then
    APK="$GPLAY_APK"
else
    echo "Error: No debug APK found in app/build/outputs/apk/"
    exit 1
fi

echo "Waiting for connected device..."
adb wait-for-device

echo "Installing $APK to connected device..."
adb install -r "$APK"

echo "Launching ElementX-Beep..."
adb shell am start -n io.element.android.x.debug/io.element.android.x.MainActivity

echo "Done!"
