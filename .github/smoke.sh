#!/bin/sh
# Pasang APK rilis (yang diacak) dan pastikan benar-benar terbuka tanpa keluar sendiri.
set -e
adb uninstall com.affm.clipflow >/dev/null 2>&1 || true
adb install ../rilis/ClipFlow.apk
adb logcat -c
adb shell am start -W -n com.affm.clipflow/.MainActivity
sleep 10
if ! adb shell pidof com.affm.clipflow; then
  adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -30 | while IFS= read -r line; do echo "::error::$line"; done
  exit 1
fi
adb exec-out screencap -p > ../rilis-buka.png
echo "::notice::APK rilis terbuka normal."
