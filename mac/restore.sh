#!/bin/bash
# Puts the statistics kept on this Mac back on the phone, for a new phone or a fresh install. Days that are already there stay.
set -euo pipefail
ADB=~/Library/Android/sdk/platform-tools/adb; APP=io.github.iodiot.deskpanel; FROM=~/Library/Application\ Support/DeskPanel/stats
$ADB shell am force-stop $APP </dev/null; $ADB shell "run-as $APP mkdir -p files/stats" </dev/null
HAVE=$($ADB shell "run-as $APP ls files/stats" </dev/null); N=0
for f in "$FROM"/*; do
  name=$(basename "$f"); case "$HAVE" in *"$name"*) continue;; esac
  $ADB shell "run-as $APP sh -c 'cat > files/stats/$name'" < "$f"; N=$((N + 1))
done
$ADB shell am start -n $APP/.MainActivity </dev/null >/dev/null; echo "$N days of files restored"
