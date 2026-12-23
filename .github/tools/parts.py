#!/usr/bin/env python3
"""يقسم الاختبارات على كم محاكي، قطع متتالية بنفس ترتيب التشغيل الكامل (من التشغيل الجاف للمشغّل نفسه)،
عشان كل اختبار يجي بعد نفس اللي قبله زي التشغيل الكامل، وما فيش اختبار يطيح من القسمة.
  parts.py <dry-run.txt> <parts> <index 0..parts-1>   -> class#m,class#m,...  (والعدد على stderr)
  parts.py <dry-run.txt> count                        -> عدد كل الاختبارات"""
import re, sys
tests, cls = [], None
for l in open(sys.argv[1]).read().splitlines():
    m = re.match(r"INSTRUMENTATION_STATUS: class=(\S+)", l)
    if m: cls = m.group(1); continue
    m = re.match(r"INSTRUMENTATION_STATUS: test=(\S+)", l)
    if m and cls and (cls, m.group(1)) not in tests: tests.append((cls, m.group(1)))
if not tests:
    sys.exit("no tests in the dry run")
if sys.argv[2] == "count":
    print(len(tests)); sys.exit()
n, i = int(sys.argv[2]), int(sys.argv[3])
size = -(-len(tests) // n)
part = tests[i * size:(i + 1) * size]
if not part:
    sys.exit(f"part {i} is empty")
sys.stderr.write(f"part {i + 1} of {n}: {len(part)} of {len(tests)} tests, {part[0][0].split('.')[-1]}.{part[0][1]} .. {part[-1][0].split('.')[-1]}.{part[-1][1]}\n")
open(f"part-{i}.count", "w").write(str(len(part)))
print(",".join(f"{c}#{t}" for c, t in part))
