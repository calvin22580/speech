#!/usr/bin/env python3
"""Play-through test on the Android emulator, run by CI (.github/workflows/android.yml).

The smoke test opens every screen; this one plays every game to the end. For each game (and for listening, scored and
playing-together modes) it opens the game with the demo child, then plays like a child who taps whatever they can:
the word card's button ("I said it!", "Pop!", "Dig!"...) when a word is up, then a guess, then something in the game. It reads
the screen from the accessibility tree (uiautomator) each time, and taps a random spot inside a big tappable area so
games drawn on one canvas (balloons, the dig grid) get hit in different places. It never taps Pause, Home or Finish.

A game passes when the reward screen ("Again" / "Home") appears. It is "stuck" if that hasn't happened after a few
few hundred taps or ten minutes, which is how "the game never ends" bugs show up. The report goes to the build summary
and <output-folder>/playthrough-report.md, with a screenshot of where each game ended. For now this is a report: it
fails the job only if the app crashes.

Usage: python3 tools/playthrough_android.py <output-folder> [game ...]
"""
import os
import random
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "uk.speechpractice.app"
ACT = f"{PKG}/com.example.speechpractice.MainActivity"
# Smoke screen names (debug builds open these straight away with a demo child): the games, then the modes.
GAMES = ["game-ladder", "game-balloon", "game-monster", "game-dig", "game-rocket", "game-pairs", "game-hide",
         "game-caterpillar", "game-sentences", "game-tower", "game-busy", "game-box", "game-describe",
         "listen", "listen-pairs", "listen-scored", "scored", "together"]
MAX_TAPS = 400
MAX_SECONDS = 600
# "The secret picture" in Describe and find only sends the describer back to peek again, which a test can do forever.
NEVER = re.compile(r"^(pause|how to play|home|finish now|grown-?ups?.*|back|settings|play again|again|the secret picture)$", re.I)
# Tapped first when on screen: the word card's button, the grown-up's "Correct" in a scored game, and Easy in Pairs.
# Whole words only where it matters: "ok" without the \b at the start matched "Look left" in Busy picture.
WORD_CARD = re.compile(r"(i said it|pop!|feed!|dig!|look!|got it|keep playing|next|ready|let's go|start|done|\bok\b|^correct$|^easy\b|^peek$)", re.I)
# Then a guess ("Cat. Is it this?" in What's in the box, "Is it this one?" in Describe and find), then something in the
# game made for tapping ("Tap to catch it", "Something is hiding here"), before anything else. The box can be shaken
# forever, so guessing comes first.
GUESS = re.compile(r"is it this", re.I)
IN_GAME = re.compile(r"(tap to|something is hiding)", re.I)
BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def adb(*args, timeout=30, binary=False):
    try:
        r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return b"" if binary else ""
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", timeout=15)
    xml = adb("exec-out", "cat", "/sdcard/ui.xml", timeout=15)
    try:
        return ET.fromstring(xml)
    except ET.ParseError:
        return None


def label(node):
    for n in node.iter("node"):
        t = (n.get("content-desc") or "").strip() or (n.get("text") or "").strip()
        if t:
            return t
    return ""


def tappables(root):
    out = []
    for n in root.iter("node"):
        if not (n.get("package") or "").startswith(PKG) or n.get("clickable") != "true" or n.get("enabled") == "false":
            continue
        m = BOUNDS.match(n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 - x1 < 4 or y2 - y1 < 4:
            continue
        out.append((label(n), (x1, y1, x2, y2)))
    return out


def texts(root):
    return {(n.get("text") or "").strip() for n in root.iter("node") if (n.get("package") or "").startswith(PKG)} | \
           {(n.get("content-desc") or "").strip() for n in root.iter("node") if (n.get("package") or "").startswith(PKG)}


def app_crash(log):
    """The app's own crash in the log, if any. Other processes crash too: uiautomator's dump sometimes does, with
    "FATAL EXCEPTION" but no "Process: <our package>" line, and that is not the app's fault."""
    i = log.find("FATAL EXCEPTION")
    while i >= 0:
        if f"Process: {PKG}," in "".join(log[i:].splitlines(True)[:2]):  # the line after "FATAL EXCEPTION"
            return log[i:i + 3000]
        i = log.find("FATAL EXCEPTION", i + 1)
    return None


def crashed():
    # pidof is quick; the whole log is only read once the app has gone, or at the end of the game.
    return not adb("shell", "pidof", PKG).strip()


def play(game, out, rng, size):
    adb("logcat", "-c")
    adb("shell", "am", "start", "-S", "-W", "-n", ACT, "--es", "smoke", game, timeout=60)
    time.sleep(5)
    start, taps, last, result = time.time(), 0, None, "finished"
    tally, seen = {}, []
    while taps < MAX_TAPS and time.time() - start < MAX_SECONDS:
        if crashed():
            return "crashed", taps, app_crash(adb("logcat", "-d", timeout=30)) or "the app stopped"
        root = dump()
        if root is not None:
            shown = texts(root)
            if "Again" in shown and "Home" in shown:
                break
            items = [(l, b) for l, b in tappables(root) if not NEVER.match(l)]
            word = [(l, b) for l, b in items if WORD_CARD.search(l)]
            guess = [(l, b) for l, b in items if GUESS.search(l)]
            ingame = [(l, b) for l, b in items if IN_GAME.search(l)]
            pick = rng.choice(word or guess or ingame or items) if items else None
            seen = items
        else:
            pick = None
        if pick:
            x1, y1, x2, y2 = pick[1]
            x, y = rng.randint(x1 + 2, x2 - 2), rng.randint(y1 + 2, y2 - 2)
            last = pick[0] or "(no name)"
            tally[last] = tally.get(last, 0) + 1
        else:  # nothing readable on screen: tap somewhere in the middle of the game
            w, h = size
            x, y = rng.randint(w // 6, w * 5 // 6), rng.randint(h // 4, h * 3 // 4)
            last = "somewhere in the game"
        adb("shell", "input", "tap", str(x), str(y))
        taps += 1
        time.sleep(0.6)
    else:
        result = "stuck"
    crash = app_crash(adb("logcat", "-d", timeout=30))
    if crash:  # the app crashed and Android restarted it
        return "crashed", taps, crash
    if result != "stuck":
        return "finished", taps, ""
    # What the test tapped most, and what it could tap at the end, so a stuck game can be understood from the log.
    most = ", ".join(f"{n} x{k}" for n, k in sorted(tally.items(), key=lambda kv: -kv[1])[:8])
    could = "; ".join(f"{l or '(no name)'} {b}" for l, b in seen) or "nothing"
    return "stuck", taps, f"last tapped: {last}\n  tapped most: {most}\n  could tap at the end: {could}"


def main(argv):
    out = argv[0] if argv else "playthrough-android"
    games = argv[1:] or GAMES
    os.makedirs(out, exist_ok=True)
    m = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size"))
    size = (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)
    rng = random.Random(8)
    rows, crashes = [], 0
    for game in games:
        t0 = time.time()
        result, taps, note = play(game, out, rng, size)
        secs = int(time.time() - t0)
        with open(os.path.join(out, f"play-{game}.png"), "wb") as f:
            f.write(adb("exec-out", "screencap", "-p", binary=True))
        first = note.splitlines()[0] if note else ""
        print(f"{result:9} {game} ({taps} taps, {secs} s) {first}", flush=True)
        if result == "stuck":
            print("\n".join(note.splitlines()[1:]), flush=True)
        if result == "crashed":
            crashes += 1
            print(f"::error::Play-through: the app crashed in {game}\n{note}")
        elif result == "stuck":
            print(f"::warning title=Play-through::{game} did not reach the reward screen after {taps} taps ({first})")
        rows.append(f"| {game} | {result} | {taps} | {secs} s | {first} |")
    done = sum(r.split("|")[2].strip() == "finished" for r in rows)
    report = "\n".join([f"# Play-through ({done} of {len(rows)} reached the reward screen)", "",
                        "| Game | Result | Taps | Time | Note |", "|---|---|---|---|---|", *rows, ""])
    open(os.path.join(out, "playthrough-report.md"), "w").write(report)
    print(report)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        open(os.environ["GITHUB_STEP_SUMMARY"], "a").write(report + "\n")
    return 1 if crashes else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
