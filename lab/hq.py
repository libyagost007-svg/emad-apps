# صدى بجودة «MP3»: نفس ملف 8 كيلوبت، ونقارنوا طرق الفك والتحسين والمرمّزات العصبية بـ MP3 192 وOpus 20.
import subprocess, os, sys, json
import numpy as np, soundfile as sf
from pesq import pesq
from pystoi import stoi
def sh(*a):
    return subprocess.run(a, check=True, capture_output=True, text=True).stdout
def wav(p, sr):
    sh('ffmpeg','-y','-i',p,'-ac','1','-ar',str(sr),'-c:a','pcm_s16le','/tmp/_l.wav'); x,_=sf.read('/tmp/_l.wav',dtype='float32'); return np.ascontiguousarray(x)
kind=sys.argv[1]
src='call.wav' if kind=='wa' else 'line.wav'          # اللي وصل في المكالمة نفسها (سقف أي تسجيل)
BW='wb' if kind=='wa' else 'nb'
dur=len(wav(src,16000))/16000
EQ='equalizer=f=180:t=q:w=1:g=2.5,equalizer=f=3200:t=q:w=1.2:g=1.5,equalizer=f=7000:t=q:w=1:g=-1'

def pcm(inp,outp): sh('ffmpeg','-y','-i',inp,'-f','s16le','-ac','1','-ar','16000',outp)
def vad_sched(inp,path):
    import webrtcvad
    x,_=sf.read(inp,dtype='int16'); v=webrtcvad.Vad(2); n=320; fl=[]
    for i in range(0,len(x)-n+1,n): fl.append(1 if v.is_speech(x[i:i+n].tobytes(),16000) else 0)
    out=fl[:]
    for i,s in enumerate(fl):
        if s:
            for j in range(max(0,i-3),min(len(fl),i+11)): out[j]=1
    open(path,'w').write('\n'.join(map(str,out))+'\n')
def gate(inp,sched,outp):
    x,_=sf.read(inp,dtype='float32'); fl=[int(l) for l in open(sched)]
    g=np.ones(len(x),dtype='float32')
    for i,s in enumerate(fl):
        if not s: g[i*320:(i+1)*320]=0.08
    g=np.convolve(g,np.ones(160,dtype='float32')/160,mode='same')
    sf.write(outp,(x*g).astype('float32'),16000,subtype='PCM_16')

# 1) صدى 8 الحالي بالضبط (نفس اللي في التطبيق): بوابة سكوت + نطاق + توزيع على الكلام + DTX، 8 كيلوبت للملف كله
band='highpass=f=70,lowpass=f=7600' if kind=='wa' else 'highpass=f=250,lowpass=f=3600'
sh('ffmpeg','-y','-i',src,'-af',band,'-ac','1','-ar','16000','-c:a','pcm_s16le','band.wav')
vad_sched('band.wav','sched.txt'); gate('band.wav','sched.txt','gate.wav'); pcm('gate.wav','gate.pcm')
target=8000*dur/8; lo,hi=6000,48000; best=None
for _ in range(14):
    mid=(lo+hi)//2
    sh('./s8/sada8enc','gate.pcm','s8.ogg','s8.pkts','sched.txt','60',BW,'1',str(mid),'6000')
    sz=os.path.getsize('s8.ogg')
    if sz<=target: best=(mid,sz); lo=mid+1
    else: hi=mid-1
mid,sz=best; sh('./s8/sada8enc','gate.pcm','s8.ogg','s8.pkts','sched.txt','60',BW,'1',str(mid),'6000')
s8kbps=sz*8/dur/1000
print(f'{kind}: صدى 8 الملف {s8kbps:.2f} كيلوبت (الكلام {mid/1000:.1f})',flush=True)

def dec(tag,lib,dc,rate,bwe):
    try:
        sh(f'./s8/dec_{lib}','s8.pkts','/tmp/d.pcm','60',str(dc),str(rate),str(bwe))
    except subprocess.CalledProcessError as e:
        print(f'  {tag}: ما اشتغلش ({e.stderr.strip()[:120]})',flush=True); return None
    sh('ffmpeg','-y','-f','s16le','-ar',str(rate),'-ac','1','-i','/tmp/d.pcm','-c:a','pcm_s16le',f'{tag}.wav'); return f'{tag}.wav'

V=[]  # (الاسم، الملف، كيلوبت)
sh('ffmpeg','-y','-i',src,'-c:a','libmp3lame','-b:a','192k','mp3_192.mp3'); V.append(('MP3 192 (المرجع)','mp3_192.mp3',192))
sh('ffmpeg','-y','-i',src,'-c:a','libopus','-b:a','20k','-application','voip','opus20.ogg'); V.append(('Opus 20 عادي','opus20.ogg',os.path.getsize('opus20.ogg')*8/dur/1000))
libs=[l for l in ('152','16') if os.path.exists(f's8/dec_{l}')]
for lib in libs:
    t=dec(f's8_{lib}_plain',lib,0,16000,0)
    if t: V.append((f'صدى 8 الحالي (فك عادي، opus {lib})',t,s8kbps))
    t=dec(f's8_{lib}_nolace',lib,7,16000,0)
    if t: V.append((f'صدى 8 + NoLACE (opus {lib})',t,s8kbps))
    t=dec(f's8_{lib}_bwe',lib,7,48000,1)
    if t:
        V.append((f'صدى 8 + NoLACE + توسيع لـ48 كيلو (opus {lib})',t,s8kbps))
        sh('ffmpeg','-y','-i',t,'-af',EQ,'-c:a','pcm_s16le',f's8_{lib}_bwe_eq.wav'); V.append((f'صدى 8 + NoLACE + توسيع + دفا (opus {lib})',f's8_{lib}_bwe_eq.wav',s8kbps))
# مرمّزات عصبية بنفس الحجم تقريباً
try:
    import torch, torchaudio
    from encodec import EncodecModel
    from encodec.utils import convert_audio
    m=EncodecModel.encodec_model_24khz(); m.set_target_bandwidth(6.0)
    a,sr=sf.read(src,dtype='float32'); x=torch.from_numpy(a).unsqueeze(0); x=convert_audio(x,sr,m.sample_rate,m.channels)
    with torch.no_grad():
        fr=m.encode(x.unsqueeze(0)); y=m.decode(fr)[0]
    sf.write('encodec6.wav',y.clamp(-1,1)[0].numpy(),m.sample_rate); V.append(('EnCodec 6 كيلوبت (عصبي)','encodec6.wav',6.0))
except Exception as e: print('EnCodec:',e,flush=True)
try:
    import dac, torch
    from audiotools import AudioSignal
    mp=dac.utils.download(model_type='44khz'); m=dac.DAC.load(mp); m.eval()
    a,sr=sf.read(src,dtype='float32'); sig=AudioSignal(torch.from_numpy(a)[None,None,:],sr)
    with torch.no_grad():
        c9=m.compress(sig, n_quantizers=9)
        y=m.decompress(c9)
    sf.write('dac8.wav',y.audio_data[0,0].cpu().numpy(),y.sample_rate); V.append(('DAC ≈7.7 كيلوبت (عصبي، 44 كيلو)','dac8.wav',9*86.13*10/1000))
except Exception as e: print('DAC:',e,flush=True)

# المقاييس: PESQ وSTOI مقارنة بالأصل، وDNSMOS/UTMOS بدون مرجع (قريبة من حكم الأذن)
ref16=wav(src,16000)
def align(ref,deg):
    a=ref[:160000]; best,lag=-1e18,0
    for L in range(0,4000,2):
        b=deg[L:L+len(a)]; n=min(len(a),len(b)); cc=float(np.dot(a[:n],b[:n]))
        if cc>best: best,lag=cc,L
    return deg[lag:]
def chunk_pesq(a,b):
    w=12*16000; v=[]
    for i in range(0,min(len(a),len(b))-w,w):
        x,y=a[i:i+w],b[i:i+w]
        if np.sqrt(np.mean(x**2))<0.01: continue
        try: v.append(pesq(16000,x,y,'wb'))
        except Exception: pass
    return float(np.mean(v)) if v else float('nan')
utm=None
try:
    import torch
    utm=torch.hub.load('tarepan/SpeechMOS:v1.2.0','utmos22_strong',trust_repo=True)
except Exception as e: print('UTMOS:',e,flush=True)
def utmos(p):
    if utm is None: return float('nan')
    import torch
    x=wav(p,16000); s=[]
    for i in range(0,len(x)-16000*8,16000*8):
        with torch.no_grad(): s.append(float(utm(torch.from_numpy(x[i:i+16000*8]).unsqueeze(0),16000)))
    return float(np.mean(s)) if s else float('nan')
dns=None
try:
    import onnxruntime as ort
    dns=ort.InferenceSession('sig_bak_ovr.onnx')
except Exception as e: print('DNSMOS:',e,flush=True)
def dnsmos(p):
    if dns is None: return (float('nan'),)*3
    x=wav(p,16000); L=int(9.01*16000); r=[]
    for i in range(0,len(x)-L,L):
        seg=x[i:i+L].astype('float32')[None,:]
        o=dns.run(None,{dns.get_inputs()[0].name:seg})[0][0]; r.append(o)
    if not r: return (float('nan'),)*3
    sig,bak,ovr=np.mean(r,axis=0)
    # معايرة P.835 الرسمية
    sig=-0.08397278*sig**2+1.22083953*sig+0.0052439; bak=-0.13166888*bak**2+1.60915514*bak-0.39604546; ovr=-0.06766283*ovr**2+1.11546468*ovr+0.04602535
    return (float(sig),float(bak),float(ovr))
rows=[]
for name,f,kb in V:
    d16=align(ref16,wav(f,16000)); n=min(len(ref16),len(d16))
    q=chunk_pesq(ref16[:n],d16[:n]); st=stoi(ref16[:n],d16[:n],16000,extended=False)
    u=utmos(f); s,b,o=dnsmos(f)
    rows.append(dict(name=name,file=f,kbps=round(kb,2),kbmin=round(kb*60/8,0),pesq=round(q,2),stoi=round(st,3),utmos=round(u,2),dns_sig=round(s,2),dns_ovr=round(o,2)))
    print(f'{kind} | {name} | {kb:.1f} كيلوبت | PESQ {q:.2f} | STOI {st:.3f} | UTMOS {u:.2f} | DNSMOS صوت {s:.2f} عام {o:.2f}',flush=True)
json.dump(rows,open(f'hq_{kind}.json','w',encoding='utf-8'),ensure_ascii=False,indent=1)
