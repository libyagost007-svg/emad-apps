"""2.1.5 (A) against 2.1.6 (B), A B B A or B A A B on one machine, 3 minutes each, screen off. Also: CPU of every thread over time, to see who spends it and when."""
import re, subprocess, sys, time
P = "ly.ledger.app"
def adb(a, t=120): return subprocess.run("adb " + a, shell=True, capture_output=True, text=True, timeout=t).stdout
adb("root"); time.sleep(3); adb("wait-for-device")
def threads():
    pid = adb(f"shell pidof {P}").split()
    if not pid: return {}
    out = adb(f"shell 'for t in /proc/{pid[0]}/task/*; do cat $t/stat; done'")
    r = {}
    for l in out.splitlines():
        m = re.match(r"(\d+) \((.*)\) \S (.*)", l)
        if m: f = m.group(3).split(); r[m.group(1) + ":" + m.group(2)] = (int(f[10]) + int(f[11])) * 10
    return r
def uidcpu(uid):
    for l in adb("shell dumpsys batterystats --checkin", 180).splitlines():
        p = l.split(",")
        if len(p) > 6 and p[1] == uid and p[2] == "l" and p[3] == "cpu": return int(p[4]) + int(p[5])
    return 0
def one(v, pos):
    adb(f"uninstall {P}"); adb(f"install -r -g {v}.apk", 300)
    uid = re.search(r"uid:(\d+)", adb(f"shell cmd package list packages -U {P}")).group(1)
    adb("shell svc power stayon false"); adb("shell settings put system screen_off_timeout 600000")
    adb("shell input keyevent KEYCODE_WAKEUP"); adb("shell wm dismiss-keyguard")
    adb(f"shell monkey -p {P} -c android.intent.category.LAUNCHER 1"); time.sleep(15)
    adb("shell input keyevent KEYCODE_HOME"); time.sleep(3)
    adb("shell dumpsys battery unplug"); adb("shell dumpsys batterystats --reset"); adb("shell input keyevent KEYCODE_SLEEP")
    t0 = time.time(); first = last = threads(); line = []
    for at in (10, 30, 60, 120, 180):
        time.sleep(max(0, at - (time.time() - t0))); now = threads(); line.append(sum(now.values()) - sum(last.values())); last = now
    d = sorted(((last[k] - first.get(k, 0), k.split(":", 1)[1]) for k in last), reverse=True)[:7]
    print(f"LAB n={sys.argv[1]} pos={pos} v={v} cpu={uidcpu(uid)} proc={sum(last.values()) - sum(first.values())} parts(10,30,60,120,180)={line} top={d}", flush=True)
    adb("shell input keyevent KEYCODE_WAKEUP"); adb("shell dumpsys battery reset")
for i, v in enumerate("ABBA" if int(sys.argv[1]) % 2 else "BAAB"): one(v, i + 1)
