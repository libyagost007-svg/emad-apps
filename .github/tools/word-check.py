#!/usr/bin/env python3
"""يقيس دقة نص ملف PDF الخارج من WordRender مقابل نص ملف docx: python3 word-check.py مجلد-docx مجلد-pdf اسم...
يحتاج poppler-utils وpython-docx، وpypdfium2 إن وُجد (محرك القراءة نفسه في Android)."""
import sys, re, subprocess, unicodedata, difflib, collections
from docx import Document
try: import pypdfium2 as pdfium
except ImportError: pdfium = None
W = '{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
def norm(s): return re.sub('[\u00ad\u200b-\u200f\u202a-\u202e\u2066-\u2069]', '', unicodedata.normalize('NFKC', s))
def plain(s): return re.sub(r'\s+', '', norm(s)).translate(str.maketrans(')]}»', '([{«'))  # جهة القوس تختلف بين القارئات
def source(f):
    out = []
    for p in Document(f).element.body.iter(W + 'p'):
        if any(a.tag == W + 'p' for a in p.iterancestors()): pass
        t = ''
        for x in p.iter(W + 't', W + 'tab', W + 'br'):
            if next(a for a in x.iterancestors() if a.tag == W + 'p') is not p: continue
            t += x.text or '' if x.tag == W + 't' else ' '
        if t.strip(): out.append(t)
    return out
def score(src, txt):
    a, b = [plain(w) for p in src for w in p.split()], plain(txt); need = collections.Counter(a); miss = {w: n - b.count(w) for w, n in need.items() if b.count(w) < min(n, 1)}
    # كل سطر مصدر: أطول تطابق متصل بالترتيب
    full = sum(1 for p in src if plain(p) in b); return 1 - sum(max(0, v) for v in miss.values()) / max(1, len(a)), full / len(src), list(miss)[:5]
bad = 0
for n in sys.argv[3:]:
    src = source(f'{sys.argv[1]}/{n}.docx'); f = f'{sys.argv[2]}/{n}.pdf'
    r = {'poppler': subprocess.run(['pdftotext', f, '-'], capture_output=True, text=True).stdout}
    if pdfium: d = pdfium.PdfDocument(f); r['pdfium'] = '\n'.join(p.get_textpage().get_text_range() for p in d)
    fonts = [l for l in subprocess.run(['pdffonts', f], capture_output=True, text=True).stdout.splitlines()[2:]]; emb = all(re.search(r'\s(yes|no)\s+(yes|no)\s+(yes|no)\s+\d+\s+\d+$', l)[1] == 'yes' for l in fonts)
    s = {k: score(src, v) for k, v in r.items()}; print(f'{n:10} fonts {len(fonts)} embedded {emb}  ' + '  '.join(f'{k}: words {100*v[0]:.2f}% whole-paragraphs {100*v[1]:.1f}% {v[2] or ""}' for k, v in s.items())); bad += not emb or min(v[0] for v in s.values()) < .97
sys.exit(bad)
