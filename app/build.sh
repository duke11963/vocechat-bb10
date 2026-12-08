#!/bin/sh
# Build vocc-bb10.apk (API 18, pure Java, no AndroidX).
#
# Requirements:
#   - JDK 8+ (javac, jar, keytool, jarsigner)
#   - Android SDK: platforms/android-18 and build-tools (aapt, d8, zipalign)
#
# Output: app/build/vocc-bb10.apk
set -eu

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
PLATFORM="$SDK/platforms/android-18/android.jar"

if [ ! -f "$PLATFORM" ]; then
    echo "缺少 $PLATFORM" >&2
    echo "请安装 Android 4.3 (API 18) 平台，例如把 android-18_r03.zip 解压到" >&2
    echo "$SDK/platforms/android-18/" >&2
    exit 1
fi

BT=""
if [ -n "${BUILD_TOOLS:-}" ]; then
    BT="$SDK/build-tools/$BUILD_TOOLS"
else
    for d in "$SDK"/build-tools/*; do
        [ -x "$d/aapt" ] || continue
        BT="$d"
    done
fi
if [ -z "$BT" ] || [ ! -x "$BT/aapt" ]; then
    echo "找不到 Android build-tools（需要 aapt/d8/zipalign）" >&2
    exit 1
fi

OUT="$ROOT/build"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

echo "== 1/5 javac (API 18) =="
find "$ROOT/src" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -classpath "$PLATFORM" -d "$OUT/classes" @"$OUT/sources.txt"

echo "== 2/5 d8 =="
jar cf "$OUT/classes.jar" -C "$OUT/classes" .
"$BT/d8" --min-api 18 --lib "$PLATFORM" --output "$OUT/dex" "$OUT/classes.jar"
cp "$OUT/dex/classes.dex" "$OUT/classes.dex"

echo "== 3/5 aapt package =="
"$BT/aapt" package -f \
    -M "$ROOT/AndroidManifest.xml" \
    -S "$ROOT/res" \
    -A "$ROOT/assets" \
    -I "$PLATFORM" \
    -F "$OUT/vocc-unsigned.apk"
(cd "$OUT" && "$BT/aapt" add vocc-unsigned.apk classes.dex >/dev/null)

"$BT/zipalign" -f 4 "$OUT/vocc-unsigned.apk" "$OUT/vocc-aligned.apk"

echo "== 4/5 sign (v1 only, API 18 compatible) =="
KS="$ROOT/vocc.keystore"
if [ -z "${KS_PASS:-}" ]; then
    echo "KS_PASS is not set." >&2
    echo "Set KS_PASS to your keystore password; never commit it." >&2
    exit 1
fi
if [ ! -f "$KS" ]; then
    keytool -genkeypair -keystore "$KS" -alias vocc -keyalg RSA -keysize 2048 \
        -validity 10000 -storepass "$KS_PASS" -keypass "$KS_PASS" \
        -dname "CN=vocc, O=BB10, C=CN" >/dev/null 2>&1
    echo "generated $KS (keep it private; password from KS_PASS)"
fi

# Do NOT use jarsigner here: its v1 signature includes signed attributes,
# which Android 4.3 and older cannot verify. apksigner omits them for
# --min-sdk-version 18.
"$BT/apksigner" sign \
    --ks "$KS" --ks-pass "pass:$KS_PASS" \
    --ks-key-alias vocc --key-pass "pass:$KS_PASS" \
    --min-sdk-version 18 \
    --v1-signing-enabled true \
    --v2-signing-enabled false \
    --v3-signing-enabled false \
    --out "$OUT/vocc-bb10.apk" "$OUT/vocc-aligned.apk"

echo "== 5/5 verify =="
"$BT/apksigner" verify --min-sdk-version 18 "$OUT/vocc-bb10.apk" >/dev/null
"$BT/aapt" dump badging "$OUT/vocc-bb10.apk" | grep -E \
    "^(package|sdkVersion|targetSdkVersion|application-label|launchable-activity)" | head -8

echo ""
echo "built: $OUT/vocc-bb10.apk"
ls -lh "$OUT/vocc-bb10.apk"
