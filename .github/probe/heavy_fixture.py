#!/usr/bin/env python3
"""Appends two image-heavy adaptive fixtures to the vendored fixture file.

Both carry the same 30 inline transparent PNGs; the first keeps the server stylesheet's
logo halo (a drop-shadow filter on images), the second drops that rule, so a scroll through
each shows what the filter costs on its own.
"""
import base64
import json
import re
import struct
import sys
import zlib

PATH = sys.argv[1]
W, H = 480, 200


def png(rgba: bytes, w: int, h: int) -> bytes:
    """Encodes raw RGBA rows as a PNG."""
    raw = b"".join(b"\x00" + rgba[y * w * 4:(y + 1) * w * 4] for y in range(h))

    def chunk(tag: bytes, data: bytes) -> bytes:
        """One PNG chunk with its length and checksum."""
        body = tag + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 6)) + chunk(b"IEND", b""))


def logo(seed: int) -> bytes:
    """Dark rounded shapes and a ring on a transparent background, the kind of logo a halo is for."""
    px = bytearray(W * H * 4)
    cx, cy = 90 + (seed * 7) % 40, H // 2
    for y in range(H):
        for x in range(W):
            i = (y * W + x) * 4
            d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
            ring = 48 <= d <= 70
            bar = 190 <= x <= 430 and 70 + (seed % 5) * 4 <= y <= 98 + (seed % 5) * 4
            bar2 = 190 <= x <= 360 and 118 <= y <= 136
            if ring or bar or bar2:
                shade = 20 + (x * 40) // W
                px[i:i + 4] = bytes((shade, shade, 40 + seed * 3 % 60, 255))
    return png(bytes(px), W, H)


def main() -> None:
    """Rewrites the fixture file with the two image-heavy mails added."""
    fixtures = json.load(open(PATH))
    first = fixtures[0]["body_html"]
    head = first[:first.index('<div class="mv-body">') + len('<div class="mv-body">')]
    halo = re.search(r":where\(\.mv-root\) img\{filter:[^}]*\}", head).group(0)
    rows = []
    for n in range(30):
        data = base64.b64encode(logo(n)).decode()
        rows.append(f'<p style="margin:12px 0 4px">Partner {n + 1}</p>'
                    f'<img src="data:image/png;base64,{data}" width="{W}" height="{H}" alt="Partner {n + 1}">')
    body = "".join(rows) + "</div></div>"
    fixtures.append({"name": "image-heavy-halo", "about": "Thirty transparent logos, halo filter on",
                     "body_html": head + body})
    fixtures.append({"name": "image-heavy-control", "about": "Thirty transparent logos, no halo filter",
                     "body_html": head.replace(halo, "") + body})
    json.dump(fixtures, open(PATH, "w"))


main()
