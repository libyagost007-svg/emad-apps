import base64, json, os, subprocess, sys, time
sys.path.insert(0, "zoo")
from pages import P
API = os.environ["API"]
def adb(*a, t=60):
    try: return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: print("slow", a[-1][:60], flush=True); return ""
def sh(c): return adb("shell", c)
for f in os.listdir("zooout"): print(f, adb("install", "-r", "-g", "zooout/" + f, t=200).strip()[-30:], flush=True)
IME = "ly.emad.zooprobe/.Ime"; RD = "ly.emad.zooprobe/ly.emad.zooprobe.Reader"
sh("settings put secure show_ime_with_hard_keyboard 1"); sh("pm disable-user --user 0 com.google.android.gms")
for s in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"): sh("settings put global %s 0" % s)
def ime():
    for _ in range(6):
        sh("ime enable " + IME); sh("ime set " + IME); time.sleep(1)
        if IME in sh("settings get secure default_input_method"): return
ime()
APPS = {"native": ("ly.emad.zoonat", ".Zoo"), "compose": ("ly.emad.zoocomp", ".Zoo"), "flutter": ("ly.emad.zooflutter", ".MainActivity")}
out = []
def one(kit, i, reader):
    pkg, cls = APPS[kit]
    k = base64.urlsafe_b64encode(json.dumps(P[i][1], ensure_ascii=False).encode()).decode()
    for turn in range(3):
        sh("am force-stop " + pkg); sh("logcat -c")
        sh("am start -W -n %s/%s %s" % (pkg, cls, ("--es route /z/" + k) if kit == "flutter" else "--es k " + k))
        f = r = None
        for n in range(16):
            time.sleep(0.5)
            # Flutter's own first focus can come before its window has the focus, and then no keyboard opens: a finger on the field does it
            if kit == "flutter" and not f and n in (4, 9):
                for y in (range(760, 1300, 90) if P[i][1].get("b") else range(300, 640, 60)): sh("input tap 540 %d" % y if P[i][1].get("q") != "six" else "input tap 230 %d" % y)
            for l in sh("logcat -d -s PROBE:I -v raw").splitlines():
                try: o = json.loads(l)
                except Exception: continue
                if o.get("pkg") == pkg: f = o
                if "words" in o: r = o
            if f and (r or not reader): break
        if f and (r or not reader): break
        ime()
    out.append(dict(api=API, kit=kit, page=i, yes=P[i][0], reader=reader, field=f, read=r))
    if kit == "flutter" or i in ("c1", "c8", "a1"):
        if reader: 
            with open("probe-out/%s-%s.png" % (kit, i), "wb") as g: g.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
os.makedirs("probe-out", exist_ok=True)
t0 = time.time()
for reader in ((False, True) if os.environ['KIT'] == 'flutter' else (True,)):
    if reader:
        sh("settings put secure enabled_accessibility_services " + RD); sh("settings put secure accessibility_enabled 1"); time.sleep(3)
    for kit in [os.environ['KIT']]:
        for i in (list(P) if not os.environ.get('FEW') else list(P)[:8]): one(kit, i, reader)
        json.dump(out, open('probe-out/probe.json', 'w'), ensure_ascii=False, indent=0)
        print(reader, kit, round(time.time() - t0), "s", flush=True)
json.dump(out, open("probe-out/probe.json", "w"), ensure_ascii=False, indent=0)
print("missing", [(o["kit"], o["page"], o["reader"]) for o in out if not o["field"] or (o["reader"] and not o["read"])])
