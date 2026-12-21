#!/usr/bin/env python3
"""يقرا «dumpsys window windows» ويطبع وسط نافذة بعنوان معيّن (زر رسائلي فوق المكالمة) لو ظاهرة."""
import re
import sys

title = sys.argv[1]
text = sys.stdin.read()
for block in re.split(r"\n\s*Window #\d+ ", text):
    if title not in block.split("\n", 1)[0]:
        continue
    m = re.search(r"(?:mFrame|\bframe)=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
    vis = any(k in block for k in ("isVisible=true", "isOnScreen=true", "mHasSurface=true"))
    sys.stderr.write("overlay window found: frame=%s visible=%s\n" % (m.group(0) if m else None, vis))
    if m and vis:
        l, t, r, b = map(int, m.groups())
        if r > l and b > t:
            print((l + r) // 2, (t + b) // 2)
            sys.exit(0)
sys.exit(1)
