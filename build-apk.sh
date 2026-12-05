#!/usr/bin/env bash
# ============================================================
# بناء APK موقّع يدوياً بدون Gradle/AGP — مناسب لـ Termux على Android (aarch64)
# المتطلبات (Termux): pkg install aapt2 android-tools apksigner d8 openjdk-17
# ووجود ملف android.jar لمنصة أندرويد 34 عبر متغير ANDROID_JAR أو .android-sdk/platforms/android-34/android.jar
# ============================================================
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
ANDROID_JAR="${ANDROID_JAR:-$PROJ/.android-sdk/platforms/android-34/android.jar}"
BUILD="$PROJ/.tmp/apk-build"
OUT="${1:-$PROJ/.tmp/m3uchecker.apk}"
KEYSTORE="$PROJ/.tmp/debug.keystore"

# اجعل OUT مطلقاً (لأن الحزم يجري داخل مجلد بناء مختلف)
OUT_DIR="$(dirname "$OUT")"
mkdir -p "$OUT_DIR"
OUT="$(cd "$OUT_DIR" && pwd)/$(basename "$OUT")"

MIN_SDK=24
TARGET_SDK=34

if [[ ! -f "$ANDROID_JAR" ]]; then
  echo "ERROR: android.jar غير موجود: $ANDROID_JAR" >&2
  echo "حمّل منصة أندرويد 34 واضبط ANDROID_JAR" >&2
  exit 1
fi

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes"

echo "== aapt2 compile resources =="
aapt2 compile --dir "$PROJ/app/src/main/res" -o "$BUILD/res.zip"

echo "== aapt2 link =="
# aapt2 مستقل يتطلب خاصية package في المنيفست؛ نضيفها في نسخة مؤقتة (لا نعدّل الملف الأصلي)
MANIFEST="$BUILD/AndroidManifest.xml"
sed 's#<manifest xmlns:android#<manifest package="com.kadri.m3uchecker" xmlns:android#' \
  "$PROJ/app/src/main/AndroidManifest.xml" > "$MANIFEST"

aapt2 link \
  -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$MANIFEST" \
  "$BUILD/res.zip" \
  --java "$BUILD/gen" \
  --min-sdk-version "$MIN_SDK" \
  --target-sdk-version "$TARGET_SDK" \
  --version-code 1 \
  --version-name 1.0

echo "== javac =="
mapfile -t SRC < <(find "$PROJ/app/src/main/java" "$BUILD/gen" -name '*.java')
javac -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d "$BUILD/classes" "${SRC[@]}"

echo "== d8 (dex) =="
mapfile -t CLASSES < <(find "$BUILD/classes" -name '*.class')
d8 --release --lib "$ANDROID_JAR" --output "$BUILD" "${CLASSES[@]}"

echo "== package =="
cp "$BUILD/base.apk" "$OUT"
( cd "$BUILD" && zip -q -j "$OUT" classes.dex )

echo "== sign =="
if [[ ! -f "$KEYSTORE" ]]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=M3UChecker,C=US" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey "$OUT"

echo "== verify =="
apksigner verify --print-certs "$OUT" >/dev/null && echo "APK موقّع وصحيح"
echo "OK: $OUT"
