#!/usr/bin/env python3
"""مساعد اختبار الكيبورد: يلمس مفتاحاً باسمه من خريطة المفاتيح، أو اقتراحاً، أو أداة، أو يقرأ الحالة."""
import subprocess, sys, time
D = "/sdcard/Android/data/ly.emad.midad/files/"
def read(name):
    return subprocess.run(["adb", "shell", "cat", D + name], capture_output=True).stdout.decode("utf-8", "replace")
def tap(x, y, hold=None):
    if hold: subprocess.run(["adb", "shell", "input", "swipe", str(x), str(y), str(x), str(y), str(hold)])
    else: subprocess.run(["adb", "shell", "input", "tap", str(x), str(y)])
cmd = sys.argv[1]
if cmd == "keys":   # يكتب سلسلة مفاتيح: كل وسيط اسم مفتاح
    m = {}
    for line in read("keys.tsv").splitlines():
        p = line.split("\t")
        if len(p) == 3: m.setdefault(p[0], (p[1], p[2]))
    for k in sys.argv[2:]:
        if k not in m:
            print("missing key:", k, "have:", " ".join(list(m)[:60])); sys.exit(1)
        tap(*m[k]); time.sleep(0.25)
    print("typed", len(sys.argv) - 2)
elif cmd == "hold":
    m = {p.split("\t")[0]: p.split("\t")[1:3] for p in read("keys.tsv").splitlines() if p.count("\t") == 2}
    tap(*m[sys.argv[2]], hold=900); print("held", sys.argv[2])
elif cmd == "state":
    print(read("state.tsv"))
elif cmd == "sug":    # يلمس الاقتراح المطابق
    for line in read("state.tsv").splitlines():
        p = line.split("\t")
        if p[0] == "sug" and p[1] == sys.argv[2]: tap(p[2], p[3]); print("picked", p[1]); sys.exit(0)
    print("no suggestion", sys.argv[2]); sys.exit(1)
elif cmd == "tool":
    for line in read("state.tsv").splitlines():
        p = line.split("\t")
        if p[0] == "tool" and p[1] == sys.argv[2]: tap(p[2], p[3]); print("tool", p[1]); sys.exit(0)
    print("no tool", sys.argv[2]); sys.exit(1)
