#!/bin/bash
# Upgrade test on the Android emulator, run by CI after the phone-size smoke test (.github/workflows/android.yml).
# For each database an earlier version of the app left behind (tools/make_upgrade_db.py): installs the app fresh, puts
# that database in place, opens the app, checks both children are on "Who's playing?", opens Alfie's home screen, then
# copies the database back out and checks the app upgraded it and kept everything. Saves a screenshot of each step.
# Usage: tools/upgrade_android.sh path/to/app-debug.apk output-folder
set -uo pipefail
APK=$1; OUT=$2; PKG=uk.speechpractice.app; ACT="$PKG/com.example.speechpractice.MainActivity"; DB=speech-practice.db
mkdir -p "$OUT"
python3 tools/make_upgrade_db.py "$OUT/upgrade-dbs" || exit 1
fail=0

crashed() { ! adb shell pidof "$PKG" > /dev/null || adb logcat -d | grep -q "FATAL EXCEPTION"; }
dump() { timeout 15 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 && adb exec-out cat /sdcard/ui.xml; }
# Puts an old database where the app keeps its own (a debug build lets run-as write there), and checks it arrived whole.
put_db() {
  local size; size=$(wc -c < "$1" | tr -d ' ')
  arrived() { [ "$(adb shell run-as "$PKG" stat -c %s "databases/$DB" 2>/dev/null | tr -d '\r')" = "$size" ]; }
  adb push "$1" /data/local/tmp/upgrade.db > /dev/null && adb shell chmod 644 /data/local/tmp/upgrade.db
  adb shell run-as "$PKG" sh -c "'mkdir -p databases && cp /data/local/tmp/upgrade.db databases/$DB'"
  arrived
}
crash_report() { echo "::error::$1"; adb logcat -d | grep -A40 "FATAL EXCEPTION" | head -60; fail=1; }

for db in "$OUT"/upgrade-dbs/upgrade-v*.db; do
  v=$(basename "$db" .db | sed 's/upgrade-//')
  echo "== upgrade from $v"
  adb uninstall "$PKG" > /dev/null 2>&1
  adb install "$APK" > /dev/null || { echo "::error::Could not install the app"; exit 1; }
  put_db "$db" || { echo "::error::Could not put the $v database in place"; fail=1; continue; }
  adb logcat -c
  adb shell am start -W -n "$ACT" > /dev/null
  sleep 6
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  adb exec-out screencap -p > "$OUT/upgrade-$v-who.png"
  ui=$(dump)
  if crashed; then crash_report "Upgrade from $v: the app crashed on opening"; continue; fi
  for name in Alfie Bea; do
    echo "$ui" | grep -q "Play as $name" || { echo "::error::Upgrade from $v: $name is not on the Who's playing screen"; fail=1; }
  done
  # Alfie's home screen reads his targets, stickers and history.
  b=$(echo "$ui" | grep -o 'content-desc="Play as Alfie"[^>]*' | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  if [ -n "$b" ]; then
    set -- $b
    adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
    sleep 5
    adb exec-out screencap -p > "$OUT/upgrade-$v-hub.png"
    if crashed; then crash_report "Upgrade from $v: the app crashed opening Alfie's home screen"; continue; fi
    dump | grep -q "Who's playing" && { echo "::error::Upgrade from $v: tapping Alfie did not open his home screen"; fail=1; }
  fi
  # Copy the database back out (with its write-ahead log) and check what the app made of it.
  adb shell am force-stop "$PKG"
  mkdir -p "$OUT/upgrade-dbs/after-$v"
  # "adb shell" (not exec-out, which mixes any warning into the file) keeps the copy byte for byte.
  files=$(adb shell run-as "$PKG" ls databases 2> /dev/null | tr -d '\r')
  echo "the app's databases folder: $(echo $files)"
  for f in $DB $DB-wal $DB-shm; do
    echo "$files" | grep -qx "$f" || continue
    adb shell run-as "$PKG" cat "databases/$f" > "$OUT/upgrade-dbs/after-$v/$f"
    want=$(adb shell run-as "$PKG" stat -c %s "databases/$f" 2> /dev/null | tr -d '\r')
    got=$(wc -c < "$OUT/upgrade-dbs/after-$v/$f" | tr -d ' ')
    [ "$want" = "$got" ] || echo "::warning::Upgrade from $v: copied $got of $want bytes of $f"
  done
  python3 tools/make_upgrade_db.py --verify "$OUT/upgrade-dbs/after-$v/$DB" "$v (Android)" || fail=1
done

exit $fail
