# everything the device tests look at. Pages are drawn here from made-up sentences; photos are fetched for the run only and never published
import sys, os, json, random, zipfile, urllib.request, concurrent.futures as cf, numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.path.dirname(__file__)); import pages
O = 's'; [os.makedirs(f'{O}/{d}', exist_ok=True) for d in ('pages', 'photos', 'small')]
T = {}
for i, (f, kind, im, g, M) in enumerate(pages.allpages(10, seed=31)):
    n = f'{i:02d}_{kind}.jpg'; Image.fromarray(im).save(f'{O}/pages/{n}', quality=90); T[n] = {'font': f, 'kind': kind, 'lines': [t for t, _ in g]}
json.dump(T, open(f'{O}/pages/truth.json', 'w'), ensure_ascii=False)
# harder pages for the question «is it a page»: a card on a table, a corner of a page, one word, a dark page, a pale page, a form, a receipt, a certificate with a seal
rng = random.Random(9); nr = np.random.default_rng(9); F = os.path.join(os.path.dirname(__file__), '../app/src/main/assets/fonts/'); L = lambda f, s: ImageFont.truetype(F + f + '.ttf', s, layout_engine=ImageFont.Layout.RAQM)
def put(d, x, y, t, f, c, a='ra'): d.text((x, y), t, font=f, fill=c, anchor=a, direction='rtl' if any('\u0600' <= k <= '\u06ff' for k in t) else 'ltr')
def table(w, h, c): b = np.zeros((h, w, 3), np.float32) + c; b += cv2.GaussianBlur(nr.normal(0, 60, (h, w, 1)).astype(np.float32), (0, 0), 9)[..., None] * 1.5; b += nr.normal(0, 3, b.shape); return np.clip(b, 0, 255).astype(np.uint8)
def lay(doc, w=1600, h=1200, k=.5, turn=8, c=(96, 70, 52)): # a small sheet photographed on a table
    b = table(w, h, c); a = np.array(doc); q = k * w / a.shape[1]; M = cv2.getRotationMatrix2D((a.shape[1] / 2, a.shape[0] / 2), turn, q); M[:, 2] += [w / 2 - a.shape[1] / 2, h / 2 - a.shape[0] / 2]; m = cv2.warpAffine(np.full(a.shape[:2], 255, np.uint8), M, (w, h)); o = cv2.warpAffine(a, M, (w, h), flags=cv2.INTER_AREA); return np.where(m[..., None] > 127, o, b).astype(np.uint8)
def card(bg=(20, 60, 90), fg=(240, 240, 235)):
    im = Image.new('RGB', (1000, 630), bg); d = ImageDraw.Draw(im); put(d, 930, 60, 'بطاقة عضوية', L('cairo_b', 60), fg); put(d, 930, 200, 'الاسم: سالم المثال', L('tajawal', 46), fg); put(d, 930, 280, 'رقم العضوية 00125', L('tajawal', 46), fg); put(d, 930, 360, 'تنتهي في 2028/05', L('tajawal', 46), fg); d.rounded_rectangle((60, 180, 330, 500), 20, fill=(150, 170, 180)); return im
def sheet(paper, ink, seal=True):
    im = Image.new('RGB', (1240, 1754), paper); d = ImageDraw.Draw(im); put(d, 620, 200, 'شهادة مشاركة', L('amiri_b', 90), ink, 'ma'); put(d, 620, 420, 'نشهد أن المتدرب أتم الدورة بنجاح', L('naskh', 48), ink, 'ma'); put(d, 620, 520, 'وذلك في قاعة التدريب الكبرى', L('naskh', 48), ink, 'ma'); put(d, 1100, 1300, 'التوقيع', L('naskh', 44), ink); d.line([(800, 1450), (860, 1390), (900, 1460), (960, 1380), (1010, 1450)], fill=(20, 30, 120), width=6)
    if seal: d.ellipse((180, 1250, 460, 1530), outline=(30, 60, 160), width=8); put(d, 320, 1365, 'ختم تجريبي', L('kufi', 34), (30, 60, 160), 'ma')
    return im
H = {'card_on_table': lay(card(), k=.45), 'card_close': lay(card(), k=.8, turn=-4), 'card_small': lay(card(), k=.2, turn=15), 'certificate': np.array(sheet((250, 247, 236), (30, 30, 34))), 'certificate_table': lay(sheet((250, 247, 236), (30, 30, 34)), k=.38, turn=5), 'dark_page': np.array(sheet((36, 40, 46), (232, 232, 228))), 'pale_page': np.array(sheet((250, 250, 248), (205, 205, 202)))}
a, g = pages.page(rng, F + 'naskh.ttf'); g = [(t, [int(v) for v in b]) for t, b in g]; t, b = g[3]; H['one_line'] = a[max(0, b[1] - 20):b[3] + 20, max(0, b[0] - 20):b[2] + 20]; H['one_word'] = a[max(0, b[1] - 14):b[3] + 14, b[2] - 170:b[2] + 14]; H['corner'] = a[:500, 700:]; H['blank_area'] = a[-150:, :]; H['three_lines'] = a[g[3][1][1] - 30:g[5][1][3] + 30]
a2, _ = pages.shot(a, rng, nr, 1.6); H['bad_light'] = a2; H['turned'] = np.rot90(a).copy(); H['upside_down'] = np.rot90(a, 2).copy(); H['tiny'] = cv2.resize(a, (248, 350), interpolation=cv2.INTER_AREA); H['blurred'] = cv2.GaussianBlur(a, (0, 0), 3.2)
rc = Image.new('RGB', (420, 1100), (246, 245, 240)); d = ImageDraw.Draw(rc); [put(d, 390, 60 + 62 * i, t, L('tajawal', 34), (50, 50, 55)) for i, t in enumerate(['متجر المثال', 'خبز 2.500', 'حليب 6.750', 'أرز 14.000', 'المجموع 23.250', 'شكرا لزيارتكم'])]; H['receipt'] = lay(rc, k=.2, turn=-6)
for n, im in H.items(): Image.fromarray(im).save(f'{O}/pages/hard_{n}.jpg', quality=88)
# photos: for false alarms, things and rebuilding
def fetch(u, p):
    for k in range(4):
        try: urllib.request.urlretrieve(u, p); return
        except Exception as e: err = e
    print('missed', u, err)
fetch('http://images.cocodataset.org/annotations/annotations_trainval2017.zip', 'ann.zip'); J = json.load(zipfile.ZipFile('ann.zip').open('annotations/instances_val2017.json')); os.remove('ann.zip')
R = random.Random(2027); ids = sorted(i['id'] for i in J['images']); pick = R.sample(ids, 160); list(cf.ThreadPoolExecutor(16).map(lambda i: fetch(f'http://images.cocodataset.org/val2017/{i:012d}.jpg', f'{O}/photos/{i}.jpg'), pick))
C = {c['id']: c['name'] for c in J['categories']}; json.dump({str(i): [C[a['category_id']] for a in J['annotations'] if a['image_id'] == i] for i in pick}, open(f'{O}/photos/things.json', 'w'))
# a photo as large as the phone's biggest (200 megapixels): smooth ground, fine grain, sharp marks at known places
w, h = 16320, 12240; big = Image.new('RGB', (w, h)); tile = np.clip(nr.normal(0, 14, (512, 512, 3)), -40, 40)
for y in range(0, h, 512):
    z = np.zeros((min(512, h - y), w, 3), np.float32); z[...] = np.linspace(60, 190, w)[None, :, None] + np.array([0, 20, -20]) + (y / h) * 40; z += np.tile(tile, (1, w // 512 + 1, 1))[:z.shape[0], :w]; big.paste(Image.fromarray(np.clip(z, 0, 255).astype(np.uint8)), (0, y))
d = ImageDraw.Draw(big); [d.ellipse((x, y, x + 260, y + 260), fill=c) for x, y, c in ((1000, 900, (220, 40, 40)), (15000, 900, (40, 200, 60)), (1000, 11000, (40, 60, 220)), (8000, 6000, (250, 220, 30)))]; e = Image.Exif(); e[0x0110] = 'Test camera'; big.save(f'{O}/big200.jpg', quality=90, subsampling=2, exif=e); big.resize((8160, 6120)).save(f'{O}/big50.jpg', quality=92, subsampling=2, exif=e)
# one made-up scene with a red ball for the shrunk build
s = np.zeros((1200, 1600, 3), np.float32); s[:680] = np.linspace((70, 130, 200), (190, 215, 235), 680)[:, None]; s[680:] = (96, 128, 58); s[680:] += nr.normal(0, 9, (520, 1600, 1)); s = np.clip(s, 0, 255).astype(np.uint8).copy(); cv2.circle(s, (520, 780), 110, (214, 40, 50), -1, cv2.LINE_AA); cv2.circle(s, (490, 750), 30, (250, 190, 190), -1, cv2.LINE_AA); Image.fromarray(s).save(f'{O}/smoke.jpg', quality=93)
# broken files
g = open(f'{O}/pages/00_clean.jpg', 'rb').read(); open(f'{O}/small/cut.jpg', 'wb').write(g[:len(g) // 3]); open(f'{O}/small/words.jpg', 'wb').write(b'not a picture at all'); open(f'{O}/small/empty.jpg', 'wb').write(b''); open(f'{O}/small/head.jpg', 'wb').write(g[:900]); Image.new('RGB', (1, 1), (9, 9, 9)).save(f'{O}/small/one.png'); Image.new('RGBA', (900, 700), (200, 30, 40, 90)).save(f'{O}/small/clear.png'); Image.new('CMYK', (800, 600), (10, 120, 90, 0)).save(f'{O}/small/cmyk.jpg'); Image.new('L', (800, 600), 120).save(f'{O}/small/gray.jpg'); Image.fromarray(np.random.default_rng(1).integers(0, 255, (300, 6000, 3), np.uint8)).save(f'{O}/small/long.jpg')
os.system(f'du -sh {O}; ls {O}/pages | wc -l; ls {O}/photos | wc -l')
