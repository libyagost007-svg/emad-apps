#!/usr/bin/env python3
"""ملخص اختبارات الجهاز من مخرجات `am instrument -r` (جزء واحد من الأجزاء). يفشل لو فيه اختبار فشل ولا ما اشتغلش ولا اختبار."""
import re, sys

txt = open(sys.argv[1], encoding="utf-8", errors="replace").read()
cur, results, stack = {}, [], {}
key = None
for line in txt.splitlines():
    m = re.match(r"INSTRUMENTATION_STATUS: (\w+)=(.*)", line)
    if m:
        key = m.group(1)
        cur[key] = m.group(2)
        continue
    m = re.match(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
    if m:
        code = int(m.group(1))
        if "note" in cur:
            print("NOTE " + cur["note"])
        elif code != 1:
            results.append((cur.get("class", "?").split(".")[-1], cur.get("test", "?"), code, cur.get("stack", "")))
        cur, key = {}, None
        continue
    if line.startswith("INSTRUMENTATION_"):
        key = None
        continue
    if key == "stack":
        cur["stack"] = cur.get("stack", "") + "\n" + line

ok = [r for r in results if r[2] == 0]
bad = [r for r in results if r[2] in (-1, -2)]
skip = [r for r in results if r[2] in (-3, -4)]
for c, t, code, st in results:
    print(("PASS " if code == 0 else "SKIP " if code in (-3, -4) else "FAIL ") + c + "." + t)
    if code in (-1, -2):
        print("   " + "\n   ".join(st.strip().splitlines()[:14]))
crash = "Process crashed" in txt or "INSTRUMENTATION_FAILED" in txt
print(f"DEVICE {len(results)} tests, {len(ok)} passed, {len(bad)} failed, {len(skip)} skipped" + (" (crash)" if crash else ""))
if bad or crash or not results:
    if not results: print(txt[-3000:])
    sys.exit(1)
