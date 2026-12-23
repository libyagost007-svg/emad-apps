#!/usr/bin/env python3
"""التجربة على النسخة المنظّفة (R8 + تنظيف الصور) نفسها: نفس الملف اللي ينبني للجوال لكن لمعالج المحاكي.
تثبيت، مشاركة رابط، جلب، تحميل فيديو، تحميل MP3 بغلاف (ffmpeg)، وما فيش أي انهيار. يُشغَّل داخل android-emulator-runner."""
import subprocess, sys, time, re, os, xml.etree.ElementTree as ET
APK = sys.argv[1]; OUT = sys.argv[2]; os.makedirs(OUT, exist_ok=True)
LOG = open(os.path.join(OUT, "shrink.txt"), "w")
def log(s): print(s); LOG.write(s + "\n"); LOG.flush()
def adb(*a, check=False): r = subprocess.run(["adb", *a], capture_output=True, text=True); return r.stdout + r.stderr
def shot(n): subprocess.run(f"adb exec-out screencap -p > {OUT}/{n}.png", shell=True)
def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml"); x = adb("shell", "cat", "/sdcard/u.xml")
    try: root = ET.fromstring(x[x.index("<?xml"):x.rindex(">") + 1])
    except Exception: return []
    return [(n.get("text") or "", n.get("content-desc") or "", n.get("bounds")) for n in root.iter("node")]
def tap(label, exact=False, ms=60):
    end = time.time() + ms
    while time.time() < end:
        ns = nodes()
        # نافذة «التطبيق ما يستجيبش» من المحاكي نفسه (مش جالب): نسكروها ونكملوا
        for t, d, b in ns:
            if t in ("Wait", "انتظار") and any("isn't responding" in x[0] for x in ns):
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", b)); adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2)); log("dismissed ANR dialog: " + next(x[0] for x in ns if "isn't responding" in x[0])); time.sleep(1); break
        for t, d, b in ns:
            if (t == label or d == label) if exact else (label in t or label in d):
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", b)); adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2)); log(f"tap {label}"); return
        time.sleep(1.5)
    shot("missing"); log("SCREEN: " + " | ".join(t for t, _, _ in nodes() if t)); raise SystemExit(f"FAIL: «{label}» ما ظهرش")
def wait_text(label, ms=120):
    end = time.time() + ms
    while time.time() < end:
        if any(label in t or label in d for t, d, _ in nodes()): return
        time.sleep(1.5)
    shot("missing"); raise SystemExit(f"FAIL: «{label}» ما ظهرش")
def files(d): return [l.strip() for l in adb("shell", "ls", d).splitlines() if l.strip() and "No such" not in l]
def wait_file(d, ext, before, ms=180):
    end = time.time() + ms
    while time.time() < end:
        f = [x for x in files(d) if x.endswith(ext) and x not in before]
        if f: return f[0]
        time.sleep(2)
    shot("timeout"); raise SystemExit(f"FAIL: ما تحملش {ext} في {d}")
def share(u): adb("shell", "am", "start", "-a", "android.intent.action.SEND", "-t", "text/plain", "--es", "android.intent.extra.TEXT", u, "-n", "ly.emad.jalib/.MainActivity")

log("apk: %d bytes" % os.path.getsize(APK))
adb("shell", "settings", "put", "global", "hide_error_dialogs", "1"); adb("shell", "input", "keyevent", "4"); time.sleep(20); adb("shell", "input", "keyevent", "4")
log(adb("install", "-r", "-g", APK).strip())
adb("logcat", "-c"); adb("shell", "am", "start", "-W", "-n", "ly.emad.jalib/.MainActivity"); time.sleep(8); shot("1-home")
M, A = "/sdcard/Movies/جالب", "/sdcard/Music/جالب"
b = files(M); share("http://10.0.2.2:8080/clip.mp4"); tap("تحميل الفيديو", ms=120); shot("2-preview")
v = wait_file(M, ".mp4", b); log("video ok: " + v)
b = files(A); share("http://10.0.2.2:8080/song.html"); wait_text("تحميل الفيديو"); tap("صوت", exact=True); time.sleep(1); tap("تحميل الصوت"); shot("3-audio")
a = wait_file(A, ".mp3", b); log("mp3 ok: " + a); time.sleep(2)
adb("pull", f"{A}/{a}", f"{OUT}/song.mp3")
probe = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=codec_type,codec_name:format_tags=title,artist", "-of", "compact", f"{OUT}/song.mp3"], capture_output=True, text=True).stdout
log("probe: " + probe.replace("\n", " ; "))
if "codec_type=video" not in probe: raise SystemExit("FAIL: الـMP3 من غير صورة غلاف في النسخة المنظّفة")
crash = [l for l in adb("logcat", "-d").splitlines() if "FATAL EXCEPTION" in l or ("AndroidRuntime" in l and "ly.emad.jalib" in l)]
if crash: log("\n".join(crash[:20])); raise SystemExit("FAIL: انهيار في النسخة المنظّفة")
shot("4-end"); log("SHRINK OK")
