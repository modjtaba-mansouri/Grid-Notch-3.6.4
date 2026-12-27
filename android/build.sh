#!/bin/sh
# Builds GridNotch.apk with the Ubuntu packages: aapt apksigner zipalign dalvik-exchange
# android-sdk-platform-23 default-jdk-headless
set -e
cd "$(dirname "$0")"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out && mkdir -p out/classes out/gen
aapt package -f -m -J out/gen -M AndroidManifest.xml -S res -A assets -I $JAR -F out/unaligned.apk
javac -nowarn -encoding utf-8 -source 8 -target 8 -bootclasspath $JAR -d out/classes $(find src out/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
(cd out && aapt add unaligned.apk classes.dex >/dev/null)
zipalign -f 4 out/unaligned.apk out/aligned.apk
# The same key must sign every version, or Android refuses to update the installed app.
[ -f gridnotch.keystore ] || keytool -genkeypair -keystore gridnotch.keystore -storepass gridnotch -keypass gridnotch -alias gridnotch -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Grid Notch"
apksigner sign --ks gridnotch.keystore --ks-pass pass:gridnotch --min-sdk-version 26 --out out/GridNotch.apk out/aligned.apk
apksigner verify out/GridNotch.apk
ls -l out/GridNotch.apk
