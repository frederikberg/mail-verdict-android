#!/usr/bin/env python3
"""Reads a uiautomator dump: where a labelled node is, whether one exists, where a switch beside a label is.

Usage: ui_find.py <dump.xml> centre|has|switch <label>
"""
import re
import sys
import xml.etree.ElementTree as ET
from typing import Iterator


def nodes(path: str) -> Iterator[tuple[ET.Element, tuple[int, int, int, int]]]:
    """Yields each node with its bounds as (left, top, right, bottom)."""
    for node in ET.parse(path).iter("node"):
        bounds = re.findall(r"\d+", node.get("bounds", ""))
        if len(bounds) == 4:
            left, top, right, bottom = map(int, bounds)
            yield node, (left, top, right, bottom)


def labelled(path: str, label: str) -> tuple[int, int, int, int] | None:
    """Bounds of the first node whose text or content description equals `label`."""
    for node, bounds in nodes(path):
        if label in (node.get("text"), node.get("content-desc")):
            return bounds
    return None


def main() -> None:
    """Prints "x y" (centre, switch) or 1 (has); prints nothing when there is no match."""
    path, mode, label = sys.argv[1:4]
    found = labelled(path, label)
    if found is None:
        return
    left, top, right, bottom = found
    if mode == "has":
        print(1)
    elif mode == "centre":
        print((left + right) // 2, (top + bottom) // 2)
    else:
        middle = (top + bottom) // 2
        for node, (l, t, r, b) in nodes(path):
            if node.get("checkable") == "true" and node.get("clickable") == "true" and l >= 800 \
                    and abs((t + b) // 2 - middle) < 200:
                print((l + r) // 2, (t + b) // 2)
                return


main()
