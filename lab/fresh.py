"""His own path, with the published files: 1.0 used, removed, 1.0.1 put on fresh, chosen by hand, then the quick settings and the half screen. After each step: does the phone really run the assistant, and does the screen freeze?"""
import re, subprocess, sys, time
P="ly.emad.qabas"; U="https://github.com/libyagost007-svg/emad-apps/releases/download/qabas-v{0}/Qabas-{0}.apk"; bad=0
def adb(c,t=200):
    try: r=subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t); return r.stdout+r.stderr
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb(f"shell '{c}'")
def shot(n): subprocess.run(f"adb exec-out screencap -p > dev/{n}.png",shell=True)
def press(*names):
    x=""
    for _ in range(4):
        sh("rm -f /data/local/tmp/u.xml"); sh("uiautomator dump /data/local/tmp/u.xml"); x=sh("cat /data/local/tmp/u.xml")
        if "<node" in x: break
        time.sleep(1.2)
    for n in names:
        for m in re.finditer(r"<node [^>]*>",x):
            t=m.group(0); w,d=(re.sub("[\u200e\u200f\u202a-\u202e\u2066-\u2069]","",re.search(k,t).group(1)) for k in (r' text="([^"]*)"',r'content-desc="([^"]*)"'))
            if n in (w,d) or (len(n)>6 and (w.startswith(n) or d.startswith(n))): a=list(map(int,re.findall(r"\d+",re.search(r'bounds="([^"]*)"',t).group(1)))); sh(f"input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}"); return n
    print("   not there:",names,re.findall(r' text="([^"]+)"',x)[:14]); return None
API=int(sh("getprop ro.build.version.sdk").strip() or 0)
def state(): d=sh("dumpsys voiceinteraction"); return f"running={'No active implementation' not in d and P in d} role={P in sh('cmd role get-role-holders android.app.role.ASSISTANT')} set={sh('settings get secure voice_interaction_service').strip()} switches={sh('settings get secure assist_screenshot_enabled').strip()}{sh('settings get secure assist_structure_enabled').strip()} pid={sh('pidof '+P).strip()}"
def choose():
    sh(f"am start -n {P}/.Main"); time.sleep(3); press("مباشرة"); time.sleep(1.5); a=press("اختيار «قَبَس» مساعدًا"); time.sleep(4)
    if f"{P}/" in sh("dumpsys window | grep mCurrentFocus"): sh("am start -a android.settings.VOICE_INPUT_SETTINGS"); time.sleep(4) # the button of 1.0 opens nothing on its own
    press("Default digital assistant app","Digital assistant app","Digital assistant"); time.sleep(2.5); press("قَبَس"); time.sleep(2); press("OK","Change"); time.sleep(3); print("  chosen:",state())
def allow(): sh(f"am start -n {P}/.Main"); time.sleep(3); press("السماح بمحتوى الشاشة"); time.sleep(3); press("Allow","Turn on","Yes","OK"); time.sleep(2); print("  allowed:",state()); sh("input keyevent 3")
def face():
    """The frozen screen itself, not only its empty window: its white closing button stands where his app has none."""
    import struct
    r=subprocess.run("adb exec-out screencap",shell=True,capture_output=True).stdout
    if len(r)<20: return False
    w,h=struct.unpack("<II",r[:8]); o=len(r)-w*h*4; n=0
    for y in range(int(h*.055),int(h*.095),6):
        for x in range(int(w*.06),int(w*.17),6): p=o+(y*w+x)*4; n+=min(r[p:p+3])>238
    # the whole page of the other app, light down to its foot, and no divider or black half in it
    foot=[sum(r[o+(int(h*y)*w+int(w*x))*4:][:3])/3 for y in (.72,.8,.88) for x in (.06,.94)]
    print("     picture: button",n,"foot",[round(v) for v in foot]); return n>=30 and min(foot)>110
def use(n,how):
    global bad
    sh("am start -a android.settings.SETTINGS"); time.sleep(3); sh("logcat -c")
    if how=="icon": sh(f"am start -n {P}/.Go")
    elif how=="half": sh("settings put global force_resizable_activities 1"); time.sleep(.8); sh(f"am start -n {P}.test/{P}.other.Other --es k text"); time.sleep(3.5); sh(f"am start -n {P}.test/{P}.other.Other --es beside {P}/{P}.Go")
    elif how=="tile": sh(f"cmd statusbar add-tile {P}/.Quick"); sh("cmd statusbar expand-settings"); time.sleep(1.5); sh(f"cmd statusbar click-tile {P}/.Quick")
    t=time.time(); at=None; words=""
    while time.time()-t<9:
        if "qabas-board" in sh("dumpsys window windows"): at=round(time.time()-t,1); break
        time.sleep(.3)
    time.sleep(4); p=face(); shot(n+"-"+how); still="qabas-board" in sh("dumpsys window windows"); good=at is not None and still and p; how=="half" and sh("settings put global force_resizable_activities 0"); bad+=not good; print(("PASS " if good else "FAIL ")+n+" "+how,"shown after",at,"still there",still,"frozen picture",p,"|",state(),flush=True)
    if not good: open(f"dev/why-{n}-{how}.txt","w").write(sh("dumpsys voiceinteraction")[:8000]+"\n====\n"+sh("logcat -d")[-600000:])
    sh("input keyevent 4"); time.sleep(1); sh("input keyevent 3"); time.sleep(1)
for v in ("1.0","1.0.1"): subprocess.run(f"curl -sSfL -o q-{v}.apk "+U.format(v),shell=True,check=True)
sh("svc power stayon true"); print(adb(f"install -r {sys.argv[1]}")[-40:]); print(adb("install q-1.0.apk")[-40:]); choose(); use("1.0-before-the-permission","icon"); API>=37 and allow(); use("1.0","icon"); use("1.0","tile")
print("UPDATE",adb("install -r q-1.0.1.apk")[-40:]); time.sleep(6); print("  after the update:",state()); use("1.0.1-over-1.0","tile")
print("REMOVE",adb(f"uninstall {P}")[-40:]); time.sleep(3); print("  removed:",state()); print("FRESH",adb("install q-1.0.1.apk")[-40:]); choose(); use("1.0.1-fresh-before-the-permission","tile"); use("1.0.1-fresh-before-the-permission","icon"); API>=37 and allow(); use("1.0.1-fresh","tile"); use("1.0.1-fresh","icon"); use("1.0.1-fresh","half"); use("1.0.1-fresh-2","half")
# removed and put on again without choosing: what the phone still believes
print("REMOVE, THEN AN UPDATE STRAIGHT AFTER A FRESH 1.0"); adb(f"uninstall {P}"); adb("install q-1.0.apk"); print("  1.0 put on, nothing chosen:",state()); choose(); adb("install -r q-1.0.1.apk"); time.sleep(5); print("  updated:",state()); use("1.0-fresh-then-1.0.1","tile"); API>=37 and allow(); use("1.0-fresh-then-1.0.1-allowed","tile")
# chosen the other way round: another assistant, then this one again
print("list of the phone:",sh("cmd role get-role-holders android.app.role.ASSISTANT").strip())
open("dev/code","w").write(str(1 if bad else 0))
