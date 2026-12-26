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
    time.sleep(1); f=face(); shot(name); end=o[-1][1]; good=("BOARD" in end and f) or "BOARD" not in end and ("Main" in end or "Ask" in end) #"BOARD" in end or "Main" in end or "Ask" in end
    print(("PASS " if good else "FAIL ")+name,"| role",P in sh("cmd role get-role-holders android.app.role.ASSISTANT"),"| running",running(),"| frozen picture",f); [print("     ",a,b) for a,b in o]; [print("       >",l) for l in said()[:14]]; sys.stdout.flush(); sh("input keyevent 4"); time.sleep(1); sh("input keyevent 3"); time.sleep(1); return good
def way(v): sh(f"am start -n {P}/.Main"); time.sleep(3); sh("input keyevent 3"); sh(f"am force-stop {P}"); time.sleep(1)
debug,test,rel=sys.argv[1:4]; sh("svc power stayon true"); sh("settings put global force_resizable_activities 1"); print(adb(f"install -r {test}")[-60:])
print(adb(f"install -r {debug}")[-60:]); sh(f"am start -n {P}/.Main"); time.sleep(3); sh("input keyevent 3")
print(adb(f"uninstall {P}")[-40:],adb(f"install -r {rel}")[-60:])
bad+=not go("not-the-assistant-fresh")
sh(f"am force-stop {P}"); time.sleep(1); bad+=not go("not-the-assistant-stopped")
for _ in range(8):
    print("role:",sh(f"cmd role add-role-holder android.app.role.ASSISTANT {P}").strip()[:300]); time.sleep(3)
    if P in sh("cmd role get-role-holders android.app.role.ASSISTANT"): break
sh("settings put secure assist_screenshot_enabled 1"); sh("settings put secure assist_structure_enabled 1"); time.sleep(4)
if P not in sh("cmd role get-role-holders android.app.role.ASSISTANT"): print("FAIL the test itself: the role was not given"); bad+=1
for i in range(5):
    if i==3: sh(f"kill -9 {sh('pidof '+P).strip()}"); adb("root"); time.sleep(3); adb("wait-for-device"); sh(f"kill -9 {sh('pidof '+P).strip()}"); time.sleep(4) # as after a long time unused: everything starts anew
    bad+=not go(f"assistant-{i}")
adb("root"); time.sleep(3); adb("wait-for-device"); sh("settings put secure voice_interaction_service none"); time.sleep(3); [(go(f"assistant-chosen-but-not-running-{i}",10) or globals().__setitem__("bad",bad+1)) for i in range(2)]
open("dev/code","w").write(str(1 if bad else 0))
