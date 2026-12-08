#!/bin/bash
# Apple's accessibility audit on every main screen of the iPhone app, run by CI (.github/workflows/ios.yml).
# Builds the app with its UI test (ios/SpeechPracticeUITests), runs the audit on an iPhone simulator, and writes the
# report to <output-folder>/a11y-report.md and the build summary. Issues are a report, not a failure: the job only
# fails if the test could not be built or run at all.
# Usage: tools/a11y_ios.sh output-folder
set -uo pipefail
OUT=$1
mkdir -p "$OUT"
# The same screens the smoke test opens, read from the smoke script so the two lists can't drift apart.
SCREENS=$(grep '^SCREENS=' tools/smoke_ios.sh | cut -d'"' -f2)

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
echo "== iPhone simulator $UDID"

# xcodebuild hands TEST_RUNNER_* variables to the test without the prefix.
TEST_RUNNER_A11Y_SCREENS="$SCREENS" TEST_RUNNER_A11Y_REPORT="$PWD/$OUT/a11y-report.md" \
  xcodebuild test -project ios/SpeechPractice.xcodeproj -scheme SpeechPractice \
    -destination "platform=iOS Simulator,id=$UDID" -derivedDataPath build/dd \
    -only-testing:SpeechPracticeUITests/AccessibilityAuditTests 2>&1 | tee "$OUT/xcodebuild.log" |
  grep -E "error:|Test Case|TEST (SUCCEEDED|FAILED)|=====A11Y" || true

# The test writes the report straight to the folder; if the simulator couldn't, take it from the log instead.
if [ ! -s "$OUT/a11y-report.md" ]; then
  sed -n '/=====A11Y-BEGIN/,/=====A11Y-END/p' "$OUT/xcodebuild.log" | sed '1d;$d' > "$OUT/a11y-report.md"
fi
if [ ! -s "$OUT/a11y-report.md" ]; then
  echo "::error::The accessibility audit did not run. See xcodebuild.log in the a11y-ios download."
  tail -60 "$OUT/xcodebuild.log"
  exit 1
fi
cat "$OUT/a11y-report.md"
[ -n "${GITHUB_STEP_SUMMARY:-}" ] && cat "$OUT/a11y-report.md" >> "$GITHUB_STEP_SUMMARY"
exit 0
