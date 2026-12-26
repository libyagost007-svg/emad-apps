"""Opened in half a screen by another app, with no test harness beside it: a harness may open pages from the background, his phone may not allow the app the same."""
import re, subprocess, sys, time
P="ly.emad.qabas"; bad=0
def adb(c,t=120):
    try: r=subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t); return r.stdout+r.stderr
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb(f"shell '{c}'")
def shot(n): subprocess.run(f"adb exec-out screencap -p > dev/{n}.png",shell=True)
def seen():
    x=sh("dumpsys window windows"); f=re.findall(r"mCurrentFocus=Window\{\S+ \S+ ([^}]*)\}",sh("dumpsys window")); return ("BOARD " if "qabas-board" in x else "")+" ".join(sorted(set(re.findall(P+r"/\S*?\.(Go|Main|Ask|Trial)\b",x))))+" focus="+",".join(f)[-60:]
def running(): d=sh("dumpsys voiceinteraction"); return "No active implementation" not in d and P in d
def host(): sh(f"am start -n {P}.test/{P}.other.Other --es k text"); time.sleep(3.5)
def half(w): sh(f"am start -n {P}.test/{P}.other.Other --es beside {P}/{P}.{w}")
def said(): return [l[:330] for l in sh("logcat -d").split("\n") if re.search(r"TRIAL|Background activity|BAL_|BackgroundActivityStart|Suppressing toast|toast",l) and ("qabas" in l or "TRIAL" in l)]
def go(name,secs=9):
    host(); sh("logcat -c"); half("Go"); t=time.time(); o=[]
    while time.time()-t<secs:
        s=seen(); 
        if not o or o[-1][1]!=s: o.append((round(time.time()-t,1),s))
        time.sleep(.3)
    shot(name); end=o[-1][1]; good="BOARD" in end or ".Main" in end or "Main" in end
    print(("PASS " if good else "FAIL ")+name,"| role",P in sh("cmd role get-role-holders android.app.role.ASSISTANT"),"| running",running()); [print("     ",a,b) for a,b in o]; [print("       >",l) for l in said()[:14]]; sys.stdout.flush(); sh("input keyevent 4"); time.sleep(1); sh("input keyevent 3"); time.sleep(1); return good
def way(v): sh(f"am start -n {P}/.Main"); time.sleep(3); sh("input keyevent 3"); sh(f"am force-stop {P}"); time.sleep(1)
debug,test,rel=sys.argv[1:4]; sh("svc power stayon true"); sh("settings put global force_resizable_activities 1"); print(adb(f"install -r {test}")[-60:])
print(adb(f"install -r {debug}")[-60:]); sh(f"am start -n {P}/.Main"); time.sleep(3); sh("input keyevent 3")
for m in ("remove","late","back","backlate","front","full"):
    sh(f"echo {m} > /sdcard/Android/data/{P}/files/way"); host(); sh("logcat -c"); half("Trial"); time.sleep(5); shot("trial-"+m); time.sleep(11 if "late" in m else 0); print("TRIAL",m,seen()); [print("       >",l) for l in said()[:12]]; sh("input keyevent 3"); time.sleep(1); sys.stdout.flush()
print(adb(f"uninstall {P}")[-40:],adb(f"install -r {rel}")[-60:])
bad+=not go("not-the-assistant-fresh")
sh(f"am force-stop {P}"); time.sleep(1); bad+=not go("not-the-assistant-stopped")
sh(f"cmd role add-role-holder android.app.role.ASSISTANT {P}"); sh("settings put secure assist_screenshot_enabled 1"); sh("settings put secure assist_structure_enabled 1"); time.sleep(4)
for i in range(3): bad+=not go(f"assistant-{i}")
adb("root"); time.sleep(3); adb("wait-for-device"); sh("settings put secure voice_interaction_service none"); time.sleep(3); bad+=not go("assistant-chosen-but-not-running",18)
open("dev/code","w").write(str(1 if bad else 0))
