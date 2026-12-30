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
def until(f,s=30):
    t=time.time()+s
    while time.time()<t:
        r=f()
        if r: return r
        time.sleep(.8)
    return False
def screens(): return [tuple(x) for x in re.findall(r"darb screen (\S+ \S+) (\d+) (\d+)",adb("logcat -d -s chromium:I"))]
def see(name,s=40,after=0): return until(lambda: (lambda l: len(l)>after and l[-1][0]==name)(screens()),s)
def tap(top=None,low=None,x=.5):
    """a finger at a place given in the page's own points: from under the status bar, or up from the bottom edge"""
    it,ib=map(int,screens()[-1][1:]); k=W/312; y=(it+top)*k if low is None else H-(ib+low)*k; sh(f"input tap {int(W*x)} {int(y)}"); time.sleep(1.2)
def settle():
    """a phone that has just started for the first time restarts Google's own services and takes every open app down with them, so wait for that to end"""
    last=None; since=time.time(); t0=time.time()
    while time.time()-t0<150:
        p=sh("pidof com.google.android.gms.persistent").strip()
        if p!=last or not p: last=p; since=time.time()
        if time.time()-since>25: break
        time.sleep(2)
    print("services settled after",round(time.time()-t0),"s")
apk=sys.argv[1]; old=sys.argv[2] if len(sys.argv)>2 else ""; print("first file:",old or apk,adb(f"install -r {old or apk}",200)[-200:]); sh("svc power stayon true"); sh("settings put secure show_ime_with_hard_keyboard 0"); settle()
W,H=map(int,re.findall(r"(\d+)x(\d+)",sh("wm size"))[-1])
TOOK="depends on provider com.google.android.gms"
def took(): return adb("logcat -d -b system,main | grep 'Killing.*darb'").count(TOOK)
for go in range(3):
    n=len(screens()); k0=took(); t=time.time(); sh(f"am start -W -n {P}/.MainActivity"); a=see("- start",60,n); s1=round(time.time()-t,1); time.sleep(1); shot("1-first")
    if a: tap(low=220)
    b=a and see("r login",30,n+1)
    if b: tap(top=222); sh("input text Tareq"); time.sleep(.6); sh("input keyevent 66"); time.sleep(1); sh("input text 0912345678"); time.sleep(.8); sh("input keyevent 66"); time.sleep(1); shot("2-refused"); sh("input keyevent 111"); time.sleep(1); tap(low=137,x=.62); shot("2-sign"); tap(low=80)
    c=b and see("r code",20,n+2)
    if c: time.sleep(1.5); shot("2b-code"); tap(top=203)
    d=c and see("r home",20,n+3)
    if d or took()==k0: break
    print("Google's own services restarted and Android closed the app with them: once more from the start"); settle(); sh(f"pm clear {P}"); sh("input keyevent 3")   # what was half done is not carried over
ok("first screen",a); print("seconds to the first screen",s1); ok("sign in",b); ok("code shown",c); ok("signed in",d); time.sleep(1); shot("3-home"); time.sleep(2)
sh("input keyevent 3"); time.sleep(2); ok("nothing runs behind a rider with no ride",P+"/.Work" not in sh(f"dumpsys activity services {P}")); sh(f"am force-stop {P}"); time.sleep(1); n=len(screens()); sh(f"am start -W -n {P}/.MainActivity"); ok("still signed in after being closed",see("r home",40,n)); n=len(screens()); v0=sh(f"dumpsys package {P} | grep versionCode"); up=adb(f"install -r {apk}",200); v1=sh(f"dumpsys package {P} | grep versionCode"); ok("installs over what is there","Success" in up); print(v0.strip(),"->",v1.strip()); ok("a newer version took the place of the published one",v0!=v1) if old else None; sh(f"am start -W -n {P}/.MainActivity"); ok("still signed in after an update",see("r home",40,n)); time.sleep(3); shot("4-again"); n=len(screens()); tap(low=50,x=.62); ok("his list of rides opens",see("r trips",20,n)); shot("5-trips")
log=adb("logcat -d -b crash"); ok("no crash",P not in log); print(log[-1500:] if P in log else ""); print(re.findall(r"versionName=\S+|versionCode=\d+|targetSdk=\d+",sh(f"dumpsys package {P}"))[:3])
open("dev/code","w").write(str(1 if bad else 0)); sys.exit(1 if bad else 0)
