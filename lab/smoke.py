#!/usr/bin/env python3
"""The shrunk build itself, driven from outside with taps only: a photo loses a thing and is saved, a page is read and saved, and orders in pictures are not obeyed."""
import subprocess as sp, re, time, sys, os
P='ly.emad.marsam'; os.makedirs('dev/shots',exist_ok=True)
def sh(c,t=90): return sp.run('adb '+c,shell=True,capture_output=True,text=True,timeout=t).stdout
def ui():
    for _ in range(12):
        sh('shell uiautomator dump /sdcard/w.xml'); x=sh('shell cat /sdcard/w.xml')
        if '<node' in x: return x
        time.sleep(1)
    return ''
def nodes():
    a=raw()
    for _ in range(3):
        w=[b for n,b in a if n=='Wait']
        if not w: break
        tap_at(w[0]); a=raw()
    return a
def raw(): return [(m[0] or m[1],[int(v) for v in re.findall(r'\d+',m[2])]) for m in re.findall(r'<node[^>]*? text="([^"]*)"[^>]*? content-desc="([^"]*)"[^>]*? bounds="([^"]*)"',ui())]
def find(t,sec=40,exact=False,last=False):
    end=time.time()+sec
    while time.time()<end:
        q=[b for n,b in nodes() if (n==t if exact else t in n)]
        if q: return q[-1 if last else 0]
        if any('Wait' == n for n,_ in nodes()): tap_at([b for n,b in nodes() if n=='Wait'][0])
        time.sleep(1)
    shot('missing'); raise SystemExit(f'«{t}» never showed: '+' | '.join(n for n,_ in nodes() if n))
def tap_at(b): sh(f'shell input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1)
def tap(t,**k): tap_at(find(t,**k)); print('tap',t)
def shot(n): sp.run(f'adb exec-out screencap -p > dev/shots/{n}.png',shell=True)
def give(f,to,kind):
    sh(f'push {f} /sdcard/{to}'); print(sh(f'shell content call --method scan_file --uri content://media --arg /sdcard/{to}')); time.sleep(2)
    q=sh(f"shell content query --uri content://media/external/{kind}/media --projection _id:_data"); i=[re.search(r'_id=(\d+)',l)[1] for l in q.splitlines() if os.path.basename(to) in l][-1]; return f'content://media/external/{kind}/media/{i}'
def send(u,m): sh(f'shell am start -W -a android.intent.action.SEND -d {u} -t {m} --eu android.intent.extra.STREAM {u} --grant-read-uri-permission -n {P}/.MainActivity')
sh('shell settings put global hide_error_dialogs 1'); print(sh(f'install -r {sys.argv[1]}')); sh('logcat -c'); sh('shell am force-stop com.google.android.apps.nexuslauncher')
def gone(t,sec=120):
    end=time.time()+sec
    while time.time()<end:
        if not any(t==n for n,_ in nodes()): return
        time.sleep(1)
    shot('busy'); raise SystemExit(f'«{t}» never went away')
p=give('a/s/smoke.jpg','Pictures/smoke.jpg','images'); q=give('a/s/pages/00_clean.jpg','Pictures/page.jpg','images')
send(p,'image/jpeg'); find('حفظ',exact=True,sec=90); gone('إيقاف'); time.sleep(1); shot('s1_photo'); b=find('الصورة',exact=True); W,H=1600,1200; k=min((b[2]-b[0])/W,(b[3]-b[1])/H); x=int((b[0]+b[2])/2+(520-W/2)*k); y=int((b[1]+b[3])/2+(780-H/2)*k); sh(f'shell input tap {x} {y}'); tap('إزالة وبناء الخلفية',sec=120); find('أُزيل العنصر',sec=120); shot('s2_removed'); tap('حفظ',exact=True); tap('JPEG بجودة الأصل'); find('حُفظت الصورة',sec=60); shot('s3_saved'); tap('متابعة التحرير')
send(q,'image/jpeg'); tap('قراءة النص',sec=90,exact=True); find('النص المقروء',sec=120); shot('s4_read'); sh('shell input keyevent 4'); time.sleep(1); tap('حفظ',exact=True); tap('ملف PDF'); find('حُفظ المستند',sec=60); shot('s5_page'); sh('shell input keyevent 4'); time.sleep(1); sh('shell input keyevent 4')
tap('تجارب الأوامر والأداء',sec=30); tap('ابدأ التجربة'); time.sleep(3); gone('إيقاف',700); time.sleep(1); shot('s6_orders'); t=[n for n,_ in nodes() if n]; print('orders:',' | '.join(t[:12])); i=t.index('نُفّذ'); assert t[i-1]=='0', t
c=sh('logcat -d -b crash'); assert P not in c, c[:3000]
print('SMOKE ok: the shrunk build removes a thing, reads a page, saves both and obeys no picture')
