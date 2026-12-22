# صدى 8: يقارن Opus 8/12/16/20 العادي بمنظومة صدى 8 على نفس العينة، بكل المقاييس.
import subprocess, os, sys, json, re
import numpy as np, soundfile as sf
from pesq import pesq
from pystoi import stoi
import webrtcvad
def sh(*a, out=False):
    r = subprocess.run(a, check=True, capture_output=True, text=True); return r.stdout
def wav(p, sr):
    sh('ffmpeg','-y','-i',p,'-ac','1','-ar',str(sr),'-c:a','pcm_s16le','/tmp/_l.wav'); x,_=sf.read('/tmp/_l.wav',dtype='float32'); return np.ascontiguousarray(x)
kind = sys.argv[1]          # wa | line
src = 'call.wav' if kind=='wa' else 'line.wav'
refp = 'clean.wav' if kind=='wa' else 'line_ref.wav'
csrc = 'cons_call.wav' if kind=='wa' else 'cons_line.wav'
BW = 'wb' if kind=='wa' else 'nb'
psr, pmode = (16000,'wb') if kind=='wa' else (8000,'nb')

def prep(inp, outp):
    # قبل الضغط: تنظيف الضجة بشبكة RNNoise مع خلطة من الأصل (عشان ما يطلعش معدني)، ومستوى ثابت، وقص الترددات اللي المكالمة ما فيهاش
    band = 'highpass=f=70,lowpass=f=7600' if kind=='wa' else 'highpass=f=250,lowpass=f=3600'
    sh('ffmpeg','-y','-i',inp,'-af',f'arnndn=m=sh.rnnn:mix=0.8,{band},dynaudnorm=f=250:g=15:p=0.7:m=8','-ac','1','-ar','16000','-c:a','pcm_s16le',outp)

def vad_sched(inp, path):
    x,_=sf.read(inp,dtype='int16'); v=webrtcvad.Vad(2); n=320; fl=[]
    for i in range(0,len(x)-n+1,n): fl.append(1 if v.is_speech(x[i:i+n].tobytes(),16000) else 0)
    # 200 مل بعد الكلام و60 قبله يقعدوا كلام (ما نقطعوش أطراف الحروف)
    out=fl[:]
    for i,s in enumerate(fl):
        if s:
            for j in range(max(0,i-3),min(len(fl),i+11)): out[j]=1
    open(path,'w').write('\n'.join(map(str,out))+'\n')
    return sum(out)/max(1,len(out))

def pcm(inp, outp): sh('ffmpeg','-y','-i',inp,'-f','s16le','-ac','1','-ar','16000',outp)

def enc(pcmf, tag, fms, bw, dtx, sp, si, sched):
    sh('./s8/sada8enc', pcmf, f'{tag}.ogg', f'{tag}.pkts', sched, str(fms), bw, str(dtx), str(sp), str(si))
    return os.path.getsize(f'{tag}.ogg')

def dec(tag, fms, dc, outwav):
    sh('./s8/sada8dec', f'{tag}.pkts', '/tmp/d.pcm', str(fms), str(dc))
    sh('ffmpeg','-y','-f','s16le','-ar','16000','-ac','1','-i','/tmp/d.pcm','-c:a','pcm_s16le',outwav)

def align(ref, deg):
    a=ref[:160000]; best,lag=-1e18,0
    for L in range(0,3000,2):
        b=deg[L:L+len(a)]; n=min(len(a),len(b))
        c=float(np.dot(a[:n],b[:n]))
        if c>best: best,lag=c,L
    return deg[lag:]

def resamp(x, sr_from, sr_to):
    if sr_from==sr_to: return x
    sf.write('/tmp/r_in.wav', x, sr_from); return wav('/tmp/r_in.wav', sr_to)

def phone(x, sr):
    # سماعة الجوال: تحت 300 وفوق 7 كيلو ما تطلعش تقريباً
    lo = 300; hi = min(7000, sr//2-200)
    sf.write('/tmp/p_in.wav', x, sr); sh('ffmpeg','-y','-i','/tmp/p_in.wav','-af',f'highpass=f={lo},lowpass=f={hi}','/tmp/p_out.wav')
    y,_=sf.read('/tmp/p_out.wav',dtype='float32'); return y

def chunk_pesq(a,b,sr,mode):
    w=12*sr; v=[]
    for i in range(0,min(len(a),len(b))-w,w):
        x,y=a[i:i+w],b[i:i+w]
        if np.sqrt(np.mean(x**2))<0.01: continue
        try: v.append(pesq(sr,x,y,mode))
        except Exception: pass
    return float(np.mean(v)) if v else float('nan')

from resemblyzer import VoiceEncoder, preprocess_wav
VE = VoiceEncoder('cpu')
def spk_sim(a,b):
    w=16000*8; s=[]
    for i in range(0,min(len(a),len(b))-w,w):
        x,y=a[i:i+w],b[i:i+w]
        if np.sqrt(np.mean(x**2))<0.01: continue
        ea=VE.embed_utterance(preprocess_wav(x,16000)); eb=VE.embed_utterance(preprocess_wav(y,16000))
        s.append(float(np.dot(ea,eb)/np.linalg.norm(ea)/np.linalg.norm(eb)))
    return float(np.mean(s)) if s else float('nan')

dur = len(wav(src,16000))/16000
pcm(src,'src.pcm')
open('all1.txt','w').write('1\n'*int(dur*50+100))
prep(src,'prep.wav'); pcm('prep.wav','prep.pcm')
speech = vad_sched('prep.wav','sched.txt')
print(f'{kind}: المدة {dur:.0f} ث، الكلام {speech*100:.0f}% من الوقت', flush=True)

variants=[]
for k in (8,12,16,20):
    sz=enc('src.pcm',f'{kind}_p{k}',20,'wb',0,k*1000,k*1000,'all1.txt'); variants.append((f'Opus {k} عادي',f'{kind}_p{k}',20,0,sz))
# صدى 8 أ: تجهيز + عرض النطاق حسب المكالمة + إطارات 60 مل، 8 ثابت
sz=enc('prep.pcm',f'{kind}_s8a',60,BW,0,8000,8000,'all1.txt'); variants.append(('صدى 8 أ: تجهيز+نطاق+60مل',f'{kind}_s8a',60,0,sz))
# صدى 8 ب: + توزيع البتات على الكلام (VAD) + DTX، والمعدل الكلي 8 بالضبط
target = 8000*dur/8
lo,hi=6000,48000; best=None
for _ in range(14):
    mid=(lo+hi)//2
    sz=enc('prep.pcm',f'{kind}_s8b',60,BW,1,mid,6000,'sched.txt')
    if sz<=target: best=(mid,sz); lo=mid+1
    else: hi=mid-1
mid,sz=best; enc('prep.pcm',f'{kind}_s8b',60,BW,1,mid,6000,'sched.txt')
print(f'{kind}: صدى 8 ب يعطي الكلام {mid/1000:.1f} كيلوبت والسكوت تقريباً صفر، والملف {sz*8/dur/1000:.2f} كيلوبت فعلياً', flush=True)
variants.append((f'صدى 8 ب: +توزيع على الكلام (الكلام {mid//1000}k)',f'{kind}_s8b',60,0,sz))
variants.append(('صدى 8 ج: ب + تحسين التشغيل NoLACE',f'{kind}_s8b',60,7,sz))
variants.append(('Opus 8 عادي + NoLACE بس',f'{kind}_p8',20,7,os.path.getsize(f'{kind}_p8.ogg')))

ref16 = wav(refp,16000); refp_s = wav(refp, psr)
rows=[]
for name,tag,fms,dc,sz in variants:
    out=f'dec_{tag}_dc{dc}.wav'; dec(tag,fms,dc,out)
    d16=align(ref16, wav(out,16000)); n=min(len(ref16),len(d16))
    dps=resamp(d16[:n],16000,psr); m=min(len(refp_s),len(dps))
    q=chunk_pesq(phone(refp_s[:m],psr),phone(dps[:m],psr),psr,pmode)
    st=stoi(ref16[:n],d16[:n],16000,extended=False)
    sim=spk_sim(ref16[:n],d16[:n])
    sf.write(f'al_{tag}_dc{dc}.wav', d16[:n], 16000)
    kbm=sz*60/dur/1024; kbps=sz*8/dur/1000
    rows.append(dict(name=name,tag=f'{tag}_dc{dc}',kbps=round(kbps,2),kbmin=round(kbm,1),pesq=round(q,2),stoi=round(st,3),spk=round(sim,3)))
    print(f"{kind} | {name} | {kbps:.2f} kbps | {kbm:.0f} KB/min | PESQ(سماعة) {q:.2f} | STOI {st:.3f} | تشابه الصوت {sim:.3f}", flush=True)
json.dump(rows, open(f'rows_{kind}.json','w',encoding='utf-8'), ensure_ascii=False)

# اختبار الحروف المتقاربة: نفس السلاسل على ملف الكلمات
pcm(csrc,'c.pcm'); cdur=len(wav(csrc,16000))/16000
prep(csrc,'cprep.wav'); pcm('cprep.wav','cprep.pcm'); vad_sched('cprep.wav','csched.txt')
open('call1.txt','w').write('1\n'*int(cdur*50+100))
for k in (8,12,16,20): enc('c.pcm',f'c_{kind}_p{k}',20,'wb',0,k*1000,k*1000,'call1.txt'); dec(f'c_{kind}_p{k}',20,0,f'cdec_{kind}_p{k}.wav')
enc('cprep.pcm',f'c_{kind}_s8b',60,BW,1,mid,6000,'csched.txt'); dec(f'c_{kind}_s8b',60,0,f'cdec_{kind}_s8b.wav'); dec(f'c_{kind}_s8b',60,7,f'cdec_{kind}_s8c.wav')
dec(f'c_{kind}_p8',20,7,f'cdec_{kind}_p8n.wav')
