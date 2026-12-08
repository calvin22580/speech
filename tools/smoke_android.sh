#!/bin/bash
# Smoke test for the Android debug build, run on an emulator by CI (.github/workflows/android.yml).
# Opens every main screen (debug builds accept a "smoke" extra that jumps straight to a screen with a demo child),
# saves a screenshot of each, first at phone size and then at tablet size, and fails if the app crashes.
# On the upright pass it also saves each screen's accessibility tree (what TalkBack reads), and at the end
# tools/a11y_check.py lists buttons with no name and buttons that are too small to tap. That list is a report, not a failure.
# Usage: tools/smoke_android.sh path/to/app-debug.apk output-folder [phone|tablet]
# With no third argument both sizes run one after the other; CI runs them as two jobs side by side.
set -uo pipefail
APK=$1; OUT=$2; PART=${3:-all}; PKG=uk.speechpractice.app  # applicationId; Kotlin classes stay in com.example.speechpractice
SCREENS="who hub hub-car newvehicle garage game-ladder game-balloon game-monster game-dig game-rocket game-pairs game-hide game-caterpillar game-sentences game-tower game-busy game-box game-describe listen listen-pairs listen-scored together scored stickers newlook adult profile target progress words group settings plans about bulk check setupcode setupshow scan coach coachlist session away summary nextstep selfcheck certificates certificate reminder firstthen theme themedress garden welcomeback season-spring season-summer season-autumn season-water season-space listenfirst handover handovergame impact moveout movein language language-rtl usage feedback notherapist"
CHILD_SCREENS="who hub hub-car newvehicle garage game-ladder game-balloon game-monster game-dig game-rocket game-pairs game-hide game-caterpillar game-sentences game-tower game-busy game-box game-describe listen listen-pairs listen-scored together scored stickers newlook check setupcode setupshow scan coach selfcheck firstthen theme themedress garden welcomeback season-water listenfirst handovergame"
ADULT_SCREENS="adult profile target progress words group settings plans about bulk coachlist session away summary nextstep certificates certificate reminder impact moveout language language-rtl usage feedback notherapist"
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
# Give the emulator a punch-hole camera, like most phones testers use, so the sideways screenshots show whether anything
# sits under it. (Android's developer option "Display cutout: Punch hole".) Skipped quietly if the image doesn't have it.
adb shell cmd overlay enable com.android.internal.display.cutout.emulation.hole > /dev/null 2>&1 && sleep 3 || true
fail=0

run() {
  local label=$1; shift
  adb logcat -c
  adb shell am start -S -W -n "$PKG/com.example.speechpractice.MainActivity" "$@" > /dev/null
  sleep 5
  # The emulator's own home screen sometimes hangs and puts a "not responding" box over the app: put it away.
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  sleep 1
  adb exec-out screencap -p > "$OUT/$label.png"
  # Accessibility tree for the upright pass only (sideways is the same buttons, and each dump adds a few seconds).
  # A screen that never settles makes uiautomator give up ("could not get idle state"); that screen is just skipped.
  case $label in *-wide-*) ;; *)
    timeout 15 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 &&
      adb exec-out cat /sdcard/ui.xml > "$OUT/$label.xml" 2>/dev/null || rm -f "$OUT/$label.xml" ;;
  esac
  if ! adb shell pidof "$PKG" > /dev/null || adb logcat -d | grep -q "FATAL EXCEPTION"; then
    echo "::error::App crashed or stopped on screen '$label'"
    adb logcat -d | grep -A40 "FATAL EXCEPTION" | head -60
    fail=1
  else
    echo "ok  $label"
  fi
}

PHONE_DPI=$(adb shell wm density | grep -o '[0-9]\+' | head -1)   # the emulator's own density, 420 on a Pixel 6

if [ "$PART" = all ] || [ "$PART" = phone ]; then
  run phone-welcome                       # fresh install: first-run setup
  for s in $SCREENS; do run "phone-$s" --es smoke "$s"; done
  # The child's screens once more, pinned sideways (the emulator starts upright, so the pass above is the upright one).
  for s in $CHILD_SCREENS; do run "phone-wide-$s" --es smoke "$s" --ez smokeLandscape true; done
fi

if [ "$PART" = all ] || [ "$PART" = tablet ]; then
  adb shell wm size 1600x2560             # tablet-sized display
  adb shell wm density 320
  [ "$PART" = tablet ] && run tablet-welcome   # fresh install on this emulator: first-run setup at tablet size
  for s in $SCREENS; do run "tablet-$s" --es smoke "$s"; done
  for s in $CHILD_SCREENS; do run "tablet-wide-$s" --es smoke "$s" --ez smokeLandscape true; done
  # On the tablet, the grown-ups' screens sideways too: therapists often keep a tablet in a case that stands it sideways.
  for s in $ADULT_SCREENS; do run "tablet-wide-$s" --es smoke "$s" --ez smokeLandscape true; done
  adb shell wm size reset
  adb shell wm density reset
fi

python3 tools/a11y_check.py "$OUT" --density "phone=${PHONE_DPI:-420}" --density tablet=320 --child-screens "$CHILD_SCREENS" || true

exit $fail
