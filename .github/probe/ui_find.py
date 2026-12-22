#!/usr/bin/env python3
"""Prints the centre of the first node of a uiautomator dump whose text or content description matches."""
import re
import sys
import xml.etree.ElementTree as ET


def centre(xml_path: str, wanted: str) -> str:
    """Returns "x y" for the first node whose text or description equals `wanted`, or an empty string."""
    for node in ET.parse(xml_path).iter("node"):
        if wanted in (node.get("text"), node.get("content-desc")):
            left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
            return f"{(left + right) // 2} {(top + bottom) // 2}"
    return ""


if __name__ == "__main__":
    print(centre(sys.argv[1], sys.argv[2]))
