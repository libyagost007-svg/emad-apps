# مكالمة اختبار حقيقية الشكل: صوتك قريب وواضح، والطرف الثاني جاي من الشبكة وواطي (سماعة الأذن في مايك الجوال).
import asyncio, subprocess, json, sys
import numpy as np, soundfile as sf, edge_tts
kind = sys.argv[1]  # line أو wa
sr = 16000
def sh(*a): subprocess.run(a, check=True, capture_output=True)
def rd(p):
    x, r = sf.read(p, dtype='float32'); assert r == sr; return x
def rms_db(x):
    a = np.abs(x); m = a > 0.02 * a.max(); return 10 * np.log10(np.mean(x[m] ** 2) + 1e-12)
def at(x, db): return x * 10 ** ((db - rms_db(x)) / 20)
lines = [l.strip() for l in open('lab/call.txt', encoding='utf-8') if l.strip() and l.strip() != 'SILENCE']
async def tts():
    for i, l in enumerate(lines):
        v = 'ar-LY-OmarNeural' if i % 2 == 0 else 'ar-LY-ImanNeural'
        await edge_tts.Communicate(l, v).save(f't{i}.mp3')
        sh('ffmpeg', '-y', '-i', f't{i}.mp3', '-af', 'highpass=f=120,lowpass=f=7400', '-ar', str(sr), '-ac', '1', f't{i}.wav')
asyncio.run(tts())
amr = subprocess.run(['ffmpeg', '-hide_banner', '-encoders'], capture_output=True, text=True).stdout
has_amr = 'libopencore_amrnb' in amr
rng = np.random.default_rng(7)
ideal, rec, segs = [], [], []
t = 0
gap = int(0.35 * sr)
for i in range(len(lines)):
    x = rd(f't{i}.wav')
    role = 'near' if i % 2 == 0 else 'far'
    if role == 'near':
        ide = at(x, -20); rc = at(x, -19)
    else:
        # وشّة الخط جاية من الشبكة نفسها (تتضغط معاه)، 30 ديسيبل تحت الكلام
        xn = x + rng.standard_normal(len(x)).astype('float32') * 10 ** ((rms_db(x) - 30) / 20)
        sf.write('f_in.wav', xn, sr)
        if kind == 'line':
            if has_amr:
                sh('ffmpeg', '-y', '-i', 'f_in.wav', '-af', 'highpass=f=300,lowpass=f=3400', '-ar', '8000', '-c:a', 'libopencore_amrnb', '-b:a', '12.2k', 'f.amr')
                sh('ffmpeg', '-y', '-i', 'f.amr', '-ar', str(sr), '-ac', '1', 'f_net.wav')
            else:
                sh('ffmpeg', '-y', '-i', 'f_in.wav', '-af', 'highpass=f=300,lowpass=f=3400', '-ar', '8000', 'f8.wav')
                sh('ffmpeg', '-y', '-i', 'f8.wav', '-ar', str(sr), '-ac', '1', 'f_net.wav')
            lvl = -34
        else:
            sh('ffmpeg', '-y', '-i', 'f_in.wav', '-c:a', 'libopus', '-b:a', '16k', '-application', 'voip', 'f.ogg')
            sh('ffmpeg', '-y', '-i', 'f.ogg', '-ar', str(sr), '-ac', '1', 'f_net.wav')
            lvl = -31
        y = rd('f_net.wav')[:len(x)]
        ide = at(y, -20)
        # سماعة الأذن في المايك: واطي، فيه صدى غرفة خفيف وضجة خط
        sf.write('f_net2.wav', y, sr)
        sh('ffmpeg', '-y', '-i', 'f_net2.wav', '-af', 'aecho=0.7:0.4:18|37:0.22|0.12', 'f_leak.wav')
        rc = at(rd('f_leak.wav')[:len(y)], lvl)
    n = len(ide)
    segs.append(dict(role=role, a=t, b=t + n))
    ideal += [ide, np.zeros(gap, 'float32')]
    rec += [rc[:n], np.zeros(gap, 'float32')]
    t += n + gap
ideal = np.concatenate(ideal); rec = np.concatenate(rec)
# ضجة المكان طول المكالمة (مش في المرجع)
pink = np.cumsum(rng.standard_normal(len(rec))).astype('float32'); pink -= np.convolve(pink, np.ones(400) / 400, 'same')
rec = rec + pink / (np.sqrt(np.mean(pink ** 2)) + 1e-9) * 10 ** (-56 / 20)
sf.write('ideal16.wav', np.clip(ideal, -1, 1), sr, subtype='PCM_16')
sf.write('room.wav', np.clip(rec, -1, 1), sr, subtype='PCM_16')
# التسجيل في الجوال (جودة HD مع صدى 8: Opus 32 كيلوبت على 24 كيلو)
sh('ffmpeg', '-y', '-i', 'room.wav', '-ar', '24000', '-c:a', 'libopus', '-b:a', '32k', '-application', 'voip', 'phone.ogg')
sh('ffmpeg', '-y', '-i', 'phone.ogg', '-ar', '16000', '-ac', '1', '-f', 's16le', 'rec16.pcm')
sh('ffmpeg', '-y', '-i', 'phone.ogg', '-ar', '24000', '-ac', '1', '-f', 's16le', 'rec24.pcm')
json.dump(dict(segs=segs, dur=t / sr, amr=has_amr), open('segs.json', 'w'))
print(kind, f'{t / sr:.1f} ث، {len(segs)} جملة، AMR={has_amr}')
