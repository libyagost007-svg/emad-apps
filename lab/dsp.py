# نفس المكالمة، نفس الحجم: التركيبة الحالية مقابل تركيبات معالجة وضغط مختلفة (كلها من s8core.c اللي في التطبيق).
import subprocess, os, sys, json
import numpy as np, soundfile as sf
from pesq import pesq
from pystoi import stoi
kind = sys.argv[1]
meta = json.load(open('segs.json')); SEGS = meta['segs']; DUR = meta['dur']
def sh(*a): return subprocess.run([str(x) for x in a], check=True, capture_output=True, text=True).stdout
def wav16(p):
    sh('ffmpeg', '-y', '-i', p, '-ac', '1', '-ar', '16000', '-c:a', 'pcm_s16le', '/tmp/_m.wav'); x, _ = sf.read('/tmp/_m.wav', dtype='float32'); return x
ideal = sf.read('ideal16.wav', dtype='float32')[0]
NB, MB, WB, SWB = 0, 1, 2, 3
LEVEL, EQ, LIMIT, DEN = 1, 2, 4, 8
cur_bw = NB if kind == 'line' else WB
# (الاسم، المعدل، الأعلام، البوابة، الإطار، النطاق، التعقيد، الوصف)
V = [
    ('A_current', 16000, 0, 0.08, 60, cur_bw, 9, 'الحالي في صدى 1.01'),
    ('B_wide', 16000, 0, 0.08, 60, WB, 9, 'الحالي + نطاق عريض'),
    ('C_level', 16000, LEVEL | LIMIT, 0.08, 60, WB, 9, 'نطاق عريض + موازنة المستوى'),
    ('D_level_eq', 16000, LEVEL | LIMIT | EQ, 0.08, 60, WB, 9, 'موازنة + إبراز الحروف'),
    ('E_level_eq_dn', 16000, LEVEL | LIMIT | EQ | DEN, 0.08, 60, WB, 9, 'موازنة + إبراز + إزالة ضجة'),
    ('F_soft_gate', 16000, LEVEL | LIMIT | EQ | DEN, 0.15, 60, WB, 9, 'E + سكوت أطبع'),
    ('G_40ms', 16000, LEVEL | LIMIT | EQ | DEN, 0.08, 40, WB, 9, 'E بإطار 40 مل'),
    ('H_cx10', 16000, LEVEL | LIMIT | EQ | DEN, 0.08, 60, WB, 10, 'E بتعقيد 10'),
    ('I_mb', 16000, LEVEL | LIMIT | EQ | DEN, 0.08, 60, MB, 10, 'E بنطاق متوسط'),
    ('J_24k', 24000, LEVEL | LIMIT | EQ | DEN, 0.08, 60, SWB, 10, 'E على 24 كيلو ونطاق أعرض'),
]
def align(ref, deg):
    a = ref[:160000]; best, lag = -1e18, 0
    for L in range(0, 4000, 2):
        b = deg[L:L + len(a)]; n = min(len(a), len(b)); cc = float(np.dot(a[:n], b[:n]))
        if cc > best: best, lag = cc, L
    return deg[lag:]
def cat(x, role):
    return np.concatenate([x[s['a']:s['b']] for s in SEGS if s['role'] == role and s['b'] <= len(x)])
def cpesq(a, b):
    w = 8 * 16000; v = []
    for i in range(0, min(len(a), len(b)) - w, w):
        try: v.append(pesq(16000, a[i:i + w], b[i:i + w], 'wb'))
        except Exception: pass
    return float(np.mean(v)) if v else float('nan')
def lvl(x): return 10 * np.log10(np.mean(x ** 2) + 1e-12)
utm = None
try:
    import torch
    utm = torch.hub.load('tarepan/SpeechMOS:v1.2.0', 'utmos22_strong', trust_repo=True)
except Exception as e: print('UTMOS:', e, flush=True)
def utmos(x):
    if utm is None: return float('nan')
    import torch
    s = []
    for i in range(0, len(x) - 16000 * 8, 16000 * 8):
        with torch.no_grad(): s.append(float(utm(torch.from_numpy(x[i:i + 16000 * 8].copy()).unsqueeze(0), 16000)))
    return float(np.mean(s)) if s else float('nan')
dns = None
try:
    import onnxruntime as ort
    dns = ort.InferenceSession('sig_bak_ovr.onnx')
except Exception as e: print('DNSMOS:', e, flush=True)
def dnsmos(x):
    if dns is None: return (float('nan'),) * 3
    L = int(9.01 * 16000); r = []
    for i in range(0, len(x) - L, L):
        r.append(dns.run(None, {dns.get_inputs()[0].name: x[i:i + L].astype('float32')[None, :]})[0][0])
    if not r: return (float('nan'),) * 3
    sig, bak, ovr = np.mean(r, axis=0)
    sig = -0.08397278 * sig ** 2 + 1.22083953 * sig + 0.0052439; bak = -0.13166888 * bak ** 2 + 1.60915514 * bak - 0.39604546; ovr = -0.06766283 * ovr ** 2 + 1.11546468 * ovr + 0.04602535
    return float(sig), float(bak), float(ovr)
def measure(name, desc, kb, x):
    x = align(ideal, x); n = min(len(ideal), len(x)); x = x[:n]; ref = ideal[:n]
    nr, nd = cat(ref, 'near'), cat(x, 'near'); fr, fd = cat(ref, 'far'), cat(x, 'far')
    m = len(nr) and min(len(nr), len(nd)); k = min(len(fr), len(fd))
    s, b, o = dnsmos(x)
    row = dict(name=name, desc=desc, kbps=round(kb, 2), kbmin=round(kb * 60 / 8), near_stoi=round(stoi(nr[:m], nd[:m], 16000), 3),
               far_stoi=round(stoi(fr[:k], fd[:k], 16000), 3), near_pesq=round(cpesq(nr[:m], nd[:m]), 2), far_pesq=round(cpesq(fr[:k], fd[:k]), 2),
               near_db=round(lvl(nd), 1), far_db=round(lvl(fd), 1), gap_db=round(lvl(nd) - lvl(fd), 1),
               utmos=round(utmos(x), 2), dns_sig=round(s, 2), dns_bak=round(b, 2), dns_ovr=round(o, 2))
    print(f"{kind} | {name} | {desc} | {kb:.2f} كيلوبت | قريب STOI {row['near_stoi']} PESQ {row['near_pesq']} | بعيد STOI {row['far_stoi']} PESQ {row['far_pesq']} | الفرق {row['gap_db']} ديسيبل | UTMOS {row['utmos']} | DNSMOS {row['dns_sig']}/{row['dns_bak']}/{row['dns_ovr']}", flush=True)
    return row
rows = []
rec = wav16('phone.ogg')
rows.append(measure('0_phone', 'التسجيل الأصلي قبل صدى 8 (Opus 32)', os.path.getsize('phone.ogg') * 8 / DUR / 1000, rec))
for B in (8000, 24000):
    for name, rate, flags, gate, fms, bw, cx, desc in V:
        if name == 'I_mb' and B > 8000: continue
        tag = f'{name}_{B // 1000}'
        out = sh('./s8/s8cli', f'rec{rate // 1000}.pcm', rate, flags, gate, fms, bw, cx, B, f'{tag}.ogg', f'{tag}.pkts', f'{tag}.dsp.pcm').split()
        kb = os.path.getsize(f'{tag}.ogg') * 8 / DUR / 1000
        r = measure(tag, desc, kb, wav16(f'{tag}.ogg')); r['budget'] = B; r['speech_bps'] = int(out[0]); rows.append(r)
        # نفس الملف بفك محسّن وقت التشغيل (NoLACE) — الحجم ما يتبدلش
        if rate == 16000 and name in ('A_current', 'D_level_eq', 'E_level_eq_dn') and os.path.exists('s8/dec_152'):
            try:
                sh('./s8/dec_152', f'{tag}.pkts', '/tmp/d.pcm', fms, 7, 16000, 0)
                sh('ffmpeg', '-y', '-f', 's16le', '-ar', 16000, '-ac', 1, '-i', '/tmp/d.pcm', '-c:a', 'pcm_s16le', f'{tag}_nolace.wav')
                r2 = measure(tag + '+NoLACE', desc + ' + فك محسّن', kb, sf.read(f'{tag}_nolace.wav', dtype='float32')[0]); r2['budget'] = B; rows.append(r2)
            except subprocess.CalledProcessError as e: print('NoLACE:', e.stderr[:200], flush=True)
json.dump(rows, open(f'dsp_{kind}.json', 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
