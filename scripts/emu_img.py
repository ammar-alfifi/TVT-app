#!/usr/bin/env python3
"""Pixel tools for emulator screenshots (no eyes required).

  compare A.png B.png [--threshold N] [--out PATH]

Prints how much of the screen changed, the bounding box of the change, and writes a
highlighted diff image. Exit status: 0 = changed, 1 = identical, 2 = error.
Use it to prove that a gesture/undo/theme actually moved pixels when the agent cannot
view images, then hand the PNG paths to the human.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from PIL import Image, ImageChops


def compare(a_path: str, b_path: str, threshold: int, out_path: str | None,
            ignore: tuple[int, int, int, int]) -> int:
    a = Image.open(a_path).convert("RGB")
    b = Image.open(b_path).convert("RGB")
    if a.size != b.size:
        print(f"error: size mismatch {a.size} vs {b.size}", file=sys.stderr)
        return 2

    width, height = a.size
    left, top, right, bottom = ignore
    box_crop = (left, top, width - right, height - bottom)
    if box_crop[2] <= box_crop[0] or box_crop[3] <= box_crop[1]:
        print(f"error: ignore margins leave nothing to compare ({ignore})", file=sys.stderr)
        return 2
    area = a.crop(box_crop)
    diff = ImageChops.difference(area, b.crop(box_crop))
    # Collapse to a grayscale map: a pixel counts as changed if any channel moved by > threshold.
    changed = diff.convert("L").point(lambda value: 255 if value > threshold else 0)
    box = changed.getbbox()
    total = (box_crop[2] - box_crop[0]) * (box_crop[3] - box_crop[1])
    if box is None:
        print("IDENTICAL")
        return 1

    histogram = changed.histogram()
    changed_pixels = histogram[255] if len(histogram) > 255 else 0
    percent = 100.0 * changed_pixels / total
    # Report the box in full-screen coordinates.
    full = (box[0] + box_crop[0], box[1] + box_crop[1],
            box[2] + box_crop[0], box[3] + box_crop[1])

    print(f"changed: {percent:.2f}% of {total} px (threshold {threshold})")
    print(f"bbox: {full[0]},{full[1]} {full[2]},{full[3]}")

    if out_path:
        highlight = a.copy()
        red = Image.new("RGB", a.size, (255, 0, 0))
        mask = Image.new("L", a.size, 0)
        mask.paste(changed, (box_crop[0], box_crop[1]))
        highlight.paste(red, (0, 0), mask)
        Path(out_path).parent.mkdir(parents=True, exist_ok=True)
        highlight.save(out_path)
        print(f"diff-image: {out_path}")
    return 0


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    p = sub.add_parser("compare", help="compare two screenshots")
    p.add_argument("a")
    p.add_argument("b")
    p.add_argument("--threshold", type=int, default=8, help="per-channel delta that counts (0-255)")
    p.add_argument("--out", help="write a red-highlighted diff image here")
    p.add_argument("--ignore-top", type=int, default=0, help="skip N rows at the top (status bar)")
    p.add_argument("--ignore-bottom", type=int, default=0, help="skip N rows at the bottom (nav bar)")
    p.add_argument("--ignore-left", type=int, default=0, help="skip N columns on the left")
    p.add_argument("--ignore-right", type=int, default=0, help="skip N columns on the right")
    args = parser.parse_args(argv)
    if args.command == "compare":
        ignore = (args.ignore_left, args.ignore_top, args.ignore_right, args.ignore_bottom)
        return compare(args.a, args.b, args.threshold, args.out, ignore)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
