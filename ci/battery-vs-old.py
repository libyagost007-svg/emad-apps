#!/usr/bin/env python3
"""The new version may not use more battery in the background than an older one measured on the same machines (same 3-minute screen-off test).
args: <older>.json battery.json <samples dir> <name of the older version>
More = the median is over by more than 10% and at least 4 of the 5 machines say so too. One machine alone proves nothing:
the same 1.0.28 file read 244, 388 and 1859 ms on three machines in one run (2026-12-24)."""
import glob, json, sys
old_p, new_p, d, name = sys.argv[1:5]
try: old = json.load(open(old_p))
except Exception: print("::error::no measurement of " + name); sys.exit(1)
new = json.load(open(new_p))
pairs = [(json.load(open(p + "/" + old_p)), json.load(open(p + "/battery.json"))) for p in sorted(glob.glob(d + "/*"))]
if len(pairs) < 5: print("::error::fewer than 5 machines"); sys.exit(1)
def more(k, o, n):
    try: o, n = float(o.get(k, 0)), float(n.get(k, 0))
    except Exception: return False
    return (n != 0 and (o == 0 or n < o * 0.9)) if k == "period_s" else n > o * 1.10 + 1
bad = []
for k in sorted(set(old) | set(new)):
    if not isinstance(new.get(k, 0), (int, float)): continue
    m = sum(more(k, o, n) for o, n in pairs)
    b = more(k, old, new) and m >= 4
    print(f"{'MORE' if b else 'OK  '} {k}: new {new.get(k, 0):g}  ({name}: {old.get(k, 0):g}), more on {m} of {len(pairs)} machines")
    if b: bad.append(k)
if bad: print("::error::uses more battery than " + name + ": " + ", ".join(bad)); sys.exit(1)
print("battery: not more than " + name)
