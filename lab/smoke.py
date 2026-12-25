"""The very file he installs: opens by a swipe in both modes, comes back after a restart, a kill and an update."""
import re, subprocess, sys, time
P="ly.emad.madd"; bad=0
def adb(c,t=90):
    try: return subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t).stdout
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c): return adb("shell "+c)
def ok(n,v):
    global bad; print(("PASS " if v else "FAIL ")+n,flush=True); bad+=not v
    if not v: shot("FAIL-"+re.sub(r"\W+","-",n))
def shot(n): subprocess.run(f"adb exec-out screencap -p > dev/{n}.png",shell=True)
def until(f,s=20):
    t=time.time()+s
    while time.time()<t:
        if f(): return True
        time.sleep(.7)
    return False
W,H=map(int,re.findall(r"(\d+)x(\d+)",sh("wm size"))[-1]); D=int(re.findall(r"density: (\d+)",sh("wm density"))[-1])/160
win=lambda n: n in sh("dumpsys window windows")
def swipe(off):     # point by point: on a slow emulator `input swipe` may lift the finger half way
    y=[int(H-1-off*D-330*D*k/6) for k in range(7)]
    sh("'"+";".join(f"input motionevent {'DOWN' if k==0 else 'MOVE'} {W//2} {v}" for k,v in enumerate(y))+f";input motionevent UP {W//2} {y[-1]}'")
def opens(n,off):
    sh("input keyevent 3"); time.sleep(1.2); swipe(off); r=until(lambda: win("madd-shade"),5)
    if not r and "restart" in n: print("(once more: a phone that has just started tells apps late that it is unlocked)"); time.sleep(8); swipe(off); r=until(lambda: win("madd-shade"),5)
    time.sleep(1.8); ok(n+": a swipe opens the shade",r and win("madd-shade")); shot(re.sub(r"\W+","-",n)); sh("input keyevent 4"); ok(n+": back closes it",until(lambda: not win("madd-shade"),5))
def restart():
    adb("reboot"); time.sleep(15); adb("wait-for-device",200); until(lambda: sh("getprop sys.boot_completed").strip()=="1",240); time.sleep(12); sh("input keyevent 82"); sh("wm dismiss-keyguard"); time.sleep(3)
apk=sys.argv[1]; prev=subprocess.run("curl -sfL -o prev.apk https://github.com/libyagost007-svg/emad-apps/releases/download/madd-v1.0/Madd-1.0.apk",shell=True).returncode==0
print(adb(f"install -r {'prev.apk' if prev else apk}",200)[-200:])
sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton"); time.sleep(5); sh("svc power stayon true")
for a in ("SYSTEM_ALERT_WINDOW","WRITE_SETTINGS"): sh(f"appops set {P} {a} allow")
sh("appops write-settings"); sh(f"cmd notification allow_dnd {P}"); sh(f"cmd notification allow_listener {P}/{P}.Notes"); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
sh(f"am start -W -n {P}/.MainActivity"); time.sleep(2); shot("first-screen")
sh(f"settings put secure enabled_accessibility_services {P}/{P}.FullService"); ok("full mode starts the shade",until(lambda: win("madd-strip"))); opens("full mode",3)
def caps(): m=re.search(r"مَدّ.*?capabilities=(\w+)",sh("dumpsys accessibility"),re.S); return m.group(1) if m else "?"
def plane(n):
    on=lambda: sh("settings get global airplane_mode_on").strip()=="1"; there=lambda: "com.android.settings" in "".join(l for l in sh("dumpsys activity activities").split("\n") if "ResumedActivity" in l)
    print(n,"service capabilities",caps())
    for want in (True,False):
        sh("input keyevent 3"); time.sleep(1.2); swipe(3); until(lambda: win("madd-shade"),6); time.sleep(2.5); sh(f"input tap {W//2} {int(H*.806)}"); y=until(lambda: on()==want,8 if "over" in n else 25)
        if not y and "over" in n: time.sleep(1); shot("needs-a-restart"); ok(n+": the service kept its old rights, so the page opens and says so",caps().isdigit() and not int(caps())&1 and there()); break
        ok(f"{n}: airplane mode {'on' if want else 'off'} with one press",y); time.sleep(3); shot(re.sub(r"\W+","-",f"plane-{n}-{want}")); ok(f"{n}: no page of the settings",not there()); sh("input keyevent 4"); time.sleep(1)
    sh("cmd connectivity airplane-mode disable"); sh("input keyevent 3")
if prev:
    print(adb(f"install -r {apk}",200)[-100:]); ok("over 1.0: comes back by itself, full mode still on",until(lambda: win("madd-strip"),40) and "FullService" in sh("settings get secure enabled_accessibility_services")); time.sleep(3); opens("over 1.0",3)
plane("over 1.0")
adb("logcat -d > dev/first.txt"); subprocess.run("gzip -f dev/first.txt",shell=True)
t=sh(f"dumpsys package {P}"); print(re.findall(r"versionName=\S+|versionCode=\d+|targetSdk=\d+",t)[:3])
time.sleep(20); sh("sync"); restart(); ok("comes back after a restart by itself",until(lambda: win("madd-strip"),60)); opens("after a restart",3); plane("after a restart")
adb("root"); time.sleep(3); adb("wait-for-device"); pid=sh(f"pidof {P}").strip(); sh(f"kill -9 {pid}"); time.sleep(1); ok("comes back after being killed",until(lambda: sh(f"pidof {P}").strip() not in ("",pid) and win("madd-strip"),60)); time.sleep(2); opens("after a kill",3)
print(adb(f"install -r {apk}",200)[-100:]); ok("comes back after an update",until(lambda: win("madd-strip"),40)); time.sleep(2); opens("after an update",3)
sh("settings delete secure enabled_accessibility_services"); time.sleep(3); ok("light mode takes over",until(lambda: win("madd-strip"))); opens("light mode",52)
sh("input keyevent 3"); time.sleep(1); swipe(52); time.sleep(1.5); sh("uiautomator dump --windows /sdcard/u.xml"); u=sh("cat /sdcard/u.xml"); m=re.search(r'content-desc="واي فاي[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',u) or re.search(r'text="واي فاي"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',u)
if m:
    x=[int(v) for v in m.groups()]; was="Wifi is enabled" in sh("cmd wifi status"); sh(f"input tap {(x[0]+x[2])//2} {(x[1]+x[3])//2}"); ok("Wi-Fi button changes Wi-Fi in the shrunk build",until(lambda: ("Wifi is enabled" in sh("cmd wifi status"))!=was,12)); shot("wifi-pressed")
else: ok("Wi-Fi button found",False); print(len(u), [x for x in re.findall(r'package="([^"]+)"',u)][:1], re.findall(r'content-desc="([^"]+)"',u)[:20])
log=adb("logcat -d -b crash"); ok("no crash",P not in log); print(log[-1500:] if P in log else "")
open("dev/code","w").write(str(1 if bad else 0)); sys.exit(1 if bad else 0)
