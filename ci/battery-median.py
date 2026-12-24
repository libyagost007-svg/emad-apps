#!/usr/bin/env python3
"""Median of the battery readings taken side by side on several machines -> battery-old.json, battery-prev.json and battery.json. Needs all of them."""
import glob, json, statistics, sys
d = sys.argv[1]
for name in ("battery-old.json", "battery-prev.json", "battery.json"):
    runs = [json.load(open(p)) for p in sorted(glob.glob(f"{d}/*/{name}"))]
    if len(runs) < 5: print(f"::error::only {len(runs)} of 5 readings for {name}"); sys.exit(1)
    out = dict(runs[0])
    for k in runs[0]:
        v = [r.get(k) for r in runs]
        if all(isinstance(x, (int, float)) and not isinstance(x, bool) for x in v): out[k] = statistics.median(v); print(f"{name} {k}: {v} -> {out[k]:g}")
    json.dump(out, open(name, "w"))
