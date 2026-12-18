#!/usr/bin/env python3
"""Checks one uiautomator dump of a Choto Dokan screen for the M11 accessibility rules (CI only).

For every view of the app that can be tapped:
- it is at least 56dp high and 56dp wide (docs/04-navigation-and-ui.md 4.3), unless the screen
  cuts it at the edge of a scrolling list or page (then the dump shows only the part on screen);
- TalkBack has something to read: its own text or description, or a text inside it. Text boxes
  are left out (their label is the box's hint, which the dump does not always list; the JVM test
  LayoutAccessibilityTest checks it).
Prints one line per problem and exits 1 when there is any.

Usage: check_ui.py <ui.xml> <package> <density-dpi> <screen-name>
"""
import re
import sys
import xml.etree.ElementTree as ET

MIN_DP = 56
BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def bounds(node):
    m = BOUNDS.fullmatch(node.get("bounds", ""))
    return tuple(int(v) for v in m.groups()) if m else None


def has_label(node):
    for n in node.iter("node"):
        if n.get("text", "").strip() or n.get("content-desc", "").strip():
            return True
    return False


def main():
    path, package, dpi, screen = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4]
    min_px = MIN_DP * dpi / 160 - 2  # 2px for rounding
    root = ET.parse(path).getroot()
    problems = []
    checked = 0

    def visit(node, frame):
        nonlocal checked
        b = bounds(node)
        if b and node.get("scrollable") == "true":
            frame = b  # children can be cut at the edges of a scrolling container
        if b and node.get("package") == package and node.get("clickable") == "true":
            checked += 1
            x1, y1, x2, y2 = b
            name = node.get("resource-id", "").split("/")[-1] or node.get("text") or node.get("class")
            cut_v = frame is not None and (y1 <= frame[1] + 1 or y2 >= frame[3] - 1)
            cut_h = frame is not None and (x1 <= frame[0] + 1 or x2 >= frame[2] - 1)
            if not cut_v and y2 - y1 < min_px:
                problems.append(f"{screen}: '{name}' is {y2 - y1}px high, under {MIN_DP}dp ({min_px + 2:.0f}px)")
            if not cut_h and x2 - x1 < min_px:
                problems.append(f"{screen}: '{name}' is {x2 - x1}px wide, under {MIN_DP}dp ({min_px + 2:.0f}px)")
            # A row only peeking in at the edge of a list may show none of its text yet.
            peeking = cut_v and y2 - y1 < min_px
            if "EditText" not in node.get("class", "") and not peeking and not has_label(node):
                problems.append(f"{screen}: '{name}' has nothing for TalkBack to read")
        for child in node.findall("node"):
            visit(child, frame)

    for top in root.findall("node"):
        visit(top, bounds(top))
    print(f"{screen}: {checked} tappable views checked, {len(problems)} problems")
    for p in problems:
        print("  " + p)
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
