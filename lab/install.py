"""The published files put on the phone the way he does it: opened from the downloads, through the phone's own installer page. What the page says, and what the phone itself writes down about it."""
import re, subprocess, time
P="ly.emad.qabas"; U="https://github.com/libyagost007-svg/emad-apps/releases/download/qabas-v{0}/Qabas-{0}.apk"; bad=0
def adb(c,t=200):
    try: r=subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t); return r.stdout+r.stderr
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb(f"shell '{c}'")
def shot(n): subprocess.run(f"adb exec-out screencap -p > dev/{n}.png",shell=True)
def nodes():
    for _ in range(4):
        sh("rm -f /data/local/tmp/u.xml"); sh("uiautomator dump /data/local/tmp/u.xml"); x=sh("cat /data/local/tmp/u.xml")
        if "<node" in x: return x
        time.sleep(1)
    return ""
def words(): return [w for w in re.findall(r' text="([^"]+)"',nodes())]
def press(*n):
    x=nodes()
    for m in re.finditer(r"<node [^>]*>",x):
        t=m.group(0); w=re.search(r' text="([^"]*)"',t).group(1)
        if w in n: a=list(map(int,re.findall(r"\d+",re.search(r'bounds="([^"]*)"',t).group(1)))); sh(f"input tap {(a[0]+a[2])//2} {(a[1]+a[3])//2}"); return w
    return None
def have(): m=re.search(r"versionName=(\S+)",sh(f"dumpsys package {P}")); return m.group(1) if m else "none"
ids={}
def put(v):
    f=f"Qabas-{v}.apk"; subprocess.run(f"curl -sSfL -o {f} "+U.format(v),shell=True,check=True); adb(f"push {f} /sdcard/Download/{f}"); print(sh(f"content call --uri content://media --method scan_file --arg /sdcard/Download/{f}").strip()[:200]); time.sleep(2)
    q=sh(f"content query --uri content://media/external/file --projection _id:_display_name"); m=re.search(r"_id=(\d+), _display_name="+re.escape(f),q); ids[v]=m and m.group(1); print("file",v,"id",ids[v],"" if m else q[:300])
def page(v,name,want):
    global bad
    sh("logcat -c"); o=sh(f"am start --grant-read-uri-permission -a android.intent.action.VIEW -t application/vnd.android.package-archive -d content://media/external/file/{ids[v]}"); time.sleep(3); first=words(); shot(name+"-1"); b=None
    for _ in range(4):
        b=press("Update","Install","Update anyway","Install anyway")
        if b: break
        if press("Continue","Allow","More details","OK"): time.sleep(1)
        time.sleep(1.5)
    said=[]
    for _ in range(40):
        time.sleep(1.5); said=words()
        if any(re.search(r"installed|Done|Open|Close|problem|isn.t",w) for w in said) and not any("nstalling" in w for w in said): break
    shot(name+"-2"); h=have(); good=h==want; bad+=not good
    print(("PASS " if good else "FAIL ")+name,"| start:",o.strip().split("\n")[-1][:160],"| page:",first[:6],"| pressed:",b,"| then:",said[:6],"| on the phone:",h,flush=True)
    for l in sh("logcat -d").split("\n"):
        if re.search(r"INSTALL_|nstallation failed|install failed|Downgrade|verif.*(fail|reject)|InstallFailed",l,re.I) and "chatty" not in l: print("     ",l[:260])
    s=sh("dumpsys package installs"); s=s[s.find("Historical"):] if "Historical" in s else s; print("     last session:",[x.strip()[:200] for x in re.findall(r"[^\n]*(?:mFinalMessage|finalMessage|FinalStatus)[^\n]*",s)][-2:])
    press("Done","Close","OK","Cancel"); time.sleep(1); sh("input keyevent 3"); time.sleep(1)
def role(): sh(f"cmd role add-role-holder android.app.role.ASSISTANT {P}"); sh("settings put secure assist_screenshot_enabled 1"); sh("settings put secure assist_structure_enabled 1"); time.sleep(4)
def running(): return "No active implementation" not in sh("dumpsys voiceinteraction") and P in sh("dumpsys voiceinteraction")
def use(leave):
    sh("am start -a android.settings.SETTINGS"); time.sleep(3); sh(f"am start -n {P}/.Go"); time.sleep(6); b="qabas-board" in sh("dumpsys window windows"); print("   assistant running:",running(),"frozen screen shown:",b); shot("used-"+str(leave)+"-"+str(int(time.time())%1000))
    if leave: sh("input keyevent 4"); time.sleep(.8)
print("processors:",sh("getprop ro.product.cpu.abilist").strip(),"android",sh("getprop ro.build.version.release").strip()); sh("svc power stayon true")
for v in ("1.0","1.0.1"): put(v)
page("1.0","1.0-first","1.0"); role(); use(True); page("1.0.1","1.0.1-over-1.0-a-moment-after-use","1.0.1"); time.sleep(6); print("   assistant running after it:",running()); use(True)
page("1.0.1","1.0.1-again-over-itself","1.0.1")
page("1.0","1.0-over-1.0.1-the-old-file","1.0.1")
print(adb(f"uninstall {P}").strip()); page("1.0","1.0-once-more","1.0"); role(); use(False); page("1.0.1","1.0.1-while-the-frozen-screen-shows","1.0.1")
print(adb(f"uninstall {P}").strip()); page("1.0.1","1.0.1-alone","1.0.1")
print(adb(f"uninstall {P}").strip()); print(adb("install Qabas-1.0.apk").strip()[-60:]); role(); page("1.0.1","1.0.1-over-1.0-put-there-another-way","1.0.1")
print(adb("install -r Qabas-1.0.apk").strip()[-300:])
open("dev/code","w").write(str(1 if bad else 0))
