"""The very file he installs: opens, draws, keeps its data after a kill and an update over itself, and never crashes."""
import re, subprocess, sys, time
P="ly.emad.darb"; bad=0
def adb(c,t=90):
    try: return subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t).stdout
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb("shell "+c)
def shot(n): subprocess.run(f"adb exec-out screencap -p > dev/{n}.png",shell=True)
def ok(n,v):
    global bad; print(("PASS " if v else "FAIL ")+n,flush=True); bad+=not v
    if not v: shot("FAIL-"+re.sub(r"\W+","-",n)[:60])
def dump(): sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml"); return sh("cat /sdcard/u.xml")
def until(f,s=30):
    t=time.time()+s
    while time.time()<t:
        r=f()
        if r: return r
        time.sleep(.8)
    return False
def see(t,s=30): return until(lambda: t in dump(),s)
def spot(t):
    d=dump(); m=[x for x in re.findall(r'<node[^>]*>',d) if t in x]; m=[re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x) for x in m]; m=[tuple(map(int,x.groups())) for x in m if x]; return min(m,key=lambda b:(b[2]-b[0])*(b[3]-b[1])) if m else None
def tap(t):
    b=until(lambda: spot(t),20); ok("found "+t,bool(b))
    if b: sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(1)
apk=sys.argv[1]; print(adb(f"install -r {apk}",200)[-200:]); sh("svc power stayon true"); sh("settings put secure show_ime_with_hard_keyboard 0")
t=time.time(); sh(f"am start -W -n {P}/.MainActivity"); ok("first screen",see("كيف تستخدم",60)); print("seconds to the first screen",round(time.time()-t,1)); shot("1-first")
tap("راكب"); ok("sign in",see("رقم الهاتف")); W,H=map(int,re.findall(r"(\d+)x(\d+)",sh("wm size"))[-1])
f=[tuple(map(int,x)) for x in re.findall(r'class="android.widget.EditText"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',dump())]; ok("two boxes",len(f)==2)
for b,v in zip(f,("Tareq","0912345678")): sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); time.sleep(.7); sh("input text "+v); time.sleep(.7)
sh("input keyevent 111"); time.sleep(1); shot("2-sign"); tap("أرسل رمز التحقق"); ok("code shown",see("رمزك في هذه التجربة")); c=re.search(r'text="(\d{4})"',dump()); ok("four digits",bool(c)); 
if c: sh("input text "+c.group(1))
ok("signed in",see("إلى أين اليوم")); shot("3-home"); time.sleep(2); pid=sh(f"pidof {P}").strip()
sh("input keyevent 3"); time.sleep(2); ok("nothing runs behind a rider with no ride",P+"/.Work" not in sh(f"dumpsys activity services {P}")); sh(f"am force-stop {P}"); time.sleep(1); sh(f"am start -W -n {P}/.MainActivity"); ok("still signed in after being closed",see("إلى أين اليوم",40)); print(adb(f"install -r {apk}",200)[-60:]); sh(f"am start -W -n {P}/.MainActivity"); ok("still signed in after an update",see("إلى أين اليوم",40)); shot("4-again")
log=adb("logcat -d -b crash"); ok("no crash",P not in log); print(log[-1500:] if P in log else ""); print(re.findall(r"versionName=\S+|versionCode=\d+|targetSdk=\d+",sh(f"dumpsys package {P}"))[:3])
open("dev/code","w").write(str(1 if bad else 0)); sys.exit(1 if bad else 0)
