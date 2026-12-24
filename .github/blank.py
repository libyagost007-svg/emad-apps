#!/usr/bin/env python3
"""منطقة من لقطة شاشة خام (adb exec-out screencap بدون -p) فاضية ولا لا.
blank.py FILE x0 y0 x1 y1 MIN  -> يطبع نسبة النقاط اللي تختلف عن لون المنطقة الغالب، ويرجع 1 لو أقل من MIN."""
import sys, collections
f, x0, y0, x1, y1, mn = sys.argv[1], *map(int, sys.argv[2:6]), float(sys.argv[6])
b = open(f, 'rb').read()
w = int.from_bytes(b[0:4], 'little'); h = int.from_bytes(b[4:8], 'little')
hdr = len(b) - w * h * 4
if hdr not in (12, 16):
    print("bad screencap", w, h, len(b)); sys.exit(2)
x0, x1 = max(0, x0), min(w, x1); y0, y1 = max(0, y0), min(h, y1)
cnt = collections.Counter(); px = []
for y in range(y0, y1, 3):
    row = hdr + (y * w) * 4
    for x in range(x0, x1, 3):
        p = b[row + x * 4: row + x * 4 + 3]
        px.append(p); cnt[p] += 1
if not px:
    print("empty region"); sys.exit(2)
bg = cnt.most_common(1)[0][0]
def far(p): return sum(abs(p[i] - bg[i]) for i in range(3)) > 40
frac = sum(1 for p in px if far(p)) / len(px)
print(f"region {x0},{y0}-{x1},{y1}: {frac:.3f} not background")
sys.exit(0 if frac >= mn else 1)
