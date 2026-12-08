#!/usr/bin/env python3
"""Accessibility check for the Android smoke test (run by tools/smoke_android.sh).

The smoke test saves the screen's accessibility tree (what TalkBack reads, from `uiautomator dump`) next to each
screenshot. This reads every saved tree and lists:

  - buttons TalkBack would read without a name (nothing tappable should be silent);
  - buttons smaller than 48 x 48 dp (Android's minimum touch target), and, on the children's screens, smaller than
    64 x 64 dp (this app's own rule, UX-02).

It prints a report and GitHub warnings, and writes the report to <folder>/a11y-report.md. It does not fail the build:
some small controls are deliberate (for example the grown-ups' tiny "hide this word" button on a child's card).

Usage: a11y_check.py <folder> --density phone=420 --density tablet=320 [--child-screens "who hub ..."]
"""
import argparse
import os
import re
import sys
import xml.etree.ElementTree as ET

BOUNDS = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


def named(node):
    """True if TalkBack has something to say for this node: its own text or description, or a descendant's."""
    for n in node.iter("node"):
        if (n.get("text") or "").strip() or (n.get("content-desc") or "").strip():
            return True
    return False


def size_dp(node, density):
    m = BOUNDS.match(node.get("bounds") or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    scale = density / 160.0
    return (x2 - x1) / scale, (y2 - y1) / scale


def label_of(node):
    for n in node.iter("node"):
        t = (n.get("content-desc") or "").strip() or (n.get("text") or "").strip()
        if t:
            return t[:60]
    return "(no name)"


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
        nodes = [n for n in root.iter("node") if (n.get("package") or "").startswith("uk.speechpractice") or
                 (n.get("package") or "").startswith("com.speechpractice")]
        child = screen_name(label) in child_screens
        for n in nodes:
            if n.get("clickable") != "true" or n.get("enabled") == "false":
                continue
            if not named(n):
                findings.append((label, "unnamed", f"a button with no name at {n.get('bounds')}"))
            dims = size_dp(n, density)
            if dims:
                w, h = dims
                if w < 1 or h < 1:
                    continue  # off screen or collapsed
                if w < 48 or h < 48:
                    findings.append((label, "small", f"'{label_of(n)}' is {w:.0f} x {h:.0f} dp (minimum 48)"))
                elif child and (w < 64 or h < 64):
                    findings.append((label, "small-child", f"'{label_of(n)}' is {w:.0f} x {h:.0f} dp (children's screens: 64)"))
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
        grouped.setdefault((kind, detail.split(" at [")[0] if kind == "unnamed" else detail), []).append(label)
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
