#!/usr/bin/env bash
set -euo pipefail

NO_BUILD=false
for arg in "$@"; do
    if [ "$arg" == "--no-build" ]; then
        NO_BUILD=true
    fi
done

if [ "$NO_BUILD" = false ]; then
    echo "Compiling latest Release APK (assembleFdroidRelease)..."
    ./gradlew assembleFdroidRelease
fi

APK="app/build/outputs/apk/fdroid/release/app-fdroid-arm64-v8a-release.apk"
PKG="io.element.android.x"


if [ ! -f "$APK" ]; then
    echo "Error: APK not found at $APK"
    exit 1
fi

echo "Waiting for connected device..."
adb wait-for-device

echo "Installing $APK to connected device..."
adb install -r "$APK"

echo "Granting READ_CONTACTS permission..."
adb shell pm grant "$PKG" android.permission.READ_CONTACTS || true

echo "Launching ElementX-Beep ($PKG)..."
adb shell am start -n "$PKG/io.element.android.x.MainActivity"

echo "Done!"

