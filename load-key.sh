#!/bin/bash
# Puts an App Store Connect API key into the app's private storage on the phone.
# Usage: ./load-key.sh AuthKey_XXXX.p8 ISSUER_ID
set -euo pipefail
[ $# = 2 ] && [ -f "$1" ] || { echo "Usage: ./load-key.sh AuthKey_XXXX.p8 ISSUER_ID"; exit 1; }
ADB=~/Library/Android/sdk/platform-tools/adb; APP=io.github.iodiot.deskpanel
ID=$(basename "$1" .p8); ID=${ID#AuthKey_}
$ADB shell "run-as $APP sh -c 'umask 077; cat > files/key.p8'" < "$1"
printf '{"keyId":"%s","issuerId":"%s"}' "$ID" "$2" | $ADB shell "run-as $APP sh -c 'umask 077; cat > files/asc.json'"
$ADB shell am force-stop $APP
$ADB shell am start -n $APP/.MainActivity
echo "Key $ID is on the phone."
