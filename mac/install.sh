#!/bin/bash
# Starts the Claude Code helper at login. "./install.sh remove" takes it away.
set -euo pipefail
cd "$(dirname "$0")"
ID=io.github.iodiot.deskpanel.sessions; PLIST=~/Library/LaunchAgents/$ID.plist
# Outside ~/Desktop, which macOS closes to background programs.
HOME_DIR=~/Library/Application\ Support/DeskPanel
launchctl bootout gui/$(id -u)/$ID 2>/dev/null || true
if [ "${1:-}" = remove ]; then rm -f "$PLIST" "$HOME_DIR/sessions.py" "$HOME_DIR/token" "$HOME_DIR"/pauses*.json; rmdir "$HOME_DIR" 2>/dev/null || true; echo "Removed"; exit; fi
mkdir -p "$HOME_DIR" ~/Library/LaunchAgents
cp sessions.py "$HOME_DIR/"; install -m 600 token "$HOME_DIR/token"
cat > "$PLIST" <<P
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>Label</key><string>$ID</string>
<key>ProgramArguments</key><array><string>/usr/bin/python3</string><string>$HOME_DIR/sessions.py</string></array>
<key>RunAtLoad</key><true/><key>KeepAlive</key><true/><key>ThrottleInterval</key><integer>30</integer>
</dict></plist>
P
sleep 1; launchctl bootstrap gui/$(id -u) "$PLIST"; echo "Installed"
