#!/usr/bin/env python3
"""The shrunk build itself, driven from outside: write, kill it a second later, reopen and find the text. Nothing written may reach logcat or the settings file."""
import subprocess as sp, re, time, sys, os
P='ly.emad.matn'; os.makedirs('dev/shots',exist_ok=True); MARK='SMOKEMARK77'
def sh(c,t=90): return sp.run('adb '+c,shell=True,capture_output=True,text=True,timeout=t).stdout
def raw():
    for _ in range(12):
        sh('shell uiautomator dump /sdcard/w.xml'); x=sh('shell cat /sdcard/w.xml')
        if '<node' in x: return [(m[0] or m[1],[int(v) for v in re.findall(r'\d+',m[2])]) for m in re.findall(r'<node[^>]*? text="([^"]*)"[^>]*? content-desc="([^"]*)"[^>]*? bounds="([^"]*)"',x)]
        time.sleep(1)
    return []
def find(t,sec=40):
    end=time.time()+sec; last=[]
    while time.time()<end:
        last=raw(); w=[b for n,b in last if n=='Wait']
        if w: at(w[0])
        q=[b for n,b in last if t in n]
        if q: return q[0]
        time.sleep(.5)
    shot('missing'); raise SystemExit(f'«{t}» never showed: '+' | '.join(n for n,_ in last if n))
def at(b): sh(f'shell input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(.8)
def tap(t): at(find(t)); print('tap',t)
def shot(n): sp.run(f'adb exec-out screencap -p > dev/shots/{n}.png',shell=True)
sh('shell settings put global hide_error_dialogs 1'); print(sh(f'install -r {sys.argv[1]}')); sh('logcat -c'); sh('shell am force-stop com.google.android.apps.nexuslauncher')
def start(): t=sh(f'shell am start -W -n {P}/.MainActivity'); m=re.search(r'TotalTime: (\d+)',t); return int(m[1]) if m else -1
print('cold start',start(),'ms'); find('Start your first document'); shot('s1'); tap('New document'); time.sleep(2)
sh(f'shell input text {MARK}first'); time.sleep(1.3); sh(f'shell am force-stop {P}'); print('killed'); print('start again',start(),'ms'); find(MARK+'first'); shot('s2_after_kill')
tap(MARK+'first'); time.sleep(2); at([b for n,b in raw() if MARK in n][-1])   # the last one is the text itself, the first is the title
time.sleep(1); sh('shell input keyevent 123'); sh('shell input text %ssecond'); time.sleep(1.5); shot('s3'); sh(f'shell am kill {P}'); sh('shell input keyevent 3'); time.sleep(1); sh(f'shell am force-stop {P}'); start(); find('Last edit'); tap(MARK+'first'); time.sleep(1.5); shot('s4'); assert any('second' in n for n,_ in raw()), raw()
sh('shell input keyevent 4'); time.sleep(1); tap('Settings'); find('Appearance'); tap('Dark'); shot('s5_dark'); tap('العربية'); find('المظهر'); shot('s6_ar'); tap('بياناتك على الهاتف'); find('الحجم على الهاتف'); sh('shell input keyevent 4'); time.sleep(1); tap('المستندات'); find('آخر تعديل')
# only leaks count: the text must not be in the log, nor in the settings file
log=sh('logcat -d'); bad=[l for l in log.splitlines() if MARK in l and 'input' not in l.lower() and 'adbd' not in l]; print('log lines with the text:',len(bad)); assert not bad, bad[:5]
sh('root'); time.sleep(3); sh('wait-for-device'); x=sh(f'shell "cat /data/data/{P}/shared_prefs/*.xml"'); assert '<map' in x and MARK not in x, x; print('settings file:',re.sub(r'\s+',' ',x)[:300])
c=sh('logcat -d -b crash'); assert P not in c, c[:3000]
print('SMOKE ok: the shrunk build keeps what was written a second before it was killed')
