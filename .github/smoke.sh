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

# Update satu ketuk: pasang versi "lama" (versionCode 1), tekan Perbarui, versinya harus naik.
published=$(curl -sf "https://ywntfkkkghdzkgzpswch.supabase.co/storage/v1/object/public/releases/latest.json?t=$(date +%s)" | jq .versionCode)
version() { adb shell dumpsys package com.affm.clipflow | grep -m1 -o 'versionCode=[0-9]*' | cut -d= -f2; }
adb uninstall com.affm.clipflow >/dev/null 2>&1 || true
adb install ../lama/ClipFlow-lama.apk
adb shell appops set com.affm.clipflow REQUEST_INSTALL_PACKAGES allow
adb logcat -c
adb shell am start -W -n com.affm.clipflow/.MainActivity
sleep 15
adb exec-out screencap -p > ../rilis-update.png
test "$(version)" = 1
# Cari tombol Perbarui di layar lalu ketuk.
point=""
for i in $(seq 1 10); do
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  point=$(adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -m1 'text="Perbarui"' | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*' | paste -sd' ' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}')
  [ -n "$point" ] && break
  sleep 3
done
test -n "$point"
adb shell input tap $point
for i in $(seq 1 30); do
  [ "$(version)" = "$published" ] && break
  sleep 4
done
if [ "$(version)" != "$published" ]; then
  adb logcat -d | grep -iE "PackageInstaller|clipflow|InstallReceiver" | tail -20 | while IFS= read -r line; do echo "::error::$line"; done
  exit 1
fi
echo "::notice::Update satu ketuk berhasil: 1 -> $published tanpa dialog."
