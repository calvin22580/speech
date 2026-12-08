#!/bin/bash
# Smoke test for the iOS simulator build, run by CI (.github/workflows/ios.yml).
# Installs the app on an iPhone and an iPad simulator, opens every main screen (debug builds accept "-smoke <screen>",
# which jumps straight to a screen with a demo child), saves a screenshot of each, and fails if the app crashes.
# Usage: tools/smoke_ios.sh path/to/SpeechPractice.app output-folder [iPhone|iPad]
# With no third argument both simulators run one after the other; CI runs them as two jobs side by side.
set -uo pipefail
APP=$1; OUT=$2; KINDS=${3:-"iPhone iPad"}; BUNDLE=uk.speechpractice.app
SCREENS="who hub hub-car newvehicle garage game-ladder game-balloon game-monster game-dig game-rocket game-pairs game-hide game-caterpillar game-sentences game-tower game-busy game-box game-describe listen listen-pairs listen-scored together scored stickers newlook adult profile target progress words group settings plans about bulk check setupcode setupshow scan coach coachlist session away summary nextstep selfcheck certificates certificate reminder firstthen theme themedress garden welcomeback season-spring season-summer season-autumn season-water season-space listenfirst handover handovergame impact moveout movein language language-rtl usage feedback notherapist"
CHILD_SCREENS="who hub hub-car newvehicle garage game-ladder game-balloon game-monster game-dig game-rocket game-pairs game-hide game-caterpillar game-sentences game-tower game-busy game-box game-describe listen listen-pairs listen-scored together scored stickers newlook check setupcode setupshow scan coach selfcheck firstthen theme themedress garden welcomeback season-water listenfirst handovergame"
ADULT_SCREENS="adult profile target progress words group settings plans about bulk coachlist session away summary nextstep certificates certificate reminder impact moveout language language-rtl usage feedback notherapist"
mkdir -p "$OUT"
fail=0

# The newest available simulator whose name starts with $1, from the newest iOS runtime that has one.
pick() {
  xcrun simctl list devices available -j | python3 -c '
import json, sys
prefix = sys.argv[1]
devices = json.load(sys.stdin)["devices"]
def version(key): return [int(p) for p in key.rsplit("iOS-", 1)[-1].split("-") if p.isdigit()]
for runtime in sorted((k for k in devices if "iOS" in k), key=version, reverse=True):
    found = [d for d in devices[runtime] if d["name"].startswith(prefix)]
    if found:
        print(found[-1]["udid"]); break
' "$1"
}

running() { xcrun simctl spawn "$1" launchctl list | grep "UIKitApplication:$BUNDLE" | awk '{print $1}' | grep -qE '^[0-9]+$'; }

crash_reports() { ls ~/Library/Logs/DiagnosticReports/SpeechPractice* 2>/dev/null; }

check() {
  local udid=$1 label=$2
  sleep 7
  xcrun simctl io "$udid" screenshot "$OUT/$label.png" > /dev/null 2>&1
  if ! running "$udid" || [ -n "$(crash_reports)" ]; then
    echo "::error::App crashed or stopped on screen '$label'"
    for f in $(crash_reports); do head -80 "$f"; rm -f "$f"; done
    fail=1
  else
    echo "ok  $label"
  fi
}

for kind in $KINDS; do
  udid=$(pick "$kind")
  if [ -z "$udid" ]; then echo "::error::No $kind simulator available"; fail=1; continue; fi
  echo "== $kind ($udid)"
  xcrun simctl boot "$udid" 2>/dev/null || true
  xcrun simctl bootstatus "$udid" -b > /dev/null
  xcrun simctl install "$udid" "$APP" || { fail=1; continue; }
  xcrun simctl launch "$udid" "$BUNDLE" > /dev/null; check "$udid" "$kind-welcome"   # fresh install: first-run setup
  for s in $SCREENS; do
    xcrun simctl launch --terminate-running-process "$udid" "$BUNDLE" -smoke "$s" > /dev/null
    check "$udid" "$kind-$s"
  done
  # The child's screens once more, pinned sideways (the simulator starts upright, so the pass above is the upright one).
  for s in $CHILD_SCREENS; do
    xcrun simctl launch --terminate-running-process "$udid" "$BUNDLE" -smoke "$s" -smokeLandscape 1 > /dev/null
    check "$udid" "$kind-wide-$s"
  done
  # On the iPad, the grown-ups' screens sideways too: therapists often keep a tablet in a case that stands it sideways.
  if [ "$kind" = iPad ]; then
    for s in $ADULT_SCREENS; do
      xcrun simctl launch --terminate-running-process "$udid" "$BUNDLE" -smoke "$s" -smokeLandscape 1 > /dev/null
      check "$udid" "$kind-wide-$s"
    done
  fi
  xcrun simctl shutdown "$udid" || true
done

exit $fail
