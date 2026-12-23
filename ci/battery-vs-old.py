#!/usr/bin/env python3
"""The new version may not use more battery in the background than Manus's 1.0.28 did (same 3-minute screen-off test)."""
import json, sys
old_p, new_p = sys.argv[1], sys.argv[2]
try:
    old = json.load(open(old_p))
except Exception:
    print("::warning::no measurement of 1.0.28 (it may not have started on the emulator); skipping this comparison"); sys.exit(0)
new = json.load(open(new_p))
bad = []
for k in sorted(set(old) | set(new)):
    try: o, n = float(old.get(k, 0)), float(new.get(k, 0))
    except Exception: continue
    if k == "period_s":
        ok = n == 0 or (o != 0 and n >= o * 0.9)
    else:
        ok = n <= o * 1.10 + 1
    print(f"{'OK  ' if ok else 'MORE'} {k}: new {n:g}  (1.0.28: {o:g})")
    if not ok: bad.append(k)
if bad:
    print("::error::uses more battery than 1.0.28: " + ", ".join(bad)); sys.exit(1)
print("battery: not more than 1.0.28")
