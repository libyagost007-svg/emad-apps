import re, subprocess, sys, time, os
P="ly.emad.maddlab"; out=open("dev/log.txt","w")
def say(*a):
    s=" ".join(str(x) for x in a); print(s,flush=True); out.write(s+"\n"); out.flush()
def adb(c,t=60):
    try: return subprocess.run("adb "+c,shell=True,capture_output=True,text=True,timeout=t).stdout
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c,t=60): return adb("shell "+c,t)
def clear(): adb("logcat -c")
def log(): return [l.split("): ",1)[-1] for l in adb("logcat -d -s MADDLAB:I -v brief").splitlines() if "MADDLAB" in l]
def cmd(**k):
    s=f"am broadcast -n {P}/.Cmd"
    for a,b in k.items():
        if isinstance(b,bool): s+=f" --ez {a} {'true' if b else 'false'}"
        elif isinstance(b,int): s+=f" --ei {a} {b}"
        else: s+=f" -e {a} '{b}'"
    return adb(f'shell "{s}"')
def act(**k): sh(f"am start -n {P}/.Act --activity-single-top "+" ".join(f"--ez {a} true" for a in k)); time.sleep(1.6)
def top():
    m=re.search(r"(?:topResumedActivity|mResumedActivity|ResumedActivity)[=:].*? (\S+/\S+)",sh("dumpsys activity activities")); return m.group(1).rstrip("}") if m else "?"
def shot(n): subprocess.run(f"adb exec-out screencap -p > dev/{n}.png",shell=True)
API=int(sh("getprop ro.build.version.sdk")); D=int(re.findall(r"density: (\d+)",sh("wm density"))[-1])/160; W,H=map(int,re.findall(r"(\d+)x(\d+)",sh("wm size"))[-1])
say("API",API,"release",sh("getprop ro.build.version.release").strip(),"size",W,H,"d",D)
def swipe(x,off,up=300,ms=250,dx=0): sh(f"input swipe {int(x)} {int(H-1-off*D)} {int(x+dx*D)} {int(H-off*D-up*D)} {ms}")
def nav(g):
    a="com.android.internal.systemui.navbar."; sh(f"cmd overlay enable-exclusive --category {a}{'gestural' if g else 'threebutton'}"); time.sleep(6); say("== nav mode",sh("settings get secure navigation_mode").strip())
def one(tag,x,off,**k):
    act(); clear(); swipe(x,off,**k); time.sleep(.9); l=log(); t=top()
    ev=[a for a in l if a.startswith(("S ","APP"))]
    say(f"{tag} off={off} x={int(x/D)}dp", "| strip:",";".join(e for e in ev if e[0]=="S") or "nothing","| app:",";".join(e for e in ev if e[0]=="A") or "-","| top:", "app" if P in t else t)
def main(part):
    global MODES; MODES={'0':(False,),'1':(True,)}.get(part[-1],(True,False))
    adb("install -r a.apk"); sh(f"appops set {P} SYSTEM_ALERT_WINDOW allow"); sh(f"appops set {P} WRITE_SETTINGS allow"); sh(f"cmd notification allow_dnd {P}"); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); sh(f"pm grant {P} android.permission.BLUETOOTH_CONNECT")
    sh("settings put secure immersive_mode_confirmations confirmed"); sh("svc power stayon true"); act(); sh(f"am start-foreground-service -n {P}/.Fg"); sh(f"settings put secure enabled_accessibility_services {P}/{P}.A11y"); time.sleep(3); say(log())
    {"map":mapping,"rest":rest,"ctl":ctl,"quick":quick}["quick" if part=="quick" else part[:4].strip("01")]()
def mapping():
    for g in MODES:
        nav(g)
        for host in ("fgs","a11y"):
            cmd(cmd="off",host="fgs"); cmd(cmd="off",host="a11y"); act(); clear(); cmd(cmd="strip",host=host,h=100); time.sleep(1); say("--",host,log())
            for x in (W*.5,W-20*D):
                for off in (1,6,12,18,24,30,36,42,50,60,80): one(host,x,off)
            for off in (12,30): one(host+" slow",W*.5,off,ms=800)
            for off in (6,12,24): one(host+" short 60dp",W*.5,off,up=60)
            cmd(cmd="off",host=host)
        # strip along the right edge, vertical swipe, with and without the exclusion
        for host in ("fgs","a11y"):
            for ex in (False,True):
                act(); cmd(cmd="strip",host=host,g=85,w=24,h=180,y=48,excl=ex); time.sleep(1)
                for xo in (2,10,20):
                    for off in (60,140): one(f"{host} side excl={ex}",W-1-xo*D,off,up=250)
                cmd(cmd="off",host=host)
def quick():
    B="ly.emad.maddbank"; adb("install -r bank.apk")
    for g in (False,True):
        nav(g)
        for host in ("fgs","a11y"):
            cmd(cmd="off",host="fgs"); cmd(cmd="off",host="a11y"); act(); clear(); cmd(cmd="strip",host=host,h=100); time.sleep(1)
            for off in (1,6,12,18,24,30,34,38,44,50,60): one(host,W*.5,off)
            for off in (6,20,40): one(host+" slow",W-20*D,off,ms=800)
            for ex in ("","--ez hide true"):
                sh(f"am force-stop {B}"); sh(f"am start -n {B}/ly.emad.maddlab.Act {ex}"); time.sleep(2.5); clear(); swipe(W*.5,56); time.sleep(.8); say(f"other app {ex or 'plain'} {host}: ",log()); shot(f"bank-{g}-{host}-{len(ex)}")
            clear(); sh("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS"); sh("cmd statusbar expand-notifications"); time.sleep(1.5); swipe(W*.5,56); time.sleep(.8); say("over the system shade",host,log()); sh("cmd statusbar collapse"); time.sleep(1)
        # how soon may a tap be handed on
def rest():
    for g in MODES:
        nav(g)
        for host in ("fgs","a11y"):
            for alt in (False,True):
                cmd(cmd="off",host="fgs"); cmd(cmd="off",host="a11y"); act(); clear(); cmd(cmd="strip",host=host,h=90,alt=alt); time.sleep(1.2); say("##",host,"alt",alt,[a for a in log() if "INSETS" in a or "STRIP" in a])
                clear(); act(ime=1); time.sleep(2); say("keyboard:",[a for a in log() if "INSETS" in a]); shot(f"ime-{host}-{g}-{alt}")
                clear(); sh(f"input tap {W//2} {int(H-60*D)}"); time.sleep(.6); say("tap over keyboard bottom row:",log())
                sh("input keyevent 4"); time.sleep(1)
            clear(); act(full=1); time.sleep(1.5); say("full screen:",[a for a in log() if "INSETS" in a])
            for off in (2,12,30):
                clear(); swipe(W*.5,off); time.sleep(.5); say(f"full screen swipe off={off}:",log(),"top",top()); time.sleep(4)
            clear(); act(hide=1); time.sleep(1); w=sh("dumpsys window windows"); b=w.split("maddlab-strip",1)[-1][:6000]; say("bank-like window hides overlays: isVisible",re.findall(r"isVisible=(\w+)",b)[:1],"policyVis",re.findall(r"(?:mPolicyVisibility|mHasSurface|isOnScreen)=(\w+)",b)[:2])
            clear(); swipe(W*.5,40); time.sleep(.5); say("   swipe there:",log()); act()
        # tap handed on to the app below
        cmd(cmd="strip",host="a11y",h=90,replay=True); time.sleep(1)
        for off in (55,70):
            act(); clear(); sh(f"input tap {W//2} {int(H-off*D)}"); time.sleep(1); say("tap passed on:",log())
        # landscape
        sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation 1"); time.sleep(3); clear(); act()
        for off in (2,12,30,50): 
            clear(); sh(f"input swipe {H//2} {int(W-1-off*D)} {H//2} {int(W-off*D-200*D)} 250"); time.sleep(.7); say(f"landscape a11y off={off}:",log(),top()); act()
        sh("settings put system user_rotation 0"); time.sleep(2)
        # lock screen
        sh("locksettings set-pin 1111"); 
        for host in ("fgs","a11y"):
            cmd(cmd="off",host="fgs"); cmd(cmd="off",host="a11y"); cmd(cmd="strip",host=host,h=60); time.sleep(1); sh("input keyevent 223"); time.sleep(2); sh("input keyevent 224"); time.sleep(2); shot(f"lock-{host}-{g}"); clear(); swipe(W*.5,20); time.sleep(1); say("lock screen",host,log(), re.findall(r"mDreamingLockscreen=\w+|isKeyguardShowing=\w+",sh("dumpsys window"))[:2])
            sh("input keyevent 82"); time.sleep(1); sh("input text 1111"); sh("input keyevent 66"); time.sleep(2)
        sh("locksettings clear --old 1111")
    # events when the service is switched off by the app itself
    clear(); cmd(cmd="disable"); time.sleep(2); say("disableSelf:",log(),sh("settings get secure enabled_accessibility_services").strip())
def ctl():
    say("target",re.findall(r"targetSdk=(\d+)",sh(f"dumpsys package {P}"))[:1]); 
    def run(tag):
        say("-- controls",tag); act(); sh("input keyevent 3"); time.sleep(2)
        for n,v in (("wifi",0),("wifi",1),("bt",0),("bt",1),("bt",0),("bt",1),("torch",1),("torch",0),("auto",0),("bright",40),("bright",200),("rot",1),("rot",0),("timeout",120000),("vol3",2),("vol3",9),("vol2",2),("vol2",5),("vol4",3),("vol5",3),("vol0",3),("ringer",1),("ringer",2),("ringer",0),("ringer",2),("dnd",2),("dnd",3),("dnd",1),("key",85)):
            clear(); cmd(cmd="ctl",n=n,v=v); time.sleep(4 if n in("wifi","bt") else 2.6); say("  ",[a for a in log() if "CTL" in a or "CMD" in a])
        say("audio notes:",[l.strip() for l in sh("dumpsys audio").splitlines() if "ardening" in l and P in l][-4:])
    run("service started from the app")
    for a in ("android.settings.panel.action.INTERNET_CONNECTIVITY","android.settings.panel.action.WIFI","android.settings.AIRPLANE_MODE_SETTINGS","android.settings.TETHER_SETTINGS","android.settings.WIFI_TETHERING_SETTING","android.settings.LOCATION_SOURCE_SETTINGS","android.settings.BATTERY_SAVER_SETTINGS","android.settings.NFC_SETTINGS","android.settings.BLUETOOTH_SETTINGS","android.settings.DATA_USAGE_SETTINGS","android.settings.NETWORK_OPERATOR_SETTINGS"):
        for host in ("fgs","a11y"):
            sh("input keyevent 3"); time.sleep(1.5); clear(); cmd(cmd="strip",host=host,h=20); cmd(cmd="open",host=host,a=a); time.sleep(2.5); say("open",host,a.split(".")[-1],[x for x in log() if "OPEN" in x or "CMD" in x],top()); cmd(cmd="off",host=host)
    sh("input keyevent 3")
    for n in (5,6,8,9): clear(); cmd(cmd="global",n=n); time.sleep(2); say("global",n,log()); sh("input keyevent 224"); sh("wm dismiss-keyguard"); sh("input keyevent 4")
    # accessibility host alone, no foreground service
    sh(f"am stopservice -n {P}/.Fg"); time.sleep(2); say(sh(f"dumpsys activity services {P} | grep -c isForeground=true").strip()); run("accessibility service alone")
    # after a restart of the phone, the service comes up by itself
    sh("settings delete secure enabled_accessibility_services"); adb("reboot"); time.sleep(20); adb("wait-for-device",300)
    for i in range(100):
        if sh("getprop sys.boot_completed").strip()=="1": break
        time.sleep(3)
    time.sleep(40); say("after restart:",log(),"foreground",sh(f"dumpsys activity services {P} | grep -c isForeground=true").strip()); 
    say("-- controls after restart")
    for n,v in (("vol3",3),("vol3",10),("vol2",3),("vol2",6),("ringer",1),("ringer",2),("wifi",0),("wifi",1),("bright",90)):
        clear(); cmd(cmd="ctl",n=n,v=v); time.sleep(3); say("  ",[a for a in log() if "CTL" in a or "CMD" in a])
    say("audio notes:",[l.strip() for l in sh("dumpsys audio").splitlines() if "ardening" in l and P in l][-4:])
main(sys.argv[1])
