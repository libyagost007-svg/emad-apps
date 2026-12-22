import subprocess, os, sys, json
import numpy as np, soundfile as sf
from pesq import pesq
def sh(*a): subprocess.run(a, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
def load(p, sr):
    sh('ffmpeg','-y','-i',p,'-ac','1','-ar',str(sr),'-c:a','pcm_s16le','/tmp/_l.wav')
    x, _ = sf.read('/tmp/_l.wav', dtype='float32'); return np.ascontiguousarray(x)
src, mode = sys.argv[1], sys.argv[2]          # call.wav wb | line.wav nb
ref_path = 'clean.wav' if mode == 'wb' else 'nb8.wav'
psr = 16000 if mode == 'wb' else 8000
ref = load(ref_path, psr)
dur = len(ref) / psr
def chunked(a, b):
    w = 12 * psr; vals = []
    for i in range(0, len(a) - w, w):
        x, y = a[i:i+w], b[i:i+w]
        if np.sqrt(np.mean(x**2)) < 0.01: continue
        try: vals.append(pesq(psr, x, y, mode))
        except Exception: pass
    return float(np.mean(vals)) if vals else float('nan')
rows = []
cfgs = []
for app in ['audio', 'voip']:
    for sr in ([24000, 16000, 12000] if mode == 'wb' else [16000, 8000]):
        for br in [6, 8, 10, 12, 16]:
            cfgs.append((app, sr, br, False))
    cfgs.append((app, 16000 if mode=='wb' else 8000, 8, True))
    cfgs.append((app, 16000 if mode=='wb' else 8000, 10, True))
for app, sr, br, dtx in cfgs:
    name = f"{app}_{sr//1000}k_{br}kbps{'_dtx' if dtx else ''}"
    out = f"enc_{mode}_{name}.ogg"
    a = ['ffmpeg','-y','-i',src,'-ac','1','-ar',str(sr),'-c:a','libopus','-b:a',f'{br}k','-vbr','on','-application',app,'-frame_duration','20','-page_duration','1000000']
    if dtx: a += ['-dtx','1']
    sh(*a, out)
    kbmin = os.path.getsize(out) * 60 / dur / 1024
    deg = load(out, psr)
    n = min(len(ref), len(deg))
    q = chunked(ref[:n], deg[:n])
    sh('ffmpeg','-y','-i',out,'-ac','1','-ar','16000','-c:a','pcm_s16le',f"dec_{mode}_{name}.wav")
    rows.append((name, round(kbmin,1), round(q,2)))
    print(f"{mode} {name:26s} {kbmin:6.1f} KB/min  PESQ={q:.2f}", flush=True)
# reference PESQ of the uncompressed source itself vs clean
deg = load(src, psr); n=min(len(ref),len(deg))
print(f"{mode} source-no-codec PESQ={chunked(ref[:n], deg[:n]):.2f}")
