#!/bin/bash
# Builds the APK and, with "install", puts it on the connected phone.
set -euo pipefail
cd "$(dirname "$0")"
SDK=~/Library/Android/sdk; T=$SDK/build-tools/36.0.0; JAR=$SDK/platforms/android-36/android.jar
export JAVA_HOME=$(/usr/libexec/java_home -v 21); export PATH=$JAVA_HOME/bin:$PATH
rm -rf build; mkdir -p build/classes
[ -f panel.keystore ] || keytool -genkeypair -keystore panel.keystore -storepass android -keypass android -alias panel -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Desk Panel" 2>/dev/null
# The page's scripts share one set of names: a clash between them only shows when they are read as one.
if command -v node >/dev/null; then
  sed -n '/^<script>/,/^<\/script>/p' assets/index.html | sed 's/^<script>//; s/<\/script>.*//' | cat - assets/*.js > build/all.js
  node --check build/all.js
fi
$T/aapt2 compile --dir res -o build/res.zip
$T/aapt2 link -I $JAR --manifest AndroidManifest.xml -A assets --min-sdk-version 30 --target-sdk-version 34 --version-code 1 --version-name 1.0 -o build/raw.apk build/res.zip
javac --release 17 -cp $JAR -d build/classes src/io/github/iodiot/deskpanel/*.java
$T/d8 --min-api 30 --lib $JAR --output build $(find build/classes -name '*.class')
(cd build && zip -qj raw.apk classes.dex)
$T/zipalign -f 4 build/raw.apk build/aligned.apk
$T/apksigner sign --ks panel.keystore --ks-pass pass:android --out build/desk-panel.apk build/aligned.apk
echo "Built build/desk-panel.apk"
if [ "${1:-}" = install ]; then
  $SDK/platform-tools/adb install -r build/desk-panel.apk
  # An update wipes the app's alarms. Seen by the screen, the panel starts afresh: it finds nobody home and plans to look again.
  $SDK/platform-tools/adb shell input keyevent KEYCODE_WAKEUP
  $SDK/platform-tools/adb shell am start -n io.github.iodiot.deskpanel/.MainActivity
fi
