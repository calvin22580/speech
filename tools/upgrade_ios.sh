#!/bin/bash
# Upgrade test on the iPhone simulator, run by CI (.github/workflows/ios.yml) after tools/a11y_ios.sh has built the app.
# For each database an earlier version of the app left behind (tools/make_upgrade_db.py): installs the app fresh, puts
# that database in place, opens the app (screenshot of "Who's playing?"), then copies the database back out and checks
# the app upgraded it and kept every child, target, word history, sticker and custom word.
# Usage: tools/upgrade_ios.sh path/to/SpeechPractice.app output-folder
set -uo pipefail
APP=$1; OUT=$2; BUNDLE=uk.speechpractice.app; DB=speech-practice.sqlite
mkdir -p "$OUT"
python3 tools/make_upgrade_db.py "$OUT/upgrade-dbs" || exit 1
fail=0

UDID=$(xcrun simctl list devices available -j | python3 -c '
import json, sys
devices = json.load(sys.stdin)["devices"]
def version(key): return [int(p) for p in key.rsplit("iOS-", 1)[-1].split("-") if p.isdigit()]
for runtime in sorted((k for k in devices if "iOS" in k), key=version, reverse=True):
    found = [d for d in devices[runtime] if d["name"].startswith("iPhone")]
    if found:
        print(found[-1]["udid"]); break
')
[ -n "$UDID" ] || { echo "::error::No iPhone simulator available"; exit 1; }
xcrun simctl boot "$UDID" 2>/dev/null || true
xcrun simctl bootstatus "$UDID" -b > /dev/null

running() { xcrun simctl spawn "$UDID" launchctl list | grep "UIKitApplication:$BUNDLE" | awk '{print $1}' | grep -qE '^[0-9]+$'; }

for db in "$OUT"/upgrade-dbs/upgrade-v*.db; do
  v=$(basename "$db" .db | sed 's/upgrade-//')
  echo "== upgrade from $v"
  xcrun simctl uninstall "$UDID" "$BUNDLE" 2>/dev/null || true
  xcrun simctl install "$UDID" "$APP" || { echo "::error::Could not install the app"; exit 1; }
  data=$(xcrun simctl get_app_container "$UDID" "$BUNDLE" data)
  mkdir -p "$data/Library/Application Support"
  cp "$db" "$data/Library/Application Support/$DB"
  rm -f "$data/Library/Application Support/$DB-wal" "$data/Library/Application Support/$DB-shm"
  xcrun simctl launch "$UDID" "$BUNDLE" > /dev/null
  sleep 7
  xcrun simctl io "$UDID" screenshot "$OUT/upgrade-$v-who.png" > /dev/null 2>&1
  if ! running; then
    echo "::error::Upgrade from $v: the app crashed on opening"
    for f in $(ls ~/Library/Logs/DiagnosticReports/SpeechPractice* 2>/dev/null); do head -80 "$f"; rm -f "$f"; done
    fail=1; continue
  fi
  xcrun simctl terminate "$UDID" "$BUNDLE" > /dev/null 2>&1 || true
  sleep 1
  # The simulator's files are on this Mac, so the database (and its write-ahead log) can be read where it is.
  mkdir -p "$OUT/upgrade-dbs/after-$v"
  cp "$data/Library/Application Support/$DB"* "$OUT/upgrade-dbs/after-$v/"
  python3 tools/make_upgrade_db.py --verify "$OUT/upgrade-dbs/after-$v/$DB" "$v (iPhone)" || fail=1
done

xcrun simctl shutdown "$UDID" 2>/dev/null || true
exit $fail
