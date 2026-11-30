#!/usr/bin/env python3
"""Inspect and query a `uiautomator dump` XML file.

Subcommands:
  list   FILE [--json] [--texts]   print nodes worth seeing (text/desc/id/clickable)
  locate FILE --text T | --desc D | --id ID [--index N] [--exact]
                                   print "x y" of the best tap point for a target
  sides  FILE [--assert-side LABEL=L|R]
                                   which side of the screen each label sits on: RTL evidence
                                   that can be asserted instead of eyeballed
  focus  FILE                      tap point of the focused text field; exit 1 when none is

Arabic is matched with diacritics/tatweel stripped and alef/ya/ta-marbuta folded,
so "تخطي" finds "تخطّي" and vice versa.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import unicodedata
import xml.etree.ElementTree as ET

BOUNDS_RE = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")

# Harakat, tatweel, superscript alef.
_AR_NOISE = re.compile(r"[\u0610-\u061A\u064B-\u065F\u0670\u0640]")
_FOLD = str.maketrans({
    "أ": "ا", "إ": "ا", "آ": "ا", "ٱ": "ا",
    "ى": "ي", "ئ": "ي", "ؤ": "و", "ة": "ه",
})


def norm(value: str) -> str:
    value = _AR_NOISE.sub("", value)
    value = unicodedata.normalize("NFKC", value).translate(_FOLD)
    return value.strip().casefold()


class Node:
    __slots__ = (
        "text", "desc", "rid", "cls", "bounds", "clickable", "scrollable",
        "enabled", "selected", "checked", "focusable", "focused", "depth", "parent", "order",
    )

    def __init__(self, attrs: dict[str, str], depth: int, order: int, parent: "Node | None"):
        self.text = attrs.get("text", "")
        self.desc = attrs.get("content-desc", "")
        self.rid = attrs.get("resource-id", "")
        self.cls = attrs.get("class", "")
        self.bounds = _parse_bounds(attrs.get("bounds", ""))
        self.clickable = attrs.get("clickable") == "true"
        self.scrollable = attrs.get("scrollable") == "true"
        self.enabled = attrs.get("enabled") != "false"
        self.selected = attrs.get("selected") == "true"
        self.checked = attrs.get("checked") == "true"
        self.focusable = attrs.get("focusable") == "true"
        self.focused = attrs.get("focused") == "true"
        self.depth = depth
        self.parent = parent
        self.order = order

    @property
    def center(self) -> tuple[int, int] | None:
        if not self.bounds:
            return None
        left, top, right, bottom = self.bounds
        if right <= left or bottom <= top:
            return None
        return ((left + right) // 2, (top + bottom) // 2)

    @property
    def labels(self) -> list[str]:
        return [v for v in (self.text, self.desc) if v]

    def describe(self) -> str:
        x, y = self.center or (0, 0)
        bounds = "[%d,%d][%d,%d]" % self.bounds if self.bounds else "?"
        parts = [f"@({x},{y})", f"bounds={bounds}", self.cls.rsplit('.', 1)[-1]]
        if self.text:
            parts.append(f"text={json.dumps(self.text, ensure_ascii=False)}")
        if self.desc:
            parts.append(f"desc={json.dumps(self.desc, ensure_ascii=False)}")
        if self.rid:
            parts.append(f"id={self.rid}")
        flags = [name for name, on in (
            ("clickable", self.clickable), ("scrollable", self.scrollable),
            ("selected", self.selected), ("checked", self.checked),
            ("disabled", not self.enabled),
        ) if on]
        if flags:
            parts.append("[" + ",".join(flags) + "]")
        return " ".join(parts)


def _parse_bounds(value: str) -> tuple[int, int, int, int] | None:
    match = BOUNDS_RE.search(value or "")
    return tuple(int(v) for v in match.groups()) if match else None


def load(path: str) -> list[Node]:
    root = ET.parse(path).getroot()
    nodes: list[Node] = []

    def walk(elem: ET.Element, depth: int, parent: Node | None) -> None:
        for child in elem:
            if child.tag == "node":
                node = Node(child.attrib, depth, len(nodes), parent)
                nodes.append(node)
                walk(child, depth + 1, node)
            else:
                walk(child, depth, parent)

    walk(root, 0, None)
    return nodes


def visible(node: Node) -> bool:
    return bool(node.labels or node.rid or node.clickable or node.scrollable
                or node.selected or "EditText" in node.cls)


def cmd_list(args: argparse.Namespace) -> int:
    nodes = load(args.file)
    if args.texts:
        seen: set[str] = set()
        for node in nodes:
            for label in node.labels:
                if label not in seen:
                    seen.add(label)
                    print(label)
        return 0
    if args.json:
        payload = [
            {
                "text": n.text, "desc": n.desc, "id": n.rid, "class": n.cls,
                "bounds": n.bounds, "center": n.center, "clickable": n.clickable,
                "scrollable": n.scrollable, "enabled": n.enabled,
                "selected": n.selected, "checked": n.checked,
            }
            for n in nodes if visible(n)
        ]
        print(json.dumps(payload, ensure_ascii=False, indent=2))
        return 0
    shown = 0
    for node in nodes:
        if visible(node):
            print(f"{'  ' * node.depth}{node.describe()}")
            shown += 1
    if shown == 0:
        print("# no visible nodes (screen may still be animating; retry)", file=sys.stderr)
        return 2
    return 0


def clickable_ancestor(node: Node) -> Node | None:
    current: Node | None = node
    while current is not None:
        if (current.clickable or current.focusable) and current.center:
            return current
        current = current.parent
    return None


def tap_point(node: Node) -> tuple[int, int] | None:
    """Prefer the nearest clickable ancestor; text nodes alone are often not tappable."""
    ancestor = clickable_ancestor(node)
    return ancestor.center if ancestor else node.center


def cmd_locate(args: argparse.Namespace) -> int:
    nodes = load(args.file)
    wanted = norm(args.text) if args.text is not None else None
    wanted_desc = norm(args.desc) if args.desc is not None else None
    rid = args.id.casefold() if args.id else None

    def text_hit(node: Node) -> int:
        # 2 = exact text/desc, 1 = substring, 0 = no match
        if wanted is not None:
            values = [norm(v) for v in node.labels]
            if wanted in values:
                return 2
            if not args.exact and any(wanted in v for v in values):
                return 1
            return 0
        if wanted_desc is not None:
            value = norm(node.desc)
            if value == wanted_desc:
                return 2
            if not args.exact and value and wanted_desc in value:
                return 1
            return 0
        return 2

    matches: list[tuple[int, Node]] = []
    for node in nodes:
        if rid and rid not in node.rid.casefold():
            continue
        score = text_hit(node)
        if score and tap_point(node):
            # Same label can appear in a header and in a clickable tab; prefer the
            # one a finger can actually hit, then keep exact matches ahead of partials.
            composite = score * 2 + (1 if clickable_ancestor(node) else 0)
            matches.append((composite, node))

    if not matches:
        # Exact matches first everywhere, then substring matches.
        print("emu_ui: no match", file=sys.stderr)
        labels = []
        for node in nodes:
            for label in node.labels:
                if label not in labels:
                    labels.append(label)
        if labels:
            preview = " | ".join(labels[:25])
            print(f"emu_ui: visible text: {preview}", file=sys.stderr)
        return 1

    # Best first (clickable ancestor, then exact over substring); stable for document order.
    matches.sort(key=lambda pair: -pair[0])
    if len(matches) > 1:
        print(f"emu_ui: {len(matches)} matches (best first; --index N picks one)", file=sys.stderr)
        for index, (_, node) in enumerate(matches):
            marker = "*" if index == args.index else " "
            print(f"emu_ui: {marker}[{index}] {node.describe()}", file=sys.stderr)
    if args.index >= len(matches):
        print(f"emu_ui: index {args.index} out of range (0..{len(matches) - 1})", file=sys.stderr)
        return 1
    point = tap_point(matches[args.index][1])
    if point is None:
        print("emu_ui: matched node has no usable bounds", file=sys.stderr)
        return 1
    print(f"{point[0]} {point[1]}")
    return 0


def cmd_focus(args: argparse.Namespace) -> int:
    """Is a text field focused? Broadcast typing goes nowhere silently when none is."""
    nodes = load(args.file)
    for node in nodes:
        if "EditText" in node.cls and node.focused:
            print(node.center[0] if node.center else "?", node.center[1] if node.center else "?")
            print(f"emu_ui: focused field: {node.text or '<empty>'}", file=sys.stderr)
            return 0
    print("emu_ui: no focused text field (tap the field first)", file=sys.stderr)
    return 1


def cmd_sides(args: argparse.Namespace) -> int:
    """Where each label sits horizontally: the cheapest numeric proof of RTL mirroring."""
    nodes = load(args.file)
    widths = [n.bounds[2] for n in nodes if n.bounds]
    if not widths:
        print("emu_ui: no bounds in this dump", file=sys.stderr)
        return 1
    middle = max(widths) / 2
    found: dict[str, str] = {}
    shown = 0
    for node in nodes:
        if not visible(node) or not node.center:
            continue
        x = node.center[0]
        # A band around the centre would be "neither"; keeping it binary suits nav bars/toolbars.
        side = "R" if x > middle else "L"
        for label in node.labels:
            found.setdefault(norm(label), side)
            print(f"{side}  x={x:<5} {label}")
            shown += 1
    if shown == 0:
        print("emu_ui: no labelled nodes (retry after the screen settles)", file=sys.stderr)
        return 2
    failures = 0
    for assertion in args.assert_side:
        label, _, want = assertion.rpartition("=")
        want = want.strip().upper()
        if not label or want not in ("L", "R"):
            print(f"emu_ui: bad assertion '{assertion}' (expected LABEL=L|R)", file=sys.stderr)
            failures += 1
            continue
        got = found.get(norm(label))
        if got is None:
            print(f"FAIL '{label}' is not on screen", file=sys.stderr)
            failures += 1
        elif got != want:
            print(f"FAIL '{label}' is on the {got} side, expected {want}", file=sys.stderr)
            failures += 1
        else:
            print(f"ok   '{label}' is on the {got} side", file=sys.stderr)
    if failures:
        return 1
    if args.assert_side:
        print(f"sides OK ({len(args.assert_side)} assertions)")
    return 0


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)

    p_list = sub.add_parser("list", help="print visible nodes")
    p_list.add_argument("file")
    p_list.add_argument("--json", action="store_true")
    p_list.add_argument("--texts", action="store_true", help="print labels only")
    p_list.set_defaults(func=cmd_list)

    p_locate = sub.add_parser("locate", help="print the tap point for a target")
    p_locate.add_argument("file")
    p_locate.add_argument("--text", help="match text or content-desc")
    p_locate.add_argument("--desc", help="match content-desc only")
    p_locate.add_argument("--id", help="resource-id suffix")
    p_locate.add_argument("--index", type=int, default=0, help="which match when several (0-based)")
    p_locate.add_argument("--exact", action="store_true", help="disable substring fallback")
    p_locate.set_defaults(func=cmd_locate)

    p_sides = sub.add_parser("sides", help="print which side of the screen each label sits on")
    p_sides.add_argument("file")
    p_sides.add_argument("--assert-side", action="append", default=[], metavar="LABEL=L|R",
                        help="assert a label's side; exits 1 when it does not hold")
    p_sides.set_defaults(func=cmd_sides)

    p_focus = sub.add_parser("focus", help="print the focused text field's tap point (exit 1 when none)")
    p_focus.add_argument("file")
    p_focus.set_defaults(func=cmd_focus)

    args = parser.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
