#!/usr/bin/env python3
"""map.json (from tools/map.py) -> app/src/main/assets/www/map.json: names as the map writes them, his corrections, public places only."""
import json, re, sys
m = json.load(open(sys.argv[1])); FIX = {'غوط الحسان': 'غوط الحصان'}; AKA = {'غوط الحصان': ['غوط الحسان'], 'قبر جيرة': ['جيرة'], 'مستشفى الأبيار': ['المستشفى']}
AR = re.compile('[\u0600-\u06ff]'); DROP = re.compile('معسكر|بوابة|رماية|عسكري|قيادة|أمنية|امنية|تفتيش|سكن|منازل|مساكن|الجنائي|كنيسة|هوغو'); OKPIN = re.compile('صندوق|شركة|مديرية|الحرس|السجل|سجل|مفوضية|قاعة|بريد|مركز|محكمة|مكتب|مكتبة|حديقة|محطة|مصنع|المجلس|غابة|مجمع|المجمع|قلعة|وكيل|جوازات|مرور|هوتيل|فندق|منتزه|تاكسيات|ملعب|نادي')
def name(s): s = ' '.join(w for w in re.sub(r'[،,.()]+', ' ', s).split() if AR.search(w) or w.isdigit()); s = re.sub(r'\s*-\s*', ' - ', s).strip(' -'); s = s.replace('مستشفي', 'مستشفى').replace('صيدليه', 'صيدلية').replace('مقهي', 'مقهى').replace('مدينه', 'مدينة').replace(' الابيار', ' الأبيار').replace('مدرسه ', 'مدرسة '); return FIX.get(s, s)
P, seen = [], set()
for k, n, a, b in m['pois']:
    n = name(n)
    if len(n) < 3 or DROP.search(n) or (k == 'pin' and not OKPIN.search(n)): continue
    key = (n, round(a, 3), round(b, 3))
    if key in seen or n in ('مسجد', 'مدرسة', 'حديقة', 'البريد - '): continue
    seen.add(key); P.append([k, n, a, b]+([AKA[n]] if n in AKA else []))
L = []
for t, n, a, b in m['places']:
    n = name(n)
    if n and (n, round(a, 1)) not in seen: seen.add((n, round(a, 1))); L.append([{'city': 0, 'town': 1, 'village': 2}.get(t, 3), n, a, b]+([AKA[n]] if n in AKA else []))
m['pois'], m['places'] = P, sorted(L); m['names'] = [name(x) if x else '' for x in m['names']]
json.dump(m, open(sys.argv[2], 'w'), ensure_ascii=False, separators=(',', ':')); print(len(P), 'places,', len(L), 'towns'); print(' | '.join(p[1] for p in P if abs(p[2]-32.19) < .05 and abs(p[3]-20.6) < .05))
