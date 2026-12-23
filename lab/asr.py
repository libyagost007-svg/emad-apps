# نفس الصوت، نفس النص المرجعي: التفريغ الحالي في صدى مقابل محركات وإعدادات أدق. نقيسوا خطأ الحروف والكلمات والسرعة.
import subprocess, json, os, re, time, sys
def sh(*a): return subprocess.run([str(x) for x in a], check=True, capture_output=True, text=True)
P_DIALECT = open('prompt_dialect.txt', encoding='utf-8').read().strip()
P_WIDE = P_DIALECT + " الرصيد، تعبئة الرصيد، اضغط واحد، اضغط اثنين، باقات الإنترنت، خدمة العملاء، المدار، ليبيانا، الكرت، الشريحة."
def norm(t):
    t = re.sub(r'[\u064B-\u0652\u0640]', '', t)
    t = re.sub(r'[إأآٱ]', 'ا', t); t = t.replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
    t = re.sub(r'[^\u0621-\u064A0-9\s]', ' ', t)
    return ' '.join(t.split())
def ed(a, b):
    d = list(range(len(b) + 1))
    for i in range(1, len(a) + 1):
        p, d[0] = d[0], i
        for j in range(1, len(b) + 1):
            p, d[j] = d[j], min(d[j] + 1, d[j - 1] + 1, p + (a[i - 1] != b[j - 1]))
    return d[len(b)]
def score(ref, hyp):
    r, h = norm(ref), norm(hyp)
    return ed(r.split(), h.split()) / max(1, len(r.split())), ed(r.replace(' ', ''), h.replace(' ', '')) / max(1, len(r.replace(' ', '')))
MODELS = {'turbo_q8': 'm_turbo_q8.bin', 'v3_q5': 'm_v3_q5.bin', 'v3_q8': 'm_v3_q8.bin'}
# (الاسم، الموديل، شعاع البحث، الكلمات المساعدة، كاشف الكلام)
V = [
    ('A_now_turbo_greedy_vad', 'turbo_q8', 1, P_DIALECT, 'vad'),
    ('D_beam5_wide_novad', 'turbo_q8', 5, P_WIDE, None),
    ('H_beam5_wide_vad_soft', 'turbo_q8', 5, P_WIDE, 'soft'),
    ('I_greedy_wide_novad', 'turbo_q8', 1, P_WIDE, None),
]
samples = json.load(open('samples.json', encoding='utf-8'))
rows = []
for sname, wav, reftxt in samples:
    ref = open(reftxt, encoding='utf-8').read()
    dur = float(sh('ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', wav).stdout)
    for name, m, bs, prompt, vad in V:
        if not os.path.exists(MODELS[m]): print('ما فيش موديل', m, flush=True); continue
        args = ['./b/bin/whisper-cli', '-m', MODELS[m], '-f', wav, '-l', 'ar', '-t', '4', '-bs', bs, '-bo', 1 if bs == 1 else 5, '-np', '-nt', '-sns', '--prompt', prompt, '-et', '2.4', '-lpt', '-1.0']
        if vad == 'vad': args += ['--vad', '-vm', 'vad.bin']
        if vad == 'soft': args += ['--vad', '-vm', 'vad.bin', '--vad-threshold', '0.25', '--vad-min-speech-duration-ms', '120', '--vad-speech-pad-ms', '400', '--vad-min-silence-duration-ms', '300']
        t0 = time.time()
        try: out = sh(*args).stdout
        except subprocess.CalledProcessError as e: print(name, 'فشل', e.stderr[-300:], flush=True); continue
        el = time.time() - t0
        w, c = score(ref, out)
        rows.append(dict(sample=sname, name=name, wer=round(w, 3), cer=round(c, 3), rtf=round(el / dur, 2), text=' '.join(out.split())))
        print(f"{sname} | {name} | خطأ كلمات {w:.1%} | خطأ حروف {c:.1%} | السرعة {el / dur:.2f}× | {' '.join(out.split())[:160]}", flush=True)
json.dump(rows, open('asr_results.json', 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
