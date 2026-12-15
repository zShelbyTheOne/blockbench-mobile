#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="$PWD/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$PWD/android-sdk/build-tools/android-14"
ANDROID_JAR="$PWD/android-sdk/platforms/android-34/android.jar"
OUT="$PWD/build"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/res-compiled"

"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res-compiled/res.zip"
"$BT/aapt2" link \
  -o "$OUT/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  -A app/src/main/assets \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code 42 \
  --version-name 5.2.4 \
  "$OUT/res-compiled/res.zip"

javac -encoding UTF-8 -source 17 -target 17 -cp "$ANDROID_JAR" -d "$OUT/classes" \
  app/src/main/java/br/zshelby/blockbenchmobile/MainActivity.java
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

cd "$OUT/dex"
zip -q -r "$OUT/unsigned.apk" classes.dex
cd "$OLDPWD"

"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Blockbench Mobile,O=zShelbyTheONEz,C=BR" >/dev/null 2>&1
fi

"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out "$PWD/Blockbench-Mobile.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$PWD/Blockbench-Mobile.apk"
ls -lh "$PWD/Blockbench-Mobile.apk"
