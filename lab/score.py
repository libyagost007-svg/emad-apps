import re, sys, unicodedata
def norm(t):
    t = re.sub(r'\[[^\]]*\]', ' ', t)
    t = re.sub(r'[\u064B-\u0652\u0640]', '', t)          # تشكيل وتطويل
    t = re.sub('[إأآا]', 'ا', t); t = t.replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
    t = re.sub(r'[^\w\s]', ' ', t)
    return t.split()
def ed(a, b):
    d = list(range(len(b) + 1))
    for i in range(1, len(a) + 1):
        p, d[0] = d[0], i
        for j in range(1, len(b) + 1):
            p, d[j] = d[j], min(d[j] + 1, d[j-1] + 1, p + (a[i-1] != b[j-1]))
    return d[len(b)]
ref = norm(open(sys.argv[1]).read().replace('SILENCE', ''))
hyp_raw = open(sys.argv[2]).read()
lines = [re.sub(r'^\[[^\]]*\]\s*', '', l).strip() for l in hyp_raw.splitlines() if l.strip()]
rep = sum(1 for i in range(1, len(lines)) if lines[i] and lines[i] == lines[i-1])
hyp = norm(hyp_raw)
w = ed(ref, hyp) / len(ref)
c = ed(list(''.join(ref)), list(''.join(hyp))) / len(''.join(ref))
print(f"WER={w*100:.1f}% CER={c*100:.1f}% words_ref={len(ref)} words_hyp={len(hyp)} repeated_lines={rep}")
