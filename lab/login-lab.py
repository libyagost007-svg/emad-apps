#!/usr/bin/env python3
"""مختبر صفحة دخول إنستقرام في نسخة الإصدار (المنظّفة) نفسها: ندخلوا من الإعدادات ← حسابات المواقع ← إنستقرام،
ونسجلوا كل 3 ثواني شن يبان داخل المتصفح (خانات الدخول، أي نص)، مع صور وسجل المتصفح. ما فيش أي تسجيل دخول."""
import subprocess, sys, time, re, os, xml.etree.ElementTree as ET
APK, OUT, TAG = sys.argv[1], sys.argv[2], sys.argv[3]; os.makedirs(OUT, exist_ok=True)
LOG = open(os.path.join(OUT, "login.txt"), "w")
def log(s): print(f"[{TAG}] {s}", flush=True); LOG.write(s + "\n"); LOG.flush()
def adb(*a): r = subprocess.run(["adb", *a], capture_output=True, text=True); return r.stdout + r.stderr
def shot(n): subprocess.run(f"adb exec-out screencap -p > {OUT}/{n}.png", shell=True)
def tree():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml"); x = adb("shell", "cat", "/sdcard/u.xml")
    try: return ET.fromstring(x[x.index("<?xml"):x.rindex(">") + 1])
    except Exception: return None
def nodes(root): return [] if root is None else [(n.get("text") or "", n.get("content-desc") or "", n.get("bounds"), n.get("class") or "") for n in root.iter("node")]
def tap(label, ms=40, exact=False):
    end = time.time() + ms
    while time.time() < end:
        for t, d, b, _ in nodes(tree()):
            hit = (t == label or d == label) if exact else (label in t or label in d)
            if hit:
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", b)); adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2)); log(f"tap {label}"); return True
        adb("shell", "input", "swipe", "360", "1200", "360", "500", "300"); time.sleep(1)
    log(f"MISSING {label}: " + " | ".join(t for t, *_ in nodes(tree()) if t)[:500]); return False
def web_state():
    root = tree()
    if root is None: return None
    webs = [n for n in root.iter("node") if n.get("class") == "android.webkit.WebView"]
    inner = [m for w in webs for m in w.iter("node") if m is not w]
    edits = [m for m in inner if m.get("class") == "android.widget.EditText"]
    texts = [m.get("text") or m.get("content-desc") or "" for m in inner]
    return len(webs), len(inner), len(edits), [t for t in texts if t][:12]

adb("shell", "settings", "put", "global", "hide_error_dialogs", "1"); adb("shell", "input", "keyevent", "4")
log(adb("install", "-r", "-g", APK).strip()[-80:])
adb("logcat", "-c")
adb("shell", "am", "start", "-W", "-n", "ly.emad.jalib/.MainActivity"); time.sleep(8); shot("0-home")
tap("الإعدادات") and time.sleep(2)
tap("حسابات المواقع") and time.sleep(2)
shot("1-accounts")
t0 = time.time()
if not tap("تسجيل الدخول", exact=True): sys.exit(0)
first_fields = None; first_any = None
for k in range(40):
    time.sleep(3); el = time.time() - t0
    st = web_state()
    log(f"t={el:5.1f}s web={st}")
    if st and st[1] > 0 and first_any is None: first_any = el
    if st and st[2] >= 2 and first_fields is None: first_fields = el; shot(f"2-fields-{int(el)}s")
    if k in (1, 4, 9, 19): shot(f"t{int(el)}s")
    if first_fields and el - first_fields > 6: break
cl = adb("logcat", "-d")
interesting = [l for l in cl.splitlines() if re.search(r"chromium|cr_|Renderer|WebView|FATAL|jalib|ERR_|net::", l)]
open(os.path.join(OUT, "logcat.txt"), "w").write("\n".join(interesting[-400:]))
for l in interesting[-40:]: log("LC " + l[:220])
log(f"RESULT first_content={first_any} first_login_fields={first_fields}")
