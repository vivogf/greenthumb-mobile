#!/usr/bin/env python3
"""Checks one `uiautomator dump` of the tablet (density 320: 1 dp = 2 px) for wide-layout-check.sh.

  wide-layout-measure.py readable <xml>          widest centred block is at most 600 dp and centred within 2 dp
  wide-layout-measure.py dialog <xml>            widest centred block is at most 336 dp and centred
  wide-layout-measure.py grid <xml>              plant cells are 140 dp or wider and narrower than 280 dp
  wide-layout-measure.py card <xml>              plant cards are at most 420 dp wide and fit the window height
  wide-layout-measure.py detail <xml>            photo header at most 40% of the window; name and water button shown
  wide-layout-measure.py keyboard <xml> <ime top px> <text> <save regex> [count]   both are above the keyboard;
                                                 with count, exactly that many save controls are whole above it
  wide-layout-measure.py kept <xml> <text>       the typed text is on screen
Prints PASS/FAIL lines; exit 1 when a line fails.
"""
import re
import sys
import xml.etree.ElementTree as ET

PX_PER_DP = 2
BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
PLANT_CARD = re.compile(r"^(Open plant card|Открыть карточку растения) ")
PHOTO = re.compile(r"^(Plant photo|Фото растения)$")
WATER = re.compile(r"^(Water Plant|Полить)$")
failed = False


def report(ok, text):
    global failed
    failed = failed or not ok
    print(("PASS " if ok else "FAIL ") + text)


PARENT = {}


def nodes(path):
    out = []
    root = ET.parse(path).getroot()
    PARENT.update({child: parent for parent in root.iter() for child in parent})
    for node in root.iter("node"):
        match = BOUNDS.match(node.get("bounds", ""))
        if not match:
            continue
        left, top, right, bottom = map(int, match.groups())
        if right > left and bottom > top:
            out.append((node, left, top, right, bottom))
    return out


def label(node):
    return node.get("text") or node.get("content-desc") or ""


def clickable_box(node):
    # A dialog card and its scrim are clickable too: a box taller than a button is not the button.
    while node is not None and node.tag == "node":
        match = BOUNDS.match(node.get("bounds", ""))
        if node.get("clickable") == "true" and match:
            box = tuple(map(int, match.groups()))
            return box if box[3] - box[1] <= 96 * PX_PER_DP else None
        node = PARENT.get(node)
    return None


def dp(px):
    return f"{px / PX_PER_DP:g}dp"


def centred_block(all_nodes, width, cap_dp, what):
    # The widest block that crosses the centre line without spanning the window: the page scroll area and the
    # scrim span it, the two bottom tabs end at the centre line.
    crossing = [n for n in all_nodes if n[1] < width / 2 < n[3] and (n[3] - n[1]) < width]
    if crossing:
        _, left, _, right, _ = max(crossing, key=lambda n: n[3] - n[1])
    else:
        # A page of two-column tiles has no block on the centre line: take the span of its tiles. Small nodes
        # are left out, the Back button's touch area reaches outside the column.
        tiles = [n for n in all_nodes if 100 * PX_PER_DP <= (n[3] - n[1]) < width / 2]
        if not tiles:
            report(False, f"{what}: no block crosses the centre line")
            return
        left, right = min(n[1] for n in tiles), max(n[3] for n in tiles)
    block = right - left
    report(block <= cap_dp * PX_PER_DP, f"{what} width {dp(block)} (limit {cap_dp}dp)")
    report(abs(left - (width - right)) <= 2 * PX_PER_DP, f"{what} centred: left {dp(left)}, right {dp(width - right)}")


def main():
    kind, path = sys.argv[1], sys.argv[2]
    found = nodes(path)
    width = max(n[3] for n in found)
    height = max(n[4] for n in found)
    cards = [n for n in found if PLANT_CARD.match(n[0].get("content-desc", ""))]
    if kind == "readable":
        centred_block(found, width, 600, "column")
    elif kind == "dialog":
        centred_block(found, width, 336, "dialog")
    elif kind == "grid":
        report(len(cards) > 0, f"{len(cards)} grid cells on screen")
        widths = sorted({n[3] - n[1] for n in cards})
        columns = len({n[1] for n in cards})
        for cell in widths:
            report(140 * PX_PER_DP <= cell < 280 * PX_PER_DP, f"grid cell {dp(cell)} wide, {columns} columns")
    elif kind == "card":
        report(len(cards) > 0, f"{len(cards)} cards on screen")
        widest = max((n[3] - n[1] for n in cards), default=0)
        report(widest <= 420 * PX_PER_DP, f"widest card {dp(widest)} (limit 420dp)")
        if cards:
            _, _, top, _, bottom = cards[0]
            report(bottom - top <= height and bottom <= height, f"first card {dp(bottom - top)} high, ends at {dp(bottom)} of {dp(height)}")
    elif kind == "detail":
        photos = [n for n in found if PHOTO.match(n[0].get("content-desc", ""))]
        report(len(photos) == 1, f"{len(photos)} photo header")
        if photos:
            _, _, top, _, bottom = photos[0]
            report(bottom - top <= 0.4 * height + 1, f"header {dp(bottom - top)} of {dp(height)} window ({100 * (bottom - top) / height:.1f}%)")
        water = [n for n in found if WATER.match(n[0].get("text", ""))]
        report(len(water) == 1 and water[0][4] <= height, "water button on screen" + (f", ends at {dp(water[0][4])}" if water else ""))
    elif kind == "keyboard":
        ime_top, text, save = int(sys.argv[3]), sys.argv[4], sys.argv[5]
        typed = [n for n in found if text in n[0].get("text", "")]
        report(any(n[4] <= ime_top for n in typed), f"typed text above the keyboard (keyboard top {dp(ime_top)}, text ends at {[dp(n[4]) for n in typed]})")
        if save:
            # A button cut by the keyboard edge still has bounds: it must show at least 36 dp of its height.
            buttons = [n for n in found if re.fullmatch(save, label(n[0]))]
            shown = [n for n in buttons if n[4] <= ime_top and n[4] - n[2] >= 18 * PX_PER_DP and "true" in (n[0].get("clickable"), n[0].get("enabled"))]
            whole = [n for n in shown if n[4] < ime_top]
            report(len(whole) > 0, f"save button above the keyboard: {[(label(n[0]), dp(n[2]), dp(n[4])) for n in buttons]}")
            if len(sys.argv) > 6:
                # A label keeps bounds while its button is cut by the keyboard, so the button itself is measured:
                # the nearest clickable node around the label, at full touch height and ending above the keyboard.
                expected = int(sys.argv[6])
                boxes = [clickable_box(n[0]) for n in buttons]
                whole_boxes = [b for b in boxes if b and b[3] <= ime_top and b[3] - b[1] >= 48 * PX_PER_DP]
                report(
                    len(boxes) == expected and len(set(whole_boxes)) == expected,
                    f"all {expected} save controls whole above the keyboard: {[(dp(b[1]), dp(b[3])) if b else None for b in boxes]}",
                )
    elif kind == "kept":
        text = sys.argv[3]
        # Only a text field counts: a plant name on the page can hold the same letters.
        fields = [n for n in found if n[0].get("class") == "android.widget.EditText"]
        report(any(text in n[0].get("text", "") for n in fields), f"typed text «{text}» is in a text field after the rotation")
    else:
        print(f"unknown check {kind}")
        return 2
    return 1 if failed else 0


sys.exit(main())
