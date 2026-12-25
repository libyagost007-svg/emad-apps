#!/usr/bin/env python3
"""منطقة من لقطة شاشة خام (adb exec-out screencap بدون -p) فاضية ولا لا.
blank.py FILE x0 y0 x1 y1 MIN [--differs REST MIN2]
 - لازم MIN على الأقل من النقاط تختلف عن لون المنطقة الغالب (مش فاضية)،
 - ومع --differs: لازم MIN2 على الأقل من النقاط تختلف عن نفس المنطقة في لقطة REST (يعني الصفحة فعلاً تحركت).
 - ومع --same REST MAX: لازم MAX على الأكثر من النقاط تختلف عن لقطة REST (يعني المنطقة ما تحركتش)."""
import sys, collections
def load(f):
    b = open(f, 'rb').read()
    w = int.from_bytes(b[0:4], 'little'); h = int.from_bytes(b[4:8], 'little')
    hdr = len(b) - w * h * 4
    if hdr not in (12, 16):
        print("bad screencap", f, w, h, len(b)); sys.exit(2)
    return b, w, h, hdr
f, x0, y0, x1, y1, mn = sys.argv[1], *map(int, sys.argv[2:6]), float(sys.argv[6])
b, w, h, hdr = load(f)
x0, x1 = max(0, x0), min(w, x1); y0, y1 = max(0, y0), min(h, y1)
def pixels(buf, hd):
    out = []
    for y in range(y0, y1, 3):
        row = hd + (y * w) * 4
        for x in range(x0, x1, 3):
            out.append(buf[row + x * 4: row + x * 4 + 3])
    return out
px = pixels(b, hdr)
if not px:
    print("empty region"); sys.exit(2)
bg = collections.Counter(px).most_common(1)[0][0]
def far(p, q): return sum(abs(p[i] - q[i]) for i in range(3)) > 40
frac = sum(1 for p in px if far(p, bg)) / len(px)
print(f"region {x0},{y0}-{x1},{y1}: {frac:.3f} not background")
ok = frac >= mn
if "--differs" in sys.argv:
    i = sys.argv.index("--differs"); rest, mn2 = sys.argv[i + 1], float(sys.argv[i + 2])
    rb, rw, rh, rhdr = load(rest)
    if (rw, rh) != (w, h):
        print("rest size differs"); sys.exit(2)
    rp = pixels(rb, rhdr)
    diff = sum(1 for p, q in zip(px, rp) if far(p, q)) / len(px)
    print(f"region changed from rest: {diff:.3f}")
    ok = ok and diff >= mn2
if "--same" in sys.argv:
    i = sys.argv.index("--same"); rest, mx = sys.argv[i + 1], float(sys.argv[i + 2])
    rb, rw, rh, rhdr = load(rest)
    if (rw, rh) != (w, h):
        print("rest size differs"); sys.exit(2)
    rp = pixels(rb, rhdr)
    diff = sum(1 for p, q in zip(px, rp) if far(p, q)) / len(px)
    print(f"region changed from rest: {diff:.3f} (max {mx})")
    ok = ok and diff <= mx
sys.exit(0 if ok else 1)
