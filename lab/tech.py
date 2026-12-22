# حجم/وضوح/تفريغ لكل تقنية على نفس المكالمة. يطلع جدول ونسخ wav مفكوكة للتفريغ والعينات.
import subprocess, os, sys
import numpy as np, soundfile as sf
from pesq import pesq
def sh(*a): subprocess.run(a, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
def load(p, sr):
    sh('ffmpeg','-y','-i',p,'-ac','1','-ar',str(sr),'-c:a','pcm_s16le','/tmp/_l.wav')
    x,_ = sf.read('/tmp/_l.wav', dtype='float32'); return np.ascontiguousarray(x)
def chunked(a, b, psr, mode):
    w = 12*psr; v=[]
    for i in range(0, len(a)-w, w):
        x,y=a[i:i+w],b[i:i+w]
        if np.sqrt(np.mean(x**2)) < 0.01: continue
        try: v.append(pesq(psr,x,y,mode))
        except Exception: pass
    return float(np.mean(v)) if v else float('nan')
src, mode = sys.argv[1], sys.argv[2]   # call.wav wb | line.wav nb
tag = 'wa' if mode=='wb' else 'line'
psr = 16000 if mode=='wb' else 8000
ref = load('clean.wav' if mode=='wb' else 'nb8.wav', psr)
dur = len(ref)/psr
sh('ffmpeg','-y','-i',src,'-ac','1','-ar','16000','-f','s16le','in.pcm')
sh('ffmpeg','-y','-i',src,'-af','afftdn=nf=-25,highpass=f=80','-ac','1','-ar','16000','-c:a','pcm_s16le','dn.wav')
sh('ffmpeg','-y','-i','dn.wav','-f','s16le','dn.pcm')
def ogg(inp, k, extra, name):
    out=f'{tag}_{name}.ogg'
    sh('ffmpeg','-y','-i',inp,'-ac','1','-ar','16000','-c:a','libopus','-b:a',f'{k}k','-vbr','on','-application','voip','-compression_level','10','-page_duration','1000000',*extra,out)
    return os.path.getsize(out)*60/dur/1024, out
def demo(pcm, k, dc, dtx, name):
    out=f'{tag}_{name}.wav'; a=['./opus/opus_demo','voip','16000','1',str(k*1000),'-complexity','10','-dec_complexity',str(dc)]
    if dtx: a.append('-dtx')
    sh(*a, pcm, '/tmp/o.pcm')
    sh('ffmpeg','-y','-f','s16le','-ar','16000','-ac','1','-i','/tmp/o.pcm','-c:a','pcm_s16le',out)
    return out
rows=[]
for k in [8,10,12,16]:
    size, f = ogg(src, k, [], f'{k}k_plain')
    rows.append((f'{k} kbps عادي', size, f))
for k in [8,10]:
    size, f = ogg('dn.wav', k, ['-dtx','1'], f'{k}k_denoise_dtx')
    rows.append((f'{k} kbps + تنظيف الضجة + DTX', size, f))
for k in [8,10]:
    sz = [r[1] for r in rows if r[0]==f'{k} kbps عادي'][0]
    rows.append((f'{k} kbps + تحسين Opus 1.5 عند السماع (NoLACE)', sz, demo('in.pcm', k, 7, False, f'{k}k_nolace')))
    sz2 = [r[1] for r in rows if r[0]==f'{k} kbps + تنظيف الضجة + DTX'][0]
    rows.append((f'{k} kbps + تنظيف + DTX + NoLACE', sz2, demo('dn.pcm', k, 7, True, f'{k}k_dn_dtx_nolace')))
src_q = chunked(ref, load(src, psr)[:len(ref)], psr, mode)
print(f'{tag} الأصل بدون ضغط: PESQ={src_q:.2f}')
for name, size, f in rows:
    d = load(f, psr); n=min(len(ref),len(d))
    q = chunked(ref[:n], d[:n], psr, mode)
    sh('ffmpeg','-y','-i',f,'-ac','1','-ar','16000','-c:a','pcm_s16le',f'dec_{os.path.splitext(f)[0]}.wav')
    print(f'{tag} | {name} | {size:.0f} KB/min | PESQ={q:.2f} | {f}', flush=True)
