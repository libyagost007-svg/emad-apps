#!/usr/bin/env python3
"""يقرا «dumpsys window windows» ويطبع وسط نافذة بعنوان معيّن (زر رسائلي فوق المكالمة) لو ظاهرة فعلاً."""
import re
import sys

title = sys.argv[1]
text = sys.stdin.read()
for block in re.split(r"\n\s*Window #\d+ ", text):
    if title not in block.split("\n", 1)[0]:
        continue
    m = re.search(r"(?:mFrame|\bframe)=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", block)
    shown = ("isOnScreen=true" in block or "isVisible=true" in block)
    hidden = re.search(r"mPolicyVisibility=false|isVisible=false|isOnScreen=false|mLegacyPolicyVisibilityAfterAnim=false|mViewVisibility=0x8", block)
    flags = sorted(set(re.findall(r"\b(?:isOnScreen|isVisible|mPolicyVisibility|mHasSurface|mViewVisibility|mLegacyPolicyVisibilityAfterAnim)=\S+", block)))
    sys.stderr.write("overlay window: frame=%s shown=%s hidden=%s %s\n" % (m.group(0) if m else None, shown, bool(hidden), " ".join(flags)))
    if m and shown and not hidden:
        l, t, r, b = map(int, m.groups())
        if r > l and b > t:
            print((l + r) // 2, (t + b) // 2)
            sys.exit(0)
sys.exit(1)
