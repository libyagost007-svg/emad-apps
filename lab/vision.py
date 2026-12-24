import sys, os, json, time, urllib.request, urllib.error, concurrent.futures as cf, numpy as np, cv2, random
sys.path.insert(0, 'lab'); import onnxruntime as ort
def sess(p, n=4): o = ort.SessionOptions(); o.intra_op_num_threads = n; o.log_severity_level = 3; return ort.InferenceSession(p, o)
class Coco:
    def __init__(s):
        from pycocotools.coco import COCO; s.c = COCO('instances_val2017.json'); s.ids = sorted(s.c.imgs)
    def img(s, i):
        p = f'im/{i:012d}.jpg'; os.makedirs('im', exist_ok=True)
        if not os.path.exists(p):
            for k in range(4):
                try: urllib.request.urlretrieve('http://images.cocodataset.org/val2017/' + os.path.basename(p), p); break
                except Exception: time.sleep(1)
        a = cv2.imread(p); return cv2.cvtColor(a, cv2.COLOR_BGR2RGB)
    def warm(s, ids): list(cf.ThreadPoolExecutor(16).map(s.img, ids))
OUT = {}
def save(n): os.makedirs('o', exist_ok=True); json.dump(OUT, open(f'o/{n}.json', 'w'), indent=1); print(json.dumps(OUT, indent=1))
# ---------- finding things
def yolox(s, im, size, thr=.01):
    h, w = im.shape[:2]; r = min(size / h, size / w); a = np.full((size, size, 3), 114, np.uint8); z = cv2.resize(im, (int(w * r), int(h * r))); a[:z.shape[0], :z.shape[1]] = z[..., ::-1]
    o = s.run(None, {s.get_inputs()[0].name: a.transpose(2, 0, 1)[None].astype(np.float32)})[0][0]; g = []; st = []
    for k in (8, 16, 32): n = size // k; y, x = np.mgrid[:n, :n]; g.append(np.stack([x, y], -1).reshape(-1, 2)); st.append(np.full((n * n, 1), k))
    g = np.concatenate(g); st = np.concatenate(st); xy = (o[:, :2] + g) * st; wh = np.exp(o[:, 2:4]) * st; sc = o[:, 4:5] * o[:, 5:]; c = sc.argmax(1); p = sc.max(1); k = p > thr
    b = np.concatenate([xy - wh / 2, wh], 1)[k] / r; p = p[k]; c = c[k]; keep = []
    for q in np.unique(c): i = np.where(c == q)[0]; keep += [i[j] for j in np.array(cv2.dnn.NMSBoxes(b[i].tolist(), p[i].tolist(), thr, .65)).reshape(-1)]
    return [(b[i], c[i], float(p[i])) for i in keep]
def dfine(s, im):
    h, w = im.shape[:2]; a = cv2.resize(im, (640, 640)).astype(np.float32) / 255; l, b = s.run(None, {'pixel_values': a.transpose(2, 0, 1)[None]}); p = 1 / (1 + np.exp(-l[0])); f = p.reshape(-1); t = np.argsort(-f)[:100]
    return [(np.array([(b[0][i // 80][0] - b[0][i // 80][2] / 2) * w, (b[0][i // 80][1] - b[0][i // 80][3] / 2) * h, b[0][i // 80][2] * w, b[0][i // 80][3] * h]), i % 80, float(f[i])) for i in t]
def detect():
    from pycocotools.cocoeval import COCOeval
    import contextlib, io
    d = Coco(); ids = random.Random(5).sample(d.ids, 400); d.warm(ids); cats = sorted(d.c.getCatIds())
    import mediapipe as mp; from mediapipe.tasks.python import vision, BaseOptions
    names = {v['name']: k for k, v in d.c.cats.items()}
    e = vision.ObjectDetector.create_from_options(vision.ObjectDetectorOptions(base_options=BaseOptions(model_asset_path='m/efficientdet_lite0.tflite'), score_threshold=.01, max_results=100))
    def eff(im): r = e.detect(mp.Image(image_format=mp.ImageFormat.SRGB, data=im.copy())); return [(np.array([q.bounding_box.origin_x, q.bounding_box.origin_y, q.bounding_box.width, q.bounding_box.height], float), cats.index(names[q.categories[0].category_name]), q.categories[0].score) for q in r.detections if q.categories[0].category_name in names]
    M = {'EfficientDet-Lite0 (MediaPipe)': eff}
    for k, z in (('nano', 416), ('tiny', 416), ('s', 640)): s = sess(f'm/yolox_{k}.onnx'); M['YOLOX-' + k] = lambda im, s=s, z=z: yolox(s, im, z)
    for f, n in (('dfine', 'D-FINE-N'), ('dfineq', 'D-FINE-N int8')): s = sess(f'm/{f}.onnx'); M[n] = lambda im, s=s: dfine(s, im)
    for n, f in M.items():
        R = []; T = []
        for i in ids:
            im = d.img(i); t = time.time(); q = f(im); T.append(time.time() - t); R += [dict(image_id=i, category_id=cats[c], bbox=[float(v) for v in b], score=p) for b, c, p in q]
        with contextlib.redirect_stdout(io.StringIO()): v = COCOeval(d.c, d.c.loadRes(R), 'bbox'); v.params.imgIds = ids; v.evaluate(); v.accumulate(); v.summarize()
        OUT[n] = dict(AP=round(v.stats[0], 3), AP50=round(v.stats[1], 3), ms=round(1000 * float(np.median(T)))); print(n, OUT[n], flush=True)
    save('detect')
# ---------- cutting a thing out from one tap or one box
MEAN = np.array([123.675, 116.28, 103.53], np.float32); STD = np.array([58.395, 57.12, 57.375], np.float32)
class Slim:
    def __init__(s, q=''): s.e = sess(f'm/slim{q}_enc.onnx'); s.d = sess(f'm/slim{q}_dec.onnx')
    def embed(s, im):
        h, w = im.shape[:2]; s.k = 1024 / max(h, w); z = cv2.resize(im, (round(w * s.k), round(h * s.k))); a = np.zeros((1024, 1024, 3), np.float32); a[:z.shape[0], :z.shape[1]] = (z - MEAN) / STD; s.hw = (h, w); s.zz = z.shape[:2]; s.f = s.e.run(None, {'pixel_values': a.transpose(2, 0, 1)[None]})
    def mask(s, pts, lab, best=True):
        iou, m = s.d.run(['iou_scores', 'pred_masks'], {'input_points': (np.array(pts, np.float32) * s.k)[None, None], 'input_labels': np.array(lab, np.int64)[None, None], 'image_embeddings': s.f[0], 'image_positional_embeddings': s.f[1]})
        i = int(iou[0, 0].argmax()); a = cv2.resize(m[0, 0, i], (1024, 1024), interpolation=cv2.INTER_LINEAR)[:s.zz[0], :s.zz[1]]; return cv2.resize(a, (s.hw[1], s.hw[0]), interpolation=cv2.INTER_LINEAR) > 0
class Mob:
    def __init__(s): s.e = sess('m/mob_enc.onnx'); s.d = sess('m/mob_dec.onnx')
    def embed(s, im): h, w = im.shape[:2]; s.k = 1024 / max(h, w); z = cv2.resize(im, (round(w * s.k), round(h * s.k))); s.hw = (h, w); s.f = s.e.run(None, {'input_image': z.astype(np.float32)})[0]
    def mask(s, pts, lab):
        p = np.array(pts, np.float32) * s.k; l = np.array(lab, np.float32)
        if 2 not in lab: p = np.concatenate([p, [[0, 0]]]).astype(np.float32); l = np.append(l, -1).astype(np.float32)
        m, iou, _ = s.d.run(None, {'image_embeddings': s.f, 'point_coords': p[None], 'point_labels': l[None], 'mask_input': np.zeros((1, 1, 256, 256), np.float32), 'has_mask_input': np.zeros(1, np.float32), 'orig_im_size': np.array(s.hw, np.float32)})
        return m[0, int(iou[0].argmax())] > 0
def u2(s, im, b):
    H, W = im.shape[:2]; x, y, w, h = b; m = .12 * max(w, h); l, t, r, d = int(max(0, x - m)), int(max(0, y - m)), int(min(W, x + w + m)), int(min(H, y + h + m)); c = im[t:d, l:r]; a = cv2.resize(c, (320, 320), interpolation=cv2.INTER_AREA).astype(np.float32); a /= max(1, a.max()); a = (a - [.485, .456, .406]) / [.229, .224, .225]
    o = s.run(None, {'input.1': a.transpose(2, 0, 1)[None].astype(np.float32)})[0][0, 0]; o = (o - o.min()) / (o.max() - o.min() + 1e-6); q = np.zeros((H, W), bool); q[t:d, l:r] = cv2.resize(o, (r - l, d - t)) > .5; z = np.zeros_like(q); z[int(y):int(y + h) + 1, int(x):int(x + w) + 1] = 1; return q & z
def grab(im, b):
    x, y, w, h = [int(v) for v in b]; m = np.zeros(im.shape[:2], np.uint8)
    try: cv2.grabCut(im, m, (x, y, max(2, w), max(2, h)), np.zeros((1, 65)), np.zeros((1, 65)), 3, cv2.GC_INIT_WITH_RECT)
    except cv2.error: pass
    return (m == 1) | (m == 3)
def segment():
    d = Coco(); rng = random.Random(6); A = []
    for a in d.c.anns.values():
        im = d.c.imgs[a['image_id']]; f = a['area'] / (im['width'] * im['height'])
        if not a['iscrowd'] and .015 < f < .6: A.append(a)
    A = rng.sample(sorted(A, key=lambda a: a['id']), 320); d.warm([a['image_id'] for a in A])
    import mediapipe as mp; from mediapipe.tasks.python import vision, BaseOptions; from mediapipe.tasks.python.components.containers import keypoint
    mt = vision.InteractiveSegmenter.create_from_options(vision.InteractiveSegmenterOptions(base_options=BaseOptions(model_asset_path='m/magic_touch.tflite'))); ROI = vision.InteractiveSegmenterRegionOfInterest
    E = {'SlimSAM-77': Slim(), 'SlimSAM-77 int8': Slim('q'), 'MobileSAM': Mob()}; us = sess('m/u2netp.onnx'); S = {}; T = {}
    def add(n, m, g, t): S.setdefault(n, []).append((m & g).sum() / max(1, (m | g).sum())); T.setdefault(n, []).append(t)
    for a in A:
        im = d.img(a['image_id']); g = d.c.annToMask(a) > 0; b = a['bbox']; q = cv2.distanceTransform(np.pad(g.astype(np.uint8), 1), cv2.DIST_L2, 5)[1:-1, 1:-1]; y, x = np.unravel_index(q.argmax(), q.shape); H, W = g.shape
        for n, e in E.items():
            t = time.time(); e.embed(im); t1 = time.time(); m = e.mask([[x, y]], [1]); t2 = time.time(); add(n + ' | tap', m, g, t2 - t); m = e.mask([[b[0], b[1]], [b[0] + b[2], b[1] + b[3]]], [2, 3]); add(n + ' | box', m, g, t1 - t + time.time() - t2)
        t = time.time(); r = mt.segment(mp.Image(image_format=mp.ImageFormat.SRGB, data=im.copy()), ROI(format=ROI.Format.KEYPOINT, keypoint=keypoint.NormalizedKeypoint(float(x / W), float(y / H)))); cm = r.confidence_masks[-1].numpy_view().reshape(H, W) > .5 if getattr(r, 'confidence_masks', None) else r.category_mask.numpy_view().reshape(H, W) == 0; add('Magic Touch (MediaPipe) | tap', cm, g, time.time() - t)
        t = time.time(); add('U2-Net-p | box', u2(us, im, b), g, time.time() - t); t = time.time(); add('GrabCut | box', grab(im, b), g, time.time() - t)
    for n in S: v = np.array(S[n]); OUT[n] = dict(mIoU=round(float(v.mean()), 3), good75=round(float((v > .75).mean()), 3), ms=round(1000 * float(np.median(T[n]))))
    save('segment')
# ---------- rebuilding a background
class Score:
    def __init__(s): import lpips, torch; s.t = torch; s.l = lpips.LPIPS(net='alex', verbose=False)
    def __call__(s, a, b, m):
        from skimage.metrics import structural_similarity as ss
        ys, xs = np.where(m); p = 24; y0, y1, x0, x1 = max(0, ys.min() - p), ys.max() + p, max(0, xs.min() - p), xs.max() + p; A = a[y0:y1, x0:x1]; B = b[y0:y1, x0:x1]; M = m[y0:y1, x0:x1]
        mse = ((A[M].astype(float) - B[M]) ** 2).mean(); sm = ss(A, B, channel_axis=2, full=True)[1].mean(2)[M].mean(); g = lambda z: s.t.tensor(z.transpose(2, 0, 1)[None].astype(np.float32) / 127.5 - 1)
        with s.t.no_grad(): lp = float(s.l(g(A), g(B)))
        sh = lambda z: cv2.Laplacian(cv2.cvtColor(z, cv2.COLOR_RGB2GRAY).astype(np.float32), cv2.CV_32F)[M].std()
        return 10 * np.log10(65025 / max(mse, 1e-3)), sm, lp, sh(B) / max(1e-3, sh(A))
def methods():
    import inp; core = inp.lib('./core/libcore.so'); mg = sess('m/migan.onnx')
    f = lambda **k: (lambda im, m: inp.fill('migan', mg, core, im, m, True, **k))
    return {'one look': f(), 'median of 3': f(looks=3), 'median of 4': f(looks=4), 'nearest of 3': f(looks=3, how='near')}
def stray(a, b, m):
    # share of the hole that is far from anything the surroundings hold, seen coarsely
    k = max(1, max(a.shape[:2]) // 500); A = cv2.GaussianBlur(a, (0, 0), 3 * k).astype(np.float32)[::k, ::k]; B = cv2.GaussianBlur(b, (0, 0), 3 * k).astype(np.float32)[::k, ::k]; M = m[::k, ::k]; r = cv2.dilate(M.astype(np.uint8), np.ones((41, 41))) > 0; o = A[r & ~M]; q = B[M]
    if len(o) < 10 or len(q) < 1: return 0.
    o = o[np.random.default_rng(1).permutation(len(o))[:1500]]; q = q[np.random.default_rng(1).permutation(len(q))[:800]]; return float((np.sqrt(((q[:, None] - o[None]) ** 2).sum(-1)).min(1) > 22).mean() * 100)
def rate(cases, name, keep=0):
    M = methods(); sc = Score(); R = {}; T = {}; bad = 0
    for k, (im, m) in enumerate(cases):
        row = []
        for n, f in M.items():
            t = time.time(); o = f(im, m); T.setdefault(n, []).append(time.time() - t); R.setdefault(n, []).append((*sc(im, o, m), stray(im, o, m))); bad += int((o[~m] != im[~m]).any()); row.append(o)
        if k < keep:
            v = im.copy(); v[m] = (255, 0, 200); ys, xs = np.where(m); p = max(60, (xs.max() - xs.min()) // 2); y0, y1, x0, x1 = max(0, ys.min() - p), ys.max() + p, max(0, xs.min() - p), xs.max() + p
            s = np.hstack([cv2.resize(z[y0:y1, x0:x1], (420, 420), interpolation=cv2.INTER_AREA) for z in [im, v] + row]); cv2.imwrite(f'o/{name}_{k}.jpg', s[..., ::-1], [1, 88])
    for n in R: a = np.array(R[n]); OUT[n] = dict(PSNR=round(a[:, 0].mean(), 2), SSIM=round(a[:, 1].mean(), 3), LPIPS=round(a[:, 2].mean(), 4), sharp=round(float(np.median(a[:, 3])), 2), stray=round(a[:, 4].mean(), 2), ms=round(1000 * float(np.median(T[n]))))
    OUT['cases'] = len(cases); OUT['pictures with any pixel changed outside the hole'] = bad; save(name)
def inpaint():
    os.makedirs('o', exist_ok=True); d = Coco(); rng = random.Random(7); shapes = [a for a in d.c.anns.values() if not a['iscrowd'] and .02 < a['area'] / (d.c.imgs[a['image_id']]['width'] * d.c.imgs[a['image_id']]['height']) < .10]; ids = rng.sample(d.ids, 260); d.warm(ids); C = []
    for i in ids:
        im = d.img(i); H, W = im.shape[:2]; busy = np.zeros((H, W), bool)
        for a in d.c.loadAnns(d.c.getAnnIds(i)): busy |= d.c.annToMask(a) > 0
        for _ in range(30):
            s = d.c.annToMask(rng.choice(shapes)); ys, xs = np.where(s); s = s[ys.min():ys.max() + 1, xs.min():xs.max() + 1]; h, w = s.shape
            if h >= H - 20 or w >= W - 20: continue
            y, x = rng.randrange(8, H - h - 8), rng.randrange(8, W - w - 8); m = np.zeros((H, W), bool); m[y:y + h, x:x + w] = s > 0; m = cv2.dilate(m.astype(np.uint8), np.ones((9, 9))) > 0
            if not (m & busy).any(): C.append((im, m)); break
    rate(C[:150], 'inpaint', 16)
def hires():
    # large pictures under CC0 on Wikimedia Commons, for full-resolution behaviour
    os.makedirs('o', exist_ok=True); UA = {'User-Agent': 'image-lab/1.0 (automated test)'}; C = []; src = []; rng = np.random.default_rng(3); found = {}
    def get(u):
        for k in range(5):
            try: return urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=60).read()
            except urllib.error.HTTPError as e:
                if e.code != 429 or k == 4: raise
                time.sleep(min(60, int(e.headers.get('Retry-After') or 10 * (k + 1))))
    for w in ('street', 'beach', 'garden', 'mountain'):
        for lic in ('haswbstatement:P275=Q6938433',):
            q = 'https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=30&gsrsearch=' + urllib.request.quote(f'filetype:bitmap {lic} incategory:"Quality images" {w}') + '&prop=imageinfo&iiprop=url|size|mime|extmetadata&iiurlwidth=2880'
            r = json.loads(get(q)); g = r.get('query', {}).get('pages', {}); found.update(g); print(w, lic, len(g), flush=True); time.sleep(3)
    for p in sorted(found.values(), key=lambda p: p['pageid']):
        ii = p['imageinfo'][0]
        if ii['mime'] != 'image/jpeg' or ii['width'] < 2880 or len(C) >= 20: continue
        try: b = get(ii.get('thumburl') or ii['url'])
        except Exception as e: print('miss', e); time.sleep(2); continue
        im = cv2.imdecode(np.frombuffer(b, np.uint8), 1)
        if im is None: continue
        im = im[..., ::-1].copy(); H, W = im.shape[:2]; m = np.zeros((H, W), np.uint8); k = rng.uniform(.07, .12) * W; cx, cy = rng.uniform(.25, .75) * W, rng.uniform(.4, .8) * H; t = np.linspace(0, 2 * np.pi, 80, endpoint=False); rr = k * (1 + .25 * np.sin(3 * t + rng.uniform(0, 6)) + .12 * np.sin(5 * t)); cv2.fillPoly(m, [np.stack([cx + rr * np.cos(t), cy + rr * np.sin(t)], 1).astype(np.int32)], 1); C.append((im, m > 0)); src.append([p['title'], ii['descriptionurl'], ii['extmetadata'].get('LicenseShortName', {}).get('value')]); time.sleep(3)
    json.dump(src, open('o/sources.json', 'w'), indent=1, ensure_ascii=False); print(len(C), 'pictures'); rate(C, 'hires', 20)
def speed():
    # one ARM machine, 4 threads: relative cost of each model
    import resource
    I = {'float': np.float32, 'int64': np.int64}
    def run(n, p, feed):
        for th in (4, 1): s = sess(p, th); s.run(None, feed); t = [0] * 7
        s = sess(p, 4); s.run(None, feed); T = []
        for _ in range(7): t = time.time(); s.run(None, feed); T.append(time.time() - t)
        OUT[n] = dict(ms=round(1000 * float(np.median(T))), MB=round(os.path.getsize(p) / 1e6, 1)); print(n, OUT[n], flush=True)
    r = np.random.default_rng(0); f = lambda *s: r.random(s, np.float32)
    run('MI-GAN', 'm/migan.onnx', {'in': f(1, 4, 512, 512)}); run('LaMa', 'm/lama.onnx', {'image': f(1, 3, 512, 512), 'mask': f(1, 1, 512, 512)}); run('U2-Net-p', 'm/u2netp.onnx', {'input.1': f(1, 3, 320, 320)})
    for q in ('slim', 'slimq'): run(q + ' encoder', f'm/{q}_enc.onnx', {'pixel_values': f(1, 3, 1024, 1024)}); run(q + ' decoder', f'm/{q}_dec.onnx', {'input_points': f(1, 1, 1, 2) * 1000, 'input_labels': np.ones((1, 1, 1), np.int64), 'image_embeddings': f(1, 256, 64, 64), 'image_positional_embeddings': f(1, 256, 64, 64)})
    run('MobileSAM encoder', 'm/mob_enc.onnx', {'input_image': f(768, 1024, 3) * 255})
    for k, z in (('nano', 416), ('tiny', 416), ('s', 640)): run('YOLOX-' + k, f'm/yolox_{k}.onnx', {'images': f(1, 3, z, z)})
    for q in ('dfine', 'dfineq'): run(q, f'm/{q}.onnx', {'pixel_values': f(1, 3, 640, 640)})
    save('speed')
if __name__ == '__main__': globals()[sys.argv[1]]()
