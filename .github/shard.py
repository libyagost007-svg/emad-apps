#!/usr/bin/env python3
"""تقسيم الاختبارات على المحاكيات قطع متتالية بنفس ترتيب التشغيل الكامل (الاسم تصاعدي)،
عشان كل اختبار يجي بعد نفس اللي قبله زي ما يصير في التشغيل الكامل.
shard.py <dry-run-output> <shards> <index>  -> يطبع class#method,class#method,..."""
import re, sys
txt, n, i = open(sys.argv[1]).read(), int(sys.argv[2]), int(sys.argv[3])
tests, cls = [], None
for l in txt.splitlines():
    m = re.match(r"INSTRUMENTATION_STATUS: class=(\S+)", l)
    if m: cls = m.group(1); continue
    m = re.match(r"INSTRUMENTATION_STATUS: test=(\S+)", l)
    if m and cls and (cls, m.group(1)) not in tests: tests.append((cls, m.group(1)))
classes = []
for c, _ in tests:
    if c not in classes: classes.append(c)
order = [t for c in classes for t in sorted((x for x in tests if x[0] == c), key=lambda x: x[1])]
size = -(-len(order) // n)
part = order[i * size:(i + 1) * size]
sys.stderr.write(f"part {i} of {n}: {len(part)} of {len(order)} tests: {part[0][1] if part else '-'} .. {part[-1][1] if part else '-'}\n")
print(",".join(f"{c}#{t}" for c, t in part))
