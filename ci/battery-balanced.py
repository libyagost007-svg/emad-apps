#!/usr/bin/env python3
"""New version against the released one, both measured twice on every machine in mirrored order (ci/battery-balanced.sh).
args: <samples dir> <name of the released version>
CPU: more = over by more than 10% in all the readings together AND on at least 4 of the 6 machines. One machine alone swings by a quarter either way
(the same two files read 0.76 to 1.20 on eight machines, 2026-12-24).
Wakeups, alarms, jobs and services: any lasting increase fails, they do not swing."""
import glob, json, statistics as st, sys
d, name = sys.argv[1:3]
ms = []
for p in sorted(glob.glob(d + "/*")):
    r = {k: [json.load(open(f)) for f in sorted(glob.glob(f"{p}/{k}-*.json"))] for k in "PN"}
    if len(r["P"]) == 2 and len(r["N"]) == 2: ms.append(r)
if len(ms) < 6: print(f"::error::only {len(ms)} of 6 machines"); sys.exit(1)
def total(r, k, key): return sum(float(x.get(key, 0)) for x in r[k])
bad = []
P, N = sum(total(r, "P", "cpu_ms") for r in ms), sum(total(r, "N", "cpu_ms") for r in ms)
ratios = [total(r, "N", "cpu_ms") / max(1, total(r, "P", "cpu_ms")) for r in ms]
over = sum(x > 1.10 for x in ratios)
print(f"cpu_ms mean: new {N / len(ms) / 2:.0f}, {name} {P / len(ms) / 2:.0f}, ratio {N / P:.2f}; machines {[round(x, 2) for x in ratios]}, over 10% on {over} of {len(ms)}")
if N > P * 1.10 and over >= 4: bad.append("cpu_ms")
for key in ("wakeups", "alarms", "jobs", "sched_jobs", "fg"):
    p, n = (st.median(float(x.get(key, 0)) for r in ms for x in r[k]) for k in "PN")
    print(f"{key} median: new {n:g}, {name} {p:g}")
    if n > p: bad.append(key)
if bad: print(f"::error::uses more battery than {name}: " + ", ".join(bad)); sys.exit(1)
print("battery: not more than " + name)
