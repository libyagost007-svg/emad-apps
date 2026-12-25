"""The tool on the phone: the published files go through it; refusals made on purpose must show their reason."""
import re, subprocess, sys, time
T="ly.emad.mothabbit"; P="ly.emad.qabas"; U="https://github.com/libyagost007-svg/emad-apps/releases/download/qabas-v{0}/Qabas-{0}.apk"; bad=0
def adb(c,t=200):
    try: r=subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t); return r.stdout+r.stderr
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb(f"shell '{c}'")
def nodes():
    for _ in range(4):
        sh("rm -f /data/local/tmp/u.xml"); sh("uiautomator dump /data/local/tmp/u.xml"); x=sh("cat /data/local/tmp/u.xml")
        if "<node" in x: return x
        time.sleep(1)
    return ""
def words(x=None): return re.findall(r' text="([^"]+)"',x or nodes())
def press(*n):
    for m in re.finditer(r"<node [^>]*>",nodes()):
        t=m.group(0); w=re.search(r' text="([^"]*)"',t).group(1); d=re.search(r'content-desc="([^"]*)"',t).group(1)
        if w in n or d in n: a=list(map(int,re.findall(r"\d+",re.search(r'bounds="([^"]*)"',t).group(1)))); sh(f"input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}"); return w or d
def have(): m=re.search(r"versionName=(\S+)",sh(f"dumpsys package {P}")); return m.group(1) if m else "none"
def shot(n): subprocess.run(f"adb exec-out screencap -p > dev/{n}.png",shell=True)
def put(f):
    adb(f"push {f} /sdcard/Download/{f}"); sh(f"content call --uri content://media --method scan_file --arg /sdcard/Download/{f}"); time.sleep(1.5)
    m=re.search(r"_id=(\d+), _display_name="+re.escape(f),sh("content query --uri content://media/external/file --projection _id:_display_name")); return m and m.group(1)
def run(name,f,want,*say,no=False):
    global bad
    i=put(f); sh(f"am force-stop {T}"); o=sh(f"am start --grant-read-uri-permission -a android.intent.action.VIEW -t application/vnd.android.package-archive -d content://media/external/file/{i} -n {T}/.Main"); time.sleep(4); a=words(); shot(name+"-1"); b=press("تثبيت"); c=None
    for _ in range(6):
        if not b: break
        time.sleep(2); c=press("Cancel") if no else press("Update","Install")
        if c or any(w in ("إعادة المحاولة","فتح التطبيق") for w in words()): break
    for _ in range(25):
        w=words()
        if not b or any(x in ("إعادة المحاولة","فتح التطبيق") for x in w): break
        time.sleep(1.5)
    w=words(); shot(name+"-2"); h=have(); all_=" ".join(w); good=h==want and all(s in all_ for s in say); bad+=not good
    print(("PASS " if good else "FAIL ")+name,"| first:",a[:3],"| pressed:",b,c,"| on the phone:",h,"| page:",w[:6],"" if i else o[-200:],flush=True); sh("input keyevent 3")
for v in ("1.0","1.0.1"): subprocess.run(f"curl -sSfL -o Qabas-{v}.apk "+U.format(v),shell=True,check=True)
bt=subprocess.run("ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1",shell=True,capture_output=True,text=True).stdout.strip()
subprocess.run(f"keytool -genkeypair -keystore o.jks -storepass otherpass -keypass otherpass -alias o -keyalg RSA -keysize 2048 -validity 1000 -dname CN=o 2>/dev/null; {bt}/apksigner sign --ks o.jks --ks-pass pass:otherpass --out other.apk Qabas-1.0.apk; head -c 9000000 Qabas-1.0.1.apk > cut.apk; python3 - <<'X'\nd=bytearray(open('Qabas-1.0.1.apk','rb').read()); d[len(d)//2]^=255; open('hurt.apk','wb').write(d)\nX",shell=True)
print(adb("install -r mothabbit.apk").strip()[-60:]); sh("svc power stayon true"); print("android",sh("getprop ro.build.version.release").strip(),sh("getprop ro.product.cpu.abilist").strip())
sh(f"am start -n {T}/.Main"); time.sleep(3); shot("empty"); w=" ".join(words()); ok="اختيار ملف التطبيق" in w; bad+=not ok; print("PASS" if ok else "FAIL","empty page",words()[:4])
i=put("Qabas-1.0.apk"); sh(f"am start --grant-read-uri-permission -a android.intent.action.VIEW -t application/vnd.android.package-archive -d content://media/external/file/{i} -n {T}/.Main"); time.sleep(4); press("تثبيت"); time.sleep(3); shot("the-phones-permission-page"); ok=any("nknown" in x or "Allow from this source" in x or "Allow this app to install" in x for x in words()); bad+=not ok; print("PASS" if ok else "FAIL","asks for the phone's permission first",words()[:4]); sh(f"appops set {T} REQUEST_INSTALL_PACKAGES allow"); sh("input keyevent 4"); c=None
for _ in range(15):
    time.sleep(2); c=press("Install")
    if c: break
for _ in range(20):
    if have()=="1.0": break
    time.sleep(1.5)
print("PASS" if have()=="1.0" else "FAIL","goes on by itself after the permission",c,have()); bad+=have()!="1.0"; shot("after-the-permission")
sh(f"cmd role add-role-holder android.app.role.ASSISTANT {P}"); time.sleep(3)
run("1.0.1-over-1.0-while-assistant","Qabas-1.0.1.apk","1.0.1","تم التثبيت")
run("1.0-over-1.0.1","Qabas-1.0.apk","1.0.1","DOWNGRADE","أحدث")
run("other-signature","other.apk","1.0.1","المثبَّتة")
adb(f"uninstall {P}"); print(adb("install other.apk").strip()[-60:])
run("ours-over-other-signature","Qabas-1.0.1.apk","1.0","INCOMPATIBLE","توقيع")
adb(f"uninstall {P}")
run("cancelled","Qabas-1.0.1.apk","none","التأكيد",no=True)
run("cut-download","cut.apk","none","غير سليم","غير معروفة")
run("hurt-inside","hurt.apk","none","غير سليم","غير معروفة")
run("alone","Qabas-1.0.1.apk","1.0.1","تم التثبيت")
c=adb("logcat -d -b crash"); bad+=T in c; print("FAIL crash" if T in c else "PASS no crash",c[-1500:] if T in c else "")
open("dev/code","w").write(str(1 if bad else 0))
