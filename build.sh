#!/usr/bin/env bash
# NOTE (public repo copy): keystore password removed. Export KS_PASS before running.
# signing.keystore is NOT in this repo. Official releases are signed with the
# owner's original key (not published); a self-built APK with a new key will
# NOT upgrade over the official install (signature mismatch) - uninstall first.
: "${KS_PASS:?export KS_PASS=<keystore password> first}"
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="$PWD/tools/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$PWD/tools/sdk"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT="$PWD/build"
rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen"

# 1. resources + manifest -> APK skeleton (also generates R.java, unused)
"$BT/aapt2" compile --dir res -o "$OUT/res.zip" 2>/dev/null || true
if [ -f "$OUT/res.zip" ]; then RES_ARG="$OUT/res.zip"; else RES_ARG=""; fi
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 29 --target-sdk-version 34 \
  --version-code 29 --version-name 3.8 \
  --java "$OUT/gen" \
  $RES_ARG

# 2. compile Java against android.jar
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"
test -f "$OUT/classes/com/shuaige/floating/MainActivity.class"

# 3. dex
"$BT/d8" --min-api 29 --lib "$ANDROID_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

# 4. add dex, align, sign (debug-style self-signed key kept locally)
cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex && cd "$OLDPWD"
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ ! -f signing.keystore ]; then
  keytool -genkeypair -keystore signing.keystore -alias shuaige \
    -keyalg RSA -keysize 2048 -validity 3650 \
    -storepass $KS_PASS -keypass $KS_PASS \
    -dname "CN=Shuaige Floating Assistant, O=Local, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks signing.keystore \
  --ks-pass pass:$KS_PASS --key-pass pass:$KS_PASS \
  --out "$OUT/shuaige-floating-assistant-v3.8.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/shuaige-floating-assistant-v3.8.apk"
echo "APK: $OUT/shuaige-floating-assistant-v3.8.apk"
