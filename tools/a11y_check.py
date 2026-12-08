#!/usr/bin/env python3
"""Accessibility check for the Android smoke test (run by tools/smoke_android.sh).

The smoke test saves the screen's accessibility tree (what TalkBack reads, from `uiautomator dump`) next to each
screenshot. This reads every saved tree and lists:

  - buttons TalkBack would read without a name (nothing tappable should be silent);
  - buttons smaller than 48 x 48 dp (Android's minimum touch target), and, on the children's screens, smaller than
    64 x 64 dp (this app's own rule, UX-02).

It prints a report and GitHub warnings, and writes the report to <folder>/a11y-report.md. It does not fail the build.

Left out on purpose, so the report lists only things worth fixing:
  - a button cut off by the edge of a scrolling list or of the screen (it is only partly on screen in the picture);
  - sizes within half a dp of the limit (a 48 dp button can measure 47.6 dp after rounding to whole pixels);
  - grown-up controls on a child's screen ("Grown-ups", "Change player", "Skip", "Help: ..."), which are small on
    purpose so children don't tap them by accident (they still need 48 dp).

Usage: a11y_check.py <folder> --density phone=420 --density tablet=320 [--child-screens "who hub ..."]
"""
import argparse
import os
import re
import sys
import xml.etree.ElementTree as ET

BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
SLACK_DP = 0.5
GROWN_UP_CONTROL = re.compile(r"grown-?up|^change player$|^skip$|^help\b", re.I)


def named(node):
    """True if TalkBack has something to say for this node: its own text or description, or a descendant's."""
    for n in node.iter("node"):
        if (n.get("text") or "").strip() or (n.get("content-desc") or "").strip():
            return True
    return False


def box(node):
    m = BOUNDS.match(node.get("bounds") or "")
    return tuple(map(int, m.groups())) if m else None


def cut_off(b, frames):
    """Which sides of box b are cut off: touching the edge of a scrolling list it sits in, or of the window.
    uiautomator reports only the visible part, so a button half under the edge looks small when it isn't."""
    x1, y1, x2, y2 = b
    across = down = False
    for fx1, fy1, fx2, fy2 in frames:
        if y1 <= fy1 or y2 >= fy2:
            down = True
        if x1 <= fx1 or x2 >= fx2:
            across = True
    return across, down


def context(node, parents):
    """Some nearby text, to say where an unnamed button is: the first text in its parent (or grandparent)."""
    p = parents.get(node)
    for _ in range(3):
        if p is None:
            break
        for n in p.iter("node"):
            if n is node:
                continue
            t = (n.get("text") or "").strip() or (n.get("content-desc") or "").strip()
            if t:
                return f" next to '{t[:50]}'"
        p = parents.get(p)
    return ""


def label_of(node):
    for n in node.iter("node"):
        t = (n.get("content-desc") or "").strip() or (n.get("text") or "").strip()
        if t:
            return t[:60]
    return "(no name)"


def ancestors(node, parents):
    p = parents.get(node)
    while p is not None:
        yield p
        p = parents.get(p)


def screen_name(label):
    """'phone-wide-game-ladder' -> 'game-ladder'; 'tablet-hub' -> 'hub'."""
    parts = label.split("-", 1)
    rest = parts[1] if len(parts) > 1 else label
    return rest[len("wide-"):] if rest.startswith("wide-") else rest


def check(folder, densities, child_screens):
    findings = []  # (label, kind, detail)
    files = sorted(f for f in os.listdir(folder) if f.endswith(".xml"))
    for f in files:
        label = f[:-4]
        prefix = label.split("-", 1)[0]
        density = densities.get(prefix)
        if density is None:
            continue
        try:
            root = ET.parse(os.path.join(folder, f)).getroot()
        except ET.ParseError:
            continue
        # Only the app's own window: system bars belong to the phone.
        mine = lambda n: (n.get("package") or "").startswith(("uk.speechpractice", "com.speechpractice"))
        parents = {c: p for p in root.iter("node") for c in p}
        nodes = [n for n in root.iter("node") if mine(n)]
        window = next((box(n) for n in nodes if box(n)), None)
        child = screen_name(label) in child_screens
        scale = density / 160.0
        for n in nodes:
            if n.get("clickable") != "true" or n.get("enabled") == "false":
                continue
            b = box(n)
            if not named(n):
                where = f" ({(b[0]) / scale:.0f}, {(b[1]) / scale:.0f} dp from the top left)" if b else ""
                findings.append((label, "unnamed", f"a button with no name{context(n, parents)}{where}"))
            if not b:
                continue
            w, h = (b[2] - b[0]) / scale, (b[3] - b[1]) / scale
            if w < 1 or h < 1:
                continue  # off screen or collapsed
            frames = [box(a) for a in ancestors(n, parents) if a.get("scrollable") == "true" and box(a)]
            across, down = cut_off(b, frames + ([window] if window else []))
            limit = 64 if child and not GROWN_UP_CONTROL.search(label_of(n)) else 48
            narrow = w < limit - SLACK_DP and not across
            short = h < limit - SLACK_DP and not down
            if narrow or short:
                kind = "small" if (w < 48 - SLACK_DP and not across) or (h < 48 - SLACK_DP and not down) else "small-child"
                rule = "minimum 48" if kind == "small" else "children's screens: 64"
                findings.append((label, kind, f"'{label_of(n)}' is {w:.0f} x {h:.0f} dp ({rule})"))
    return files, findings


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("folder")
    ap.add_argument("--density", action="append", default=[], help="prefix=dpi, for example phone=420")
    ap.add_argument("--child-screens", default="")
    a = ap.parse_args()
    densities = {}
    for d in a.density:
        k, v = d.split("=", 1)
        densities[k] = int(v)
    files, findings = check(a.folder, densities, set(a.child_screens.split()))

    # Group the same finding across screens and sizes, so one small button on every screen is one line.
    grouped = {}
    for label, kind, detail in findings:
        grouped.setdefault((kind, detail.split(" (")[0] if kind == "unnamed" else detail), []).append(label)
    titles = {"unnamed": "Buttons with no name", "small": "Buttons under 48 x 48 dp", "small-child": "Children's buttons under 64 x 64 dp"}
    lines = [f"# Accessibility check ({len(files)} screens)", ""]
    for kind in ("unnamed", "small", "small-child"):
        items = [(d, ls) for (k, d), ls in grouped.items() if k == kind]
        lines.append(f"## {titles[kind]}: {len(items)}")
        lines.append("")
        for detail, labels in sorted(items, key=lambda x: (-len(x[1]), x[0])):
            shown = ", ".join(sorted(set(labels))[:6]) + (" and more" if len(set(labels)) > 6 else "")
            lines.append(f"- {detail}: {shown}")
            print(f"::warning title={titles[kind]}::{detail} ({shown})")
        lines.append("")
    report = "\n".join(lines)
    with open(os.path.join(a.folder, "a11y-report.md"), "w") as out:
        out.write(report)
    print(report)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as out:
            out.write(report + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
