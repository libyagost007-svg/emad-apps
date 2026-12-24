#!/usr/bin/env python3
"""The shrunk build itself, driven from outside with taps only: a video with words and an effect to a finished file, and a photo to a shop card."""
import subprocess as sp, re, time, sys, os
P='ly.emad.laqta'; os.makedirs('dev/shots',exist_ok=True)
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
print(sh(f'install -r {sys.argv[1]}')); sh(f'shell pm grant {P} android.permission.POST_NOTIFICATIONS'); sh('logcat -c'); sh('shell settings put global hide_error_dialogs 1'); sh('shell am force-stop com.google.android.apps.nexuslauncher')  # the slow emulator's own launcher; our crashes are read from the log at the end
v=give('a/s/speech.mp4','Movies/speech.mp4','video'); p=give('a/s/handbag.jpg','Pictures/handbag.jpg','images')
sh('root'); time.sleep(3); sh('wait-for-device'); sh(f'shell am start -W -n {P}/.MainActivity'); time.sleep(2); D=f'/data/media/0/Android/data/{P}/files/speech'; sh(f'shell mkdir -p {D}'); sh(f'push model/ggml-small-q8_0.bin {D}/',300); own=sh(f'shell stat -c %U:%G /data/media/0/Android/data/{P}/files').strip(); sh(f'shell chown -R {own} {D}'); sh(f'shell chmod -R 777 {D}'); print(sh(f'shell ls -la {D}')); sh('unroot'); time.sleep(3); sh('wait-for-device'); print(sh('shell id'))  # root may not hand out a file's permission
send(v,'video/mp4'); find('قسّم هنا'); time.sleep(4); shot('s1_editor')
tap('التأثيرات'); tap('نبضة',sec=60); tap('النص',exact=True); tap('كتابة الكلام'); tap('ابدأ الكتابة'); t=time.time()
while time.time()-t<600:
    n=[a for a,_ in nodes() if re.fullmatch(r'النصوص [1-9]\d*',a)]
    if n: break
    time.sleep(3)
else: shot('nolines'); raise SystemExit('no lines were written')
print(n[0],round(time.time()-t),'s'); shot('s2_words'); time.sleep(4)
tap('تصدير',exact=True); tap('720',exact=True); tap('ابدأ التصدير'); t=time.time(); find('اكتمل التصدير',sec=400); print('export',round(time.time()-t),'s'); shot('s3_done'); tap('متابعة التعديل'); sh('shell input keyevent 4'); find('فيديو جديد')
send(p,'image/jpeg'); find('حفظ صورة جديدة'); time.sleep(2); tap('الخلفية'); tap('بلا مربع'); find('إنشاء بطاقة',sec=60); shot('s4_cut'); tap('إنشاء بطاقة'); find('تحويل إلى فيديو',sec=60); time.sleep(2); shot('s5_card'); tap('حفظ',exact=True,last=True); find('حُفظت البطاقة',sec=20)
c=sh(f'logcat -d -b crash'); assert P not in c, c[:3000]
print('SMOKE ok: the shrunk build edits, writes speech, exports, cuts out and makes a card')
