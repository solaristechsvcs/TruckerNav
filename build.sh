#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK directory}"
tools="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
mkdir -p out/classes out/dex
"$tools/aapt2" link -I "$platform" -A assets --manifest AndroidManifest.xml -o out/base.apk
javac --release 8 -classpath "$platform" -d out/classes src/io/solaris/truckernav/*.java
jar cf out/classes.jar -C out/classes .
"$tools/d8" --min-api 26 --lib "$platform" --output out/dex out/classes.jar
cp out/base.apk out/unsigned.apk
zip -q -j out/unsigned.apk out/dex/classes.dex
"$tools/zipalign" -f 4 out/unsigned.apk out/aligned.apk
if [[ ! -f out/debug.keystore ]]; then
    keytool -genkeypair -keystore out/debug.keystore -storepass android -keypass android \
        -alias androiddebugkey -dname 'CN=TruckerNav Debug' -keyalg RSA -keysize 2048 -validity 10000
fi
"$tools/apksigner" sign --ks out/debug.keystore --ks-pass pass:android \
    --out out/TruckerNav-debug.apk out/aligned.apk
"$tools/apksigner" verify --verbose out/TruckerNav-debug.apk
