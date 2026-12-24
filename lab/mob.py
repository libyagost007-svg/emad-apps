import sys, random, time, numpy as np, onnxruntime as ort, cv2, onnx
sys.path.insert(0, 'lab'); import vision as V
def look(p): s = V.sess(p); print(p, [(i.name, i.shape, i.type) for i in s.get_inputs()], [(o.name, o.shape, o.type) for o in s.get_outputs()], 'opset', onnx.load(p).opset_import[0].version)
look('o/mob_enc_h.onnx'); look('o/mob_dec_h.onnx')
from onnxruntime.quantization import quantize_dynamic, QuantType
for k in ('enc', 'dec'): quantize_dynamic(f'm/mob_{k}.onnx', f'o/mob_{k}_q.onnx', weight_type=QuantType.QInt8, op_types_to_quantize=['MatMul', 'Gemm'], per_channel=True)
import os; os.system('ls -la o')
class Q(V.Mob):
    def __init__(s): s.e = V.sess('o/mob_enc_q.onnx'); s.d = V.sess('o/mob_dec_q.onnx')
class H(V.Mob):
    def __init__(s): s.e = V.sess('o/mob_enc_h.onnx'); s.d = V.sess('o/mob_dec_h.onnx')
d = V.Coco(); rng = random.Random(6); A = [a for a in d.c.anns.values() if not a['iscrowd'] and .015 < a['area'] / (d.c.imgs[a['image_id']]['width'] * d.c.imgs[a['image_id']]['height']) < .6]; A = rng.sample(sorted(A, key=lambda a: a['id']), 120); d.warm([a['image_id'] for a in A]); E = {'full': V.Mob(), 'half': H(), 'int8': Q()}; S = {}; T = {}
for a in A:
    im = d.img(a['image_id']); g = d.c.annToMask(a) > 0; b = a['bbox']; q = cv2.distanceTransform(np.pad(g.astype(np.uint8), 1), cv2.DIST_L2, 5)[1:-1, 1:-1]; y, x = np.unravel_index(q.argmax(), q.shape); M = {}
    for n, e in E.items():
        t = time.time(); e.embed(im); T.setdefault(n, []).append(time.time() - t); B = ([[b[0], b[1]], [b[0] + b[2], b[1] + b[3]]], [2, 3])
        for k, (p, l) in dict(tap=([[x, y]], [1]), box=B, both=([[x, y]] + B[0], [1, 2, 3])).items():
            m = e.mask(p, l); M[n, k] = m; S.setdefault(n + ' ' + k, []).append((m & g).sum() / max(1, (m | g).sum()))
    S.setdefault('same', []).append((M['full', 'box'] == M['half', 'box']).mean())
for n in S: print(n, round(float(np.mean(S[n])), 4))
print({n: round(1000 * float(np.median(T[n]))) for n in T})
