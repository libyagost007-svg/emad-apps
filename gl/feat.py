# what the page question can see in a picture: every line found (twice), how surely it reads, the sheet, the paper
import sys, os, json, ctypes, glob, numpy as np, cv2, re
os.chdir(os.path.dirname(os.path.abspath(__file__))); import ocr
from PIL import Image
L = ctypes.CDLL('./libg.so'); L.g_page.restype = ctypes.c_float; W = ocr.Waraqa('m/reader.onnx')
def rgba(im): return np.dstack([im, np.full(im.shape[:2], 255, np.uint8)]).copy()
def fit(im, n): h, w = im.shape[:2]; k = n / max(h, w); return im if k >= 1 else cv2.resize(im, (max(1, round(w * k)), max(1, round(h * k))), interpolation=cv2.INTER_AREA)
def paper(im):
    s = fit(im, 320).astype(int); l = (s[..., 0] * 77 + s[..., 1] * 150 + s[..., 2] * 29) >> 8; top = np.sort(l.ravel())[-max(1, l.size // 20)]
    if top < 90: return 0.
    mx, mn = s.max(2), s.min(2); q = (l > top * .72) & (mx - mn < mx * .2); f = np.zeros_like(q); f[1:-1, 1:-1] = q[1:-1, 1:-1] & (abs(l[1:-1, 1:-1] - l[1:-1, 2:]) < 7) & (abs(l[1:-1, 1:-1] - l[2:, 1:-1]) < 7) & (abs(l[1:-1, 1:-1] - l[1:-1, :-2]) < 7) & (abs(l[1:-1, 1:-1] - l[:-2, 1:-1]) < 7); return float(f.mean())
def ok(t, c): return c >= .85 and sum(k.isalnum() for k in t) >= 3
def best(c):
    # as it stands, then upside down; a standing strip is laid down both ways
    if min(c.shape[:2]) <= 4: return '', 0
    turns = [c, c[::-1, ::-1]] if c.shape[1] >= 1.3 * c.shape[0] else [c, np.rot90(c), np.rot90(c, 3), c[::-1, ::-1]]; r = ('', 0)
    for k in turns:
        t, cf = W(np.ascontiguousarray(k))
        if ok(t, cf): return t, cf
        if cf > r[1]: r = (t, cf)
    return r
def one(im, name):
    im = fit(im, 2048); H, WW = im.shape[:2]; a = rgba(im); q = np.zeros(8, np.float32); s = L.g_page(a.ctypes.data_as(ctypes.c_void_p), WW, H, q.ctypes.data_as(ctypes.c_void_p)); b = a.copy(); L.g_clean(b.ctypes.data_as(ctypes.c_void_p), WW, H, 1); Z = []
    for p, src, thr in ((1, im, .55), (2, b[..., :3].copy(), .62)):
        z = ocr.det(src, box=thr)
        for k, (Q, sc) in enumerate(sorted(z, key=lambda t: -t[1])[:24]):
            c = ocr.crop(src, Q, (.25, .08)); t, cf = best(c); g = cv2.cvtColor(c, cv2.COLOR_RGB2GRAY); Z.append(dict(p=p, s=round(sc, 3), q=[round(float(v), 1) for v in Q.ravel()], t=t, c=round(cf, 3), gap=round(float(np.percentile(g, 99) - np.percentile(g, 1)) / 255, 3)))
    # paper only inside the sheet that was found
    inn = 0.
    if s > .3: P = q.reshape(4, 2); x0, y0 = P.min(0).clip(0); x1, y1 = P.max(0); c = im[int(y0):int(y1) + 1, int(x0):int(x1) + 1]; inn = paper(c) if min(c.shape[:2]) > 8 else 0.
    return dict(n=name, w=WW, h=H, page=round(float(s), 3), quad=[round(float(v), 1) for v in q], paper=round(paper(im), 3), inside=round(inn, 3), z=Z)
if __name__ == '__main__':
    fs = sorted(glob.glob(sys.argv[1])); i, n = int(sys.argv[2]), int(sys.argv[3]); O = [one(np.array(Image.open(f).convert('RGB')), os.path.basename(f)) for f in fs[i::n]]; json.dump(O, open(sys.argv[4], 'w'), ensure_ascii=False)
