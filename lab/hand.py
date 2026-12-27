"""The reading of protected screens turned on by hand, press by press, with the very file he installs: the notice, our page, the phone's refusal of apps from outside the store, the way past it that the phone itself offers, the switch, the words, and off again."""
import re, subprocess, sys, time
P="ly.emad.qabas"; bad=0; k=0
def adb(c,t=120):
    try: return subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t).stdout
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb("shell "+c)
def shot(n):
    global k; k+=1; subprocess.run(f"adb exec-out screencap -p > dev/{k:02d}-{n}.png",shell=True)
def ok(n,v):
    global bad; print(("PASS " if v else "FAIL ")+n,flush=True); bad+=not v; shot(("" if v else "FAIL-")+re.sub(r"\W+","-",n)[:50])
def until(f,s=15):
    t=time.time()+s
    while time.time()<t:
        if f(): return True
        time.sleep(.7)
    return False
clean=lambda s: re.sub("[\u200e\u200f\u202a-\u202e\u2066-\u2069]|&#\\d+;","",s).replace("&amp;","&")
def page():
    for _ in range(4):
        sh("rm -f /data/local/tmp/u.xml"); sh("uiautomator dump /data/local/tmp/u.xml"); x=sh("cat /data/local/tmp/u.xml")
        if "<node" in x: return [(clean(re.search(r' text="([^"]*)"',t).group(1)),clean(re.search(r'content-desc="([^"]*)"',t).group(1)),re.search(r'class="([^"]*)"',t).group(1),'checked="true"' in t,list(map(int,re.findall(r"\d+",re.search(r'bounds="([^"]*)"',t).group(1))))) for t in re.findall(r"<node [^>]*>",x)]
        time.sleep(1.5)
    return []
def words(l): return [a or b for a,b,*_ in l if a or b]
def press(pat,cls="",show=True):
    for _ in range(3):
        l=page()
        for a,b,c,_1,z in l:
            if (re.fullmatch(pat,a) or re.fullmatch(pat,b)) and cls in c and z[3]>z[1]: sh(f"input tap {(z[0]+z[2])//2} {(z[1]+z[3])//2}"); time.sleep(1.6); return True
        time.sleep(1)
    if show: print("   not there:",pat,"|",words(l)[:30])
    return False
def other(k): see(); sh("logcat -c"); sh(f"am start -n {P}.test/{P}.other.Other --es k {k}"); until(lambda: "DRAWN" in sh("logcat -d -s OTHERAPP:I -v raw"),45); time.sleep(3)
def front(): return "".join(re.findall(r"ResumedActivity[=:].*? (\S+/\S+)",sh("dumpsys activity activities"))[:1])
def see(): sh("settings put secure assist_screenshot_enabled 1"); sh("settings put secure assist_structure_enabled 1") # he has long since answered that question; here it is not the matter
def on(): return P in sh("settings get secure enabled_accessibility_services")
def listed(): return f"{P}/.Hear" in sh("dumpsys accessibility") or f"{P}.Hear" in sh("dumpsys accessibility")
apk,test=sys.argv[1:3]; print(adb(f"install -r {apk}",300)[-60:],adb(f"install -r {test}",200)[-60:]); sh("svc power stayon true"); API=int(sh("getprop ro.build.version.sdk").strip())
sh(f"cmd role add-role-holder android.app.role.ASSISTANT {P}"); time.sleep(7); see()
ok("before: the phone knows of no such service",not listed())
sh(f"appops set {P} ACCESS_RESTRICTED_SETTINGS deny"); print("   restricted:",sh(f"appops get {P} ACCESS_RESTRICTED_SETTINGS").strip())
other("text,secure"); sh(f"am start -n {P}/.Go"); time.sleep(6); shot("notice"); ok("the notice offers the reading",press("قراءة النص")); time.sleep(1); shot("our-page"); ok("our page",".Listen" in front())
NAME="قراءة نص الشاشة.*|قَبَس.*|.*«قَبَس».*"
def walk():
    press("فهمت، تفعيل القراءة|تفعيل القراءة"); time.sleep(2); shot("phone-list"); print("   the phone shows:",words(page())[:24]); r=press(NAME,show=False)
    if not r:
        for _ in range(4):
            sh("input swipe 500 1700 500 700 300"); time.sleep(1); r=press(NAME,show=False)
            if r: break
    time.sleep(1); shot("phone-service"); return r
ok("our service stands in the phone's list",walk()); l=page(); print("   then:",words(l)[:14])
if any(re.search("(?i)restricted",w) for w in words(l)) or not press("(?i)use .*",show=False) or any(re.search("(?i)restricted",w) for w in words(page())):
    shot("refused"); print("   the phone refuses at first, as it does with files from outside its store:",words(page())[:8]); press("(?i)ok|close|got it",show=False)
    for _ in range(4):
        if ".Listen" in front(): break
        sh("input keyevent 4"); time.sleep(1.3)
    ok("back on our page",".Listen" in front()); time.sleep(1); print("   our help:",words(page())[:12]); shot("help"); ok("the app's page of the phone",press("معلومات التطبيق") and "settings" in front().lower()); dots=press("(?i)more options")
    if not dots: # a slow phone draws that page before it knows what stands in its menu: opened once more, as he would
        sh("input keyevent 4"); time.sleep(2); press("معلومات التطبيق"); time.sleep(3); dots=press("(?i)more options")
    ok("the three dots",dots); print("   menu:",words(page())[:8]); shot("menu"); ok("allow restricted settings",press("(?i)allow restricted settings")); time.sleep(1.5); shot("allowed"); print("   restricted now:",sh(f"appops get {P} ACCESS_RESTRICTED_SETTINGS").strip())
    for _ in range(4):
        if ".Listen" in front(): break
        sh("input keyevent 4"); time.sleep(1.3)
    ok("again to the phone's list",walk()); l=page(); print("   then:",words(l)[:14]); press("(?i)use .*")
time.sleep(1); shot("phone-asks"); print("   the phone asks:",words(page())[:16])
if not on(): press("(?i)allow|ok|turn on")
ok("on",until(on)); shot("after-allow")
for _ in range(5):
    if ".Listen" in front(): break
    sh("input keyevent 4"); time.sleep(1.3)
ok("our page says it is on","قراءة النص مفعّلة" in words(page())); time.sleep(2)
other("text,secure"); sh(f"am start -n {P}/.Go"); time.sleep(7); shot("words"); l=page(); ok("the words of the protected screen are here",any("نص الشاشة كما يتيحه التطبيق" in w for w in words(l)) or "qabas-board" in sh("dumpsys window windows"))
sh("input keyevent 4"); time.sleep(2);
adb("reboot"); time.sleep(15); adb("wait-for-device",200); until(lambda: sh("getprop sys.boot_completed").strip()=="1",240); time.sleep(14); sh("input keyevent 82"); sh("wm dismiss-keyguard"); time.sleep(3); ok("still on after a restart",on())
other("text,secure"); sh(f"am start -n {P}/.Go"); r=until(lambda:"qabas-board" in sh("dumpsys window windows"),20); time.sleep(5); ok("and reads after a restart",r); sh("input keyevent 4"); time.sleep(1.5)
sh(f"am start -n {P}/.Main"); time.sleep(3); shot("settings"); ok("from the settings to our page",press("نص الشاشات المحميّة.*") and ".Listen" in front()); ok("off with one press",press("إيقاف القراءة") and until(lambda: not on())); until(lambda: not listed()); print("   where it still stands:",[l.strip()[:200] for l in sh("dumpsys accessibility").splitlines() if f"{P}/" in l or f"{P}.Hear" in l][:6]); ok("and on no list any more",not listed()); other("text"); sh(f"am start -n {P}/.Go"); ok("and the app works as before",until(lambda:"qabas-board" in sh("dumpsys window windows"),20))
log=adb("logcat -d -b crash"); ok("no crash",P not in log); print(log[-1500:] if P in log else "")
open("dev/code","w").write(str(1 if bad else 0)); sys.exit(1 if bad else 0)
