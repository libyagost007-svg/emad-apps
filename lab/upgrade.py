#!/usr/bin/env python3
"""Version 0.1 on the emulator with a document in it, then the new build installed over it: the document, its name and star must still be there, and take formatting.
Both builds are signed again with one throwaway key, because the emulator builds carry the debug key of the machine that made them. The phone build is checked against the real key elsewhere."""
import subprocess as sp, re, time, sys, os, glob
P='ly.emad.matn'; os.makedirs('dev/shots',exist_ok=True); MARK='UPGRADE77'
def sh(c,t=120): return sp.run('adb '+c,shell=True,capture_output=True,text=True,timeout=t).stdout
def nodes():
    for _ in range(12):
        sh('shell uiautomator dump /sdcard/w.xml'); x=sh('shell cat /sdcard/w.xml')
        if '<node' in x: return [(m[0] or m[1],[int(v) for v in re.findall(r'\d+',m[2])]) for m in re.findall(r'<node[^>]*? text="([^"]*)"[^>]*? content-desc="([^"]*)"[^>]*? bounds="([^"]*)"',x)]
        time.sleep(1)
    return []
def shot(n): sp.run(f'adb exec-out screencap -p > dev/shots/{n}.png',shell=True)
def find(t,sec=40):
    end=time.time()+sec; last=[]
    while time.time()<end:
        last=nodes(); w=[b for n,b in last if n=='Wait']
        if w: at(w[0])
        q=[b for n,b in last if t in n]
        if q: return q[-1]
        time.sleep(.5)
    shot('missing'); raise SystemExit(f'«{t}» never showed: '+' | '.join(n for n,_ in last if n))
def at(b): sh(f'shell input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(.9)
def tap(t): at(find(t)); print('tap',t)
def start(): sh(f'shell am start -W -n {P}/.MainActivity')
bt=sorted(glob.glob(os.environ['ANDROID_HOME']+'/build-tools/*'),key=lambda p:[int(x) for x in re.findall(r'\d+',p.split('/')[-1])])[-1]
if not os.path.exists('t.ks'): sp.run('keytool -genkeypair -keystore t.ks -storepass android -keypass android -alias t -keyalg RSA -keysize 2048 -validity 30 -dname CN=Throwaway',shell=True,check=True)
for src,dst in ((sys.argv[1],'old.apk'),(sys.argv[2],'new.apk')): sp.run(f'{bt}/apksigner sign --ks t.ks --ks-pass pass:android --ks-key-alias t --out {dst} {src}',shell=True,check=True)
sh('shell settings put global hide_error_dialogs 1'); sh(f'uninstall {P}'); r=sp.run('adb install old.apk',shell=True,capture_output=True,text=True); print('old',r.stdout,r.stderr); assert 'Success' in r.stdout
start(); find('Start your first document'); tap('New document'); time.sleep(2); sh(f'shell input text {MARK}sone'); sh('shell input keyevent 66'); sh('shell input text secondsline'); time.sleep(2); find('Saved'); sh('shell input keyevent 4'); time.sleep(1)
if any('Document text' in n for n,_ in nodes()): sh('shell input keyevent 4'); time.sleep(1)   # 0.2 closes the keyboard first
tap('Add to favourites' if any('Add to favourites' in n for n,_ in nodes()) else 'Favourite'); time.sleep(1); shot('u1_old'); sh(f'shell am force-stop {P}')
PAPER=any(k in sys.argv[1] for k in ('old03','old04'))
if PAPER: # a photographed page read in 0.3 and opened for editing on the photo
    sh('push app/src/androidTest/assets/prices.jpg /sdcard/Download/prices.jpg'); sh('shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/prices.jpg')
    for _ in range(10): # the picker lists the picture only after the phone has indexed it
        if 'prices.jpg' in sh('shell content query --uri content://media/external/images/media --projection _display_name'): break
        time.sleep(3); sh('shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/prices.jpg')
    start(); time.sleep(1); tap('Photographed paper'); time.sleep(1); tap('PDF or picture file'); time.sleep(3); shot('u1_picker'); tap('prices.jpg'); find('Picture of the paper and its corners',60); tap('Next'); find('Choose how',150); tap('Edit on the photo'); find('Tap the word you want to change'); shot('u1_paper'); time.sleep(1); sh(f'shell am force-stop {P}')
v=lambda: re.search(r'versionCode=(\d+)',sh(f'shell dumpsys package {P}'))[1]
a=v(); r=sp.run('adb install -r new.apk',shell=True,capture_output=True,text=True); print('new over old',r.stdout,r.stderr); assert 'Success' in r.stdout,'the new build does not install over the old one'; b=v(); print('versionCode',a,'->',b); assert int(b)>int(a)
sh('logcat -c'); start(); find(MARK); shot('u2_new'); tap('Favourites'); find(MARK); tap(MARK); time.sleep(2); t=' '.join(n for n,_ in nodes()); assert 'secondsline' in t,t; shot('u3_open')
tap('Font'); find('Arabic font'); shot('u4_panel'); tap('Bold'); sh('shell input keyevent 4'); time.sleep(1); at(find('secondsline')); time.sleep(1); sh('shell input keyevent 123'); sh('shell input text NEW'); time.sleep(2); find('Saved'); sh(f'shell am force-stop {P}'); start(); tap(MARK); time.sleep(1.5); assert 'NEW' in ' '.join(n for n,_ in nodes()); shot('u5_written')
if PAPER:
    sh('shell input keyevent 4'); time.sleep(1); sh(f'shell am force-stop {P}'); start(); time.sleep(1); tap('متجر النسيم'); find('Tap the word you want to change',60); shot('u6_paper'); print('the paper of 0.3 opens in the new version, ready to edit')
c=sh('logcat -d -b crash'); assert P not in c, c[:3000]
print('UPGRADE ok: written in the old version, still there and editable in the new version')
