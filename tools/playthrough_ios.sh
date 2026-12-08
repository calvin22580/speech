#!/bin/bash
# Play-through on the iPhone simulator, run by CI (.github/workflows/ios-playthrough.yml): plays each game to the end
# with ios/SpeechPracticeUITests/PlaythroughTests.swift, the same way tools/playthrough_android.py does on Android.
# Writes <output-folder>/playthrough-report.md (also added to the build summary) and a screenshot of where each game
# ended. Stuck games are a report; the job fails only if the app crashed or the test could not run.
# Usage: tools/playthrough_ios.sh output-folder [game ...]
set -uo pipefail
OUT=$1; shift
GAMES="$*"
mkdir -p "$OUT"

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
echo "== iPhone simulator $UDID, games: ${GAMES:-all}"

# xcodebuild hands TEST_RUNNER_* variables to the test without the prefix. An empty PLAY_GAMES would mean no games,
# so it is only passed when games were named.
if [ -n "$GAMES" ]; then export TEST_RUNNER_PLAY_GAMES="$GAMES"; fi
TEST_RUNNER_PLAY_OUT="$PWD/$OUT" \
  xcodebuild test -project ios/SpeechPractice.xcodeproj -scheme SpeechPractice \
    -destination "platform=iOS Simulator,id=$UDID" -derivedDataPath build/dd \
    -only-testing:SpeechPracticeUITests/PlaythroughTests 2>&1 | tee "$OUT/xcodebuild.log" |
  grep -E "error:|Test Case|TEST (SUCCEEDED|FAILED)|^(finished|stuck|crashed) |^  (tapped most|could tap)" 
status=${PIPESTATUS[0]}

# The test writes the report straight to the folder; if the simulator couldn't, take it from the log instead.
if [ ! -s "$OUT/playthrough-report.md" ]; then
  sed -n '/=====PLAY-BEGIN/,/=====PLAY-END/p' "$OUT/xcodebuild.log" | sed '1d;$d' > "$OUT/playthrough-report.md"
fi
if [ ! -s "$OUT/playthrough-report.md" ]; then
  echo "::error::The iPhone play-through did not run. See xcodebuild.log in the playthrough-ios download."
  tail -60 "$OUT/xcodebuild.log"
  exit 1
fi
cat "$OUT/playthrough-report.md"
[ -n "${GITHUB_STEP_SUMMARY:-}" ] && cat "$OUT/playthrough-report.md" >> "$GITHUB_STEP_SUMMARY"
grep -E '^\| [a-z-]+ \| stuck' "$OUT/playthrough-report.md" | while IFS='|' read -r _ game _ taps _ note _; do
  echo "::warning title=iPhone play-through::$(echo $game) did not reach the reward screen after $(echo $taps) taps ($(echo $note))"
done
[ "$status" = 0 ] || echo "::error::The iPhone play-through failed (the app crashed, or the test could not run). See the log above."
exit "$status"
