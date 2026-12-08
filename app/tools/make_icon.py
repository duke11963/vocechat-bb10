#!/usr/bin/env python3
"""Generate res/drawable/icon.png (96x96 RGBA) without external libraries."""
import os
import struct
import zlib

W = H = 96
SS = 4                 # supersampling
BG = (31, 111, 139)    # teal
FG = (255, 255, 255)


def inside_round_rect(x, y, x0, y0, x1, y1, r):
    if x < x0 or x > x1 or y < y0 or y > y1:
        return False
    cx = min(max(x, x0 + r), x1 - r)
    cy = min(max(y, y0 + r), y1 - r)
    return (x - cx) ** 2 + (y - cy) ** 2 <= r * r


def inside_circle(x, y, cx, cy, r):
    return (x - cx) ** 2 + (y - cy) ** 2 <= r * r


def inside_triangle(x, y, ax, ay, bx, by, cx, cy):
    d1 = (x - bx) * (ay - by) - (ax - bx) * (y - by)
    d2 = (x - cx) * (by - cy) - (bx - cx) * (y - cy)
    d3 = (x - ax) * (cy - ay) - (cx - ax) * (y - ay)
    has_neg = d1 < 0 or d2 < 0 or d3 < 0
    has_pos = d1 > 0 or d2 > 0 or d3 > 0
    return not (has_neg and has_pos)


def pixel(x, y):
    if not inside_round_rect(x, y, 4, 4, 92, 92, 20):
        return (0, 0, 0, 0)
    if inside_round_rect(x, y, 18, 20, 78, 60, 12):
        for cx in (34, 48, 62):
            if inside_circle(x, y, cx, 40, 4.2):
                return BG + (255,)
        return FG + (255,)
    if inside_triangle(x, y, 28, 58, 46, 58, 28, 76):
        return FG + (255,)
    return BG + (255,)


def main():
    rows = []
    for oy in range(H):
        row = bytearray()
        for ox in range(W):
            r = g = b = a = 0
            for sy in range(SS):
                for sx in range(SS):
                    pr, pg, pb, pa = pixel(
                        ox + (sx + 0.5) / SS, oy + (sy + 0.5) / SS)
                    r += pr
                    g += pg
                    b += pb
                    a += pa
            n = SS * SS
            row += bytes((r // n, g // n, b // n, a // n))
        rows.append(b'\x00' + bytes(row))

    raw = b''.join(rows)

    def chunk(tag, data):
        return (struct.pack('>I', len(data)) + tag + data
                + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff))

    png = (b'\x89PNG\r\n\x1a\n'
           + chunk(b'IHDR', struct.pack('>IIBBBBB', W, H, 8, 6, 0, 0, 0))
           + chunk(b'IDAT', zlib.compress(raw, 9))
           + chunk(b'IEND', b''))
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..',
                       'res', 'drawable', 'icon.png')
    with open(out, 'wb') as f:
        f.write(png)
    print('wrote ' + os.path.normpath(out) + ' (%d bytes)' % len(png))


if __name__ == '__main__':
    main()
