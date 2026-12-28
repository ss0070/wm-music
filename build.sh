#!/usr/bin/env bash
set -euo pipefail

TOOLS="${TOOLS:-$HOME/.cache/qoder-android-tools}"
AAPT2="${AAPT2:-$TOOLS/aapt2}"
ANDROID_JAR="${ANDROID_JAR:-$TOOLS/platform23/android-6.0/android.jar}"
R8_JAR="${R8_JAR:-$TOOLS/r8.jar}"
KEYSTORE="${KEYSTORE:-$PWD/poc.keystore}"
KS_ALIAS="${KS_ALIAS:-poc}"
KS_PASS="${KS_PASS:-android}"

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

rm -rf build
mkdir -p build/classes build/dex build/res

"$AAPT2" compile --dir res -o build/res/resources.zip

javac --release 8 \
    -classpath "$ANDROID_JAR" \
    -d build/classes \
    $(find src -name '*.java')

java -cp "$R8_JAR" com.android.tools.r8.D8 \
    --lib "$ANDROID_JAR" \
    --min-api 23 \
    --output build/dex \
    $(find build/classes -name '*.class')

"$AAPT2" link \
    -o build/app-unsigned.apk \
    -I "$ANDROID_JAR" \
    --manifest AndroidManifest.xml \
    -A assets \
    build/res/resources.zip

(cd build/dex && zip -q -j "$ROOT/build/app-unsigned.apk" classes.dex)

if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair \
        -keystore "$KEYSTORE" \
        -alias "$KS_ALIAS" \
        -storepass "$KS_PASS" \
        -keypass "$KS_PASS" \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -dname "CN=BtAutoSwitch"
fi

jarsigner -keystore "$KEYSTORE" \
    -storepass "$KS_PASS" \
    -keypass "$KS_PASS" \
    -sigalg SHA256withRSA \
    -digestalg SHA-256 \
    build/app-unsigned.apk "$KS_ALIAS"

cp build/app-unsigned.apk BtAutoSwitch.apk
jarsigner -verify BtAutoSwitch.apk
ls -l BtAutoSwitch.apk
