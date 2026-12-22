#!/usr/bin/env python3
"""يقسّم smoke.sh على أجزاء تشتغل كل وحدة على محاكي لحالها في نفس الوقت.
  part.py smoke.sh N   → يطبع: البداية (قبل أول «#@part») + الجزء N + النهاية (بعد «#@end»)
  part.py smoke.sh --check → يتأكد إن كل سطر في السكربت داخل في جزء (ما فيش اختبار ينقص)
بين «#@shared» و«#@endshared» (داخل الجزء 1): ضبط تحتاجه الأجزاء اللي بعده، فيشتغل كمان في بداية كل جزء ثاني ثم «home»."""
import sys
src = open(sys.argv[1], encoding="utf-8").read().split("\n")
head, parts, tail, cur, after_end, shared, in_shared = [], {}, [], None, False, [], False
for line in src:
    if line.startswith("#@shared"):
        in_shared = True; continue
    if line.startswith("#@endshared"):
        in_shared = False; continue
    if in_shared:
        shared.append(line)
    if line.startswith("#@part "):
        cur = int(line.split()[1]); parts[cur] = []; continue
    if line.startswith("#@end"):
        after_end = True; continue
    (tail if after_end else head if cur is None else parts[cur]).append(line)
if sys.argv[2] == "--check":
    rebuilt = head + [l for k in sorted(parts) for l in parts[k]] + tail
    original = [l for l in src if not (l.startswith("#@part ") or l.startswith("#@end") or l.startswith("#@shared"))]
    assert rebuilt == original and sorted(parts) == list(range(1, len(parts) + 1)), "parts don't cover the whole script"
    print("%d parts cover all %d lines (start %d, end %d)" % (len(parts), len(original), len(head), len(tail)))
else:
    n = int(sys.argv[2])
    pre = shared + ["home"] if n > 1 and shared else []
    print("\n".join(head + ["echo '== part %d of %d =='" % (n, len(parts))] + pre + parts[n] + tail))
