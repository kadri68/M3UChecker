#!/usr/bin/env bash
# ============================================================
# التقاط لقطات شاشة حقيقية لتطبيق M3UChecker من جهاز Android متصل (adb)
# المتطلبات: جهاز Android حقيقي أو محاكي، مفعّل USB debugging، وadb متصل (adb devices يظهر جهازاً)
# ============================================================
set -euo pipefail

PROJ="$(cd "$(dirname "$0")/.." && pwd)"
PKG="com.kadri.m3uchecker"
APK="${APK:-$PROJ/dist/M3UChecker-trial.apk}"
OUT="$PROJ/screenshots"
SHOT_NAME="${1:-m3uchecker_screenshot}"

if ! adb get-state >/dev/null 2>&1; then
  echo "ERROR: لا يوجد جهاز/محاكي متصل. شغّل: adb devices" >&2
  exit 1
fi

echo "== install =="
adb install -r "$APK"

echo "== launch =="
adb shell am start -n "$PKG/.MainActivity"

echo "شغّل التطبيق وحمّل قائمة M3U وانتظر اكتمال الفحص، ثم اضغط Enter لالتقاط الصورة..."
read -r _ || true

mkdir -p "$OUT"
REMOTE="/sdcard/${SHOT_NAME}.png"
adb shell screencap -p "$REMOTE"
adb pull "$REMOTE" "$OUT/${SHOT_NAME}.png"
adb shell rm -f "$REMOTE"

echo "OK: $OUT/${SHOT_NAME}.png"
