#!/bin/sh
# needs: javac, dalvik-exchange (dx) or d8, aapt2, zip, zipalign, apksigner, android.jar
# usage: ANDROID_JAR=/path/to/android.jar ./build.sh
set -e
J=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
rm -rf build && mkdir -p build/cls build/stubcls
# stubs are only for compiling, they do not go into the APK
javac --release 8 -cp "$J" -d build/stubcls $(find stub -name '*.java')
javac -encoding utf-8 --release 8 -cp "$J:build/stubcls" -d build/cls $(find src -name '*.java')
if command -v d8 >/dev/null; then
  d8 --min-api 26 --lib "$J" --classpath build/stubcls --output build $(find build/cls -name '*.class')
else
  dalvik-exchange --dex --output=build/classes.dex build/cls
fi
aapt2 compile --dir res -o build/res.zip
aapt2 link -o build/u.apk -I "$J" --manifest AndroidManifest.xml -A assets build/res.zip
(cd build && zip -q u.apk classes.dex)
zipalign -f 4 build/u.apk build/a.apk
apksigner sign --ks k.jks --ks-pass pass:android --v4-signing-enabled false --out build/UnlockAnim.apk build/a.apk
echo "-> build/UnlockAnim.apk"
