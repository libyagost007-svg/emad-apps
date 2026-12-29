"""The very file he installs (built for the emulator's processor): the icon freezes the app he is in, a stroke reads the number, copy puts it on the clipboard; also after a restart, a kill and an update."""
import re, subprocess, sys, time
P="ly.emad.qabas"; bad=0
def adb(c,t=120):
    try: return subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t).stdout
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb("shell "+c)
def ok(n,v):
    global bad; print(("PASS " if v else "FAIL ")+n,flush=True); bad+=not v; shot(("" if v else "FAIL-")+re.sub(r"\W+","-",n)[:60])
def shot(n): subprocess.run(f"adb exec-out screencap -p > dev/{n}.png",shell=True)
def until(f,s=20):
    t=time.time()+s
    while time.time()<t:
        if f(): return True
        time.sleep(.6)
    return False
def up(): return "qabas-board" in sh("dumpsys window windows") or f"{P}/{P}.Ask" in sh("dumpsys window windows")
API=int(sh("getprop ro.build.version.sdk").strip() or 0)
def press(*names):
    x=""
    for _ in range(4):
        sh("rm -f /data/local/tmp/u.xml"); m=sh("uiautomator dump /data/local/tmp/u.xml"); x=sh("cat /data/local/tmp/u.xml")
        if "<node" in x: break
        print("   dump:",m.strip()[:200]); time.sleep(1.5)
    for n in names:
        for m in re.finditer(r'<node [^>]*>',x):
            t=m.group(0); w,d=(re.sub("[\u200e\u200f\u202a-\u202e\u2066-\u2069]|&#\\d+;","",re.search(k,t).group(1)) for k in (r' text="([^"]*)"',r'content-desc="([^"]*)"'))
            if n in (w,d) or (len(n)>6 and (w.startswith(n) or d.startswith(n))): a=list(map(int,re.findall(r"\d+",re.search(r'bounds="([^"]*)"',t).group(1)))); sh(f"input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}"); return True
    print("   not on the screen:",names,re.findall(r' text="([^"]+)"',x)[:25]); return False
def switches(): return sh("settings get secure assist_screenshot_enabled").strip()+sh("settings get secure assist_structure_enabled").strip()
def allow():
    """From Android 17: the phone's own question, answered the way he will."""
    sh(f"am start -n {P}/.Main"); time.sleep(3); press("مباشرة"); time.sleep(1.5); shot("before-the-question"); a=press("السماح بمحتوى الشاشة"); time.sleep(3); shot("the-phones-question"); b=press("Allow","Turn on","Yes","OK"); time.sleep(2.5); shot("after-the-question"); print("   switches after his yes:",switches()); ok("the phone's own question was answered",a and b and switches()=="11"); sh("input keyevent 3")
def role():
    """The assistant is chosen by hand, press by press, the way he does it."""
    sh(f"am start -n {P}/.Main"); time.sleep(3); press("مباشرة"); time.sleep(1.5); a=press("اختيار «قَبَس» مساعدًا"); time.sleep(4); shot("the-phones-page"); b=press("Default digital assistant app","Digital assistant app","Digital assistant"); time.sleep(2.5); shot("the-phones-list"); c=press("قَبَس"); time.sleep(2); press("OK","Change"); time.sleep(4); shot("after-his-choice")
    ok("the assistant was chosen by pressing alone",a and b and c and P in sh("cmd role get-role-holders android.app.role.ASSISTANT"))
    if API>=37: allow()
def other(k): sh("logcat -c"); sh(f"am start -n {P}.test/{P}.other.Other --es k {k}"); until(lambda: "DRAWN" in sh("logcat -d -s OTHERAPP:I -v raw"),45); time.sleep(3.5); return {a[1]:list(map(int,a[2:])) for a in (l.split() for l in sh("logcat -d -s OTHERAPP:I -v raw").split("\n")) if a and a[0]=="POS"}
def why(n): open("dev/why-"+re.sub(r"\W+","-",n)+".txt","w").write(sh("dumpsys voiceinteraction")[:6000]+"\n=====\n"+sh("logcat -d")[-900000:])
def copy(n,half=False):
    pos=other("text"); 
    if "a1" not in pos: ok(n+": other app",False); return
    x,y,w,h=pos["a1"]; sh(f"am start -n {P}.test/{P}.other.Other --es beside {P}/{P}.Go" if half else f"am start -n {P}/.Go"); r=until(up,20); r or why(n); time.sleep(6); shot("board-"+re.sub(r"\W+","-",n)); print("   switches:",switches()); y0=y+h//2; X=[x+w+14-(w+28)*k//10 for k in range(11)]
    sh("'"+";".join(f"input motionevent {'DOWN' if k==0 else 'MOVE'} {v} {y0+k//3}" for k,v in enumerate(X))+f";input motionevent UP {X[-1]} {y0+3}'"); time.sleep(5); ok(n+": frozen and read",r)
    for _ in range(3):
        if not press("نسخ الرقم") and up(): D=int(re.findall(r"density: (\d+)",sh("wm density"))[-1])/160; sh(f"input tap {int(x+w-71*D)} {int(y+h/2-41*D)}") # by its place, when the phone gives no list of what is on the screen
        if until(lambda: not up(),4): break
    other("edit"); sh("input keyevent 279"); time.sleep(1.5); got=re.findall(r"PASTED (.*)",sh("logcat -d -s OTHERAPP:I -v raw")); ok(n+": the number is on the clipboard, digit for digit",r and bool(got) and got[-1].strip()=="099123456780012"); print("   pasted:",got[-1:] )
def restart(): adb("reboot"); time.sleep(15); adb("wait-for-device",200); until(lambda: sh("getprop sys.boot_completed").strip()=="1",240); time.sleep(12); sh("input keyevent 82"); sh("wm dismiss-keyguard"); time.sleep(3)
apk,test=sys.argv[1:3]; print(adb(f"install -r {apk}",300)[-120:],adb(f"install -r {test}",200)[-120:]); sh("svc power stayon true")
sh(f"am start -n {P}/.Main"); time.sleep(4); ok("settings open",f"{P}/.Main" in sh("dumpsys activity activities")); role(); copy("first time")
t=sh(f"dumpsys package {P}"); print(re.findall(r"versionName=\S+|versionCode=\d+|targetSdk=\d+",t)[:3])
copy("opened in half a screen",True)
def seen(w,s=30):
    """Words that stand on the screen now."""
    def look(): sh("rm -f /data/local/tmp/u.xml"); sh("uiautomator dump /data/local/tmp/u.xml"); return any(x in sh("cat /data/local/tmp/u.xml") for x in w)
    return until(look,s)
def translate():
    """The shrunk file too: the models are inside it, and nothing they need was taken away."""
    import base64
    t=base64.b64encode("Your order has been shipped and will arrive on Thursday.".encode()).decode(); sh("logcat -c"); sh(f"am start -n {P}.test/{P}.other.Other --es k textnote --es t {t}"); until(lambda: "POS l0" in sh("logcat -d -s OTHERAPP:I -v raw"),45); time.sleep(3)
    x,y,w,h=[list(map(int,l.split()[2:])) for l in sh("logcat -d -s OTHERAPP:I -v raw").splitlines() if l.startswith("POS l0")][-1]; sh(f"am start -n {P}/.Go"); until(up,20); time.sleep(6); X=[x+(w*k)//8 for k in range(9)]
    sh("'"+";".join(f"input motionevent {'DOWN' if k==0 else 'MOVE'} {v} {y+h//4+k//3}" for k,v in enumerate(X))+f";input motionevent UP {X[-1]} {y+h//4+3}'"); time.sleep(5); press("ترجمة"); ok("translated inside the shrunk file",seen(["الخميس","شحن"],45)); sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4"); time.sleep(1)
def byhand():
    import glob
    f=sorted(glob.glob("app/src/androidTest/assets/pen/02-*.jpg"))[0]; adb(f"push {f} /data/local/tmp/qabas-hand.jpg"); sh("chmod 644 /data/local/tmp/qabas-hand.jpg")
    sh("settings put secure immersive_mode_confirmations confirmed") # the phone's own hint about full screens, once in its life, would lie over the page
    print("  ",subprocess.run(f"adb shell am start -n {P}/.Ask -a android.intent.action.SEND -t image/jpeg --eu android.intent.extra.STREAM file:///data/local/tmp/qabas-hand.jpg",shell=True,capture_output=True,text=True).stderr[:300]); until(up,20); time.sleep(6); shot("hand-picture"); press("النص كله"); n=f.split("-")[-1][:-4]; ok("handwriting read by the shrunk file",seen(["بخطّ اليد",n],30)); sh("input keyevent 4"); time.sleep(1)
def half():
    """A line and the half of the next in the shrunk file: a press that stays on the first word, on into the second line, copy."""
    import base64
    t=base64.b64encode("التسليم يوم الأحد بعد الساعة العاشرة\nللاستفسار اتصل على الرقم الموجود أدناه".encode()).decode(); sh("logcat -c"); sh(f"am start -n {P}.test/{P}.other.Other --es k textnote --es t {t}"); until(lambda: "WORD l1 5" in sh("logcat -d -s OTHERAPP:I -v raw"),45); time.sleep(3)
    w={(a[1],int(a[2])):((int(a[3])+int(a[5]))//2,(int(a[4])+int(a[6]))//2) for a in (l.split() for l in sh("logcat -d -s OTHERAPP:I -v raw").splitlines()) if a and a[0]=="WORD"}; (x,y),(u,v)=w["l0",0],w["l1",2]; sh(f"am start -n {P}/.Go"); until(up,20); time.sleep(7)
    sh(f"'input motionevent DOWN {x} {y}; sleep 1.2; "+"; ".join(f"input motionevent MOVE {x+(u-x)*k//8} {y+(v-y)*k//8}" for k in range(1,9))+f"; sleep 1; input motionevent UP {u} {v}'"); time.sleep(3); shot("half-of-a-line"); press("نسخ النص المحدّد"); until(lambda: not up(),6)
    other("edit"); sh("input keyevent 279"); time.sleep(1.5); got=" ".join(re.findall(r"(?:PASTED )?(.*)",sh("logcat -d -s OTHERAPP:I -v raw")[-400:])); ok("a line and the half of the next, copied by the shrunk file","العاشرة" in got and "اتصل على" in got and "الموجود" not in got); print("   pasted:",got[-160:]); sh("input keyevent 4"); time.sleep(1)
translate(); byhand(); half()
restart(); copy("after a restart")
adb("root"); time.sleep(3); adb("wait-for-device"); pid=sh(f"pidof {P}").strip(); sh(f"kill -9 {pid}"); time.sleep(3); copy("after being killed")
print(adb(f"install -r {apk}",300)[-120:]); time.sleep(4); ok("still the phone's assistant after an update",P in sh("cmd role get-role-holders android.app.role.ASSISTANT")); copy("after an update")
def on(): return "No active implementation" not in sh("dumpsys voiceinteraction")
def mark(): # the app itself tells the phone that its assistant part has changed: the phone's own list of the parts shows it
    d=sh(f"dumpsys package {P}"); i=d.find("enabledComponents:"); return i>=0 and f"{P}.Keep" in d[i:i+400]
left=0; back=0
for i in range(12): # killed first, as the phone does with an app that was long unused: that is when it was seen to leave the assistant off
    sh(f"kill -9 {sh(f'pidof {P}').strip()}"); time.sleep(0 if i%3==0 else 3 if i%3==1 else 1); m=mark(); adb(f"install -r {apk}",300); s=[]
    if i%2: # pressed at once
        sh(f"am start -n {P}/.Go"); r=until(up,20); r or why(f"update {i}"); ok(f"update {i}: pressed at once",r)
    else:
        for _ in range(8): s.append(int(on())); time.sleep(1)
        ok(f"update {i}: the assistant runs again by itself",s[-1]==1); s[-1] or why(f"update {i}")
    w=mark()!=m; left+=w or 0 in s; back+=w; print("   seconds after the update:",s,"started again by the app:",w)
    sh("input keyevent 4"); time.sleep(1.5)
print("   started again by the app:",back)
print("   left off by the phone after an update:",left,"of 12")
v=sh("settings get secure voice_recognition_service"); ok("the phone's speech service was left alone",P not in v)
log=adb("logcat -d -b crash"); ok("no crash",P not in log); print(log[-1500:] if P in log else "")
open("dev/code","w").write(str(1 if bad else 0)); sys.exit(1 if bad else 0)
