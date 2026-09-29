#!/usr/bin/env bash
set -euo pipefail

APK="app/build/outputs/apk/gplay/debug/app-gplay-arm64-v8a-debug.apk"

if [ ! -f "$APK" ]; then
    echo "Error: APK not found at $APK"
    exit 1
fi

echo "Waiting for connected device..."
adb wait-for-device

echo "Installing $APK to connected device..."
adb install -r "$APK"

echo "Launching ElementX-Beep..."
adb shell am start -n io.element.android.x.debug/io.element.android.x.MainActivity

echo "Done!"
