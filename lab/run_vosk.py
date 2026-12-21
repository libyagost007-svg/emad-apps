import json, os, sys, time, wave
from vosk import Model, KaldiRecognizer
eng, model_dir, d, out = sys.argv[1:5]
m = Model(model_dir)
with open(out, 'w', encoding='utf-8') as o:
    for f in sorted(os.listdir(d)):
        if not f.endswith('.wav'): continue
        b = f[:-4]; cid = b.split('__')[0]
        s = time.time()
        w = wave.open(os.path.join(d, f), 'rb')
        r = KaldiRecognizer(m, w.getframerate())
        while True:
            data = w.readframes(4000)
            if not data: break
            r.AcceptWaveform(data)
        t = json.loads(r.FinalResult()).get('text', '')
        o.write(f"{eng}\t{b}\t{cid}\t{int((time.time()-s)*1000)}\t{t}\n")
