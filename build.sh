#!/bin/bash
# Builds hibi.apk. Needs a JDK and the Android SDK (platform android-29, build-tools 28.0.3). No Gradle.
set -e
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-~/Library/Android/sdk}; BT=$SDK/build-tools/28.0.3; JAR=$SDK/platforms/android-29/android.jar
rm -rf out/classes out/dex out/*.apk && mkdir -p out/classes out/dex
$BT/aapt package -f -M AndroidManifest.xml -S res -I $JAR -F out/base.apk
javac --release 8 -Xlint:-options -encoding utf-8 -cp $JAR -d out/classes src/com/hibi/*.java
$BT/dx --dex --min-sdk-version=26 --output=out/dex/classes.dex out/classes
cp out/base.apk out/unsigned.apk
(cd out/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f 4 out/unsigned.apk out/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias key -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=hibi" >/dev/null 2>&1
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --out hibi.apk out/aligned.apk
$BT/apksigner verify hibi.apk && ls -l hibi.apk
