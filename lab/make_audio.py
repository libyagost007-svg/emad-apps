"""يولّد تسجيلات صوتية عربية للأوامر: أصوات ليبية ومصرية وسعودية وأردنية + صوت قوقل، بسرعات وضجة مختلفة."""
import asyncio, csv, os, subprocess, sys

OUT = sys.argv[2]
PIPER = [('piper/ar_JO-kareem-medium.onnx', 'jo-kareem', ['clean', 'noisy'])]
os.makedirs(OUT, exist_ok=True)
cases = [l.rstrip('\n').split('\t') for l in open(sys.argv[1], encoding='utf-8') if l.strip()]
VOICES = [  # (اسم, صوت edge, تنويعات)
    ('ly-omar', 'ar-LY-OmarNeural', ['clean', 'fast', 'noisy']),
    ('ly-iman', 'ar-LY-ImanNeural', ['clean', 'fast', 'noisy']),
    ('eg-salma', 'ar-EG-SalmaNeural', ['clean']),
    ('sa-hamed', 'ar-SA-HamedNeural', ['noisy']),
    ('jo-taim', 'ar-JO-TaimNeural', ['clean']),
]

def ff(*a):
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', *a], check=True)

def finish(src, base, variants):
    for v in variants:
        dst = os.path.join(OUT, f'{base}__{v}.wav')
        if v == 'clean':
            ff('-i', src, '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', dst)
        elif v == 'fast':
            ff('-i', src, '-af', 'atempo=1.2', '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', dst)
        elif v == 'noisy':
            # ضجة شارع/مكيف (~15dB) + نطاق ميكروفون تلفون + نص ثانية سكوت قبل وبعد
            ff('-i', src, '-f', 'lavfi', '-i', 'anoisesrc=color=pink:amplitude=0.04:sample_rate=16000',
               '-filter_complex', '[0:a]aresample=16000,adelay=400|400,apad=pad_dur=0.5,highpass=f=150,lowpass=f=6500,volume=0.9[s];[s][1:a]amix=inputs=2:duration=first:normalize=0[o]',
               '-map', '[o]', '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', dst)

EDGE_OK = True

async def edge(text, voice, path):
    global EDGE_OK
    if not EDGE_OK:
        return False
    import edge_tts
    for attempt in range(2):
        try:
            await asyncio.wait_for(edge_tts.Communicate(text, voice).save(path), 20)
            if os.path.getsize(path) > 1000:
                return True
        except Exception as e:
            print('edge fail', voice, repr(e), flush=True)
    if not os.path.exists(path):
        EDGE_OK = False  # الخدمة مش متاحة: نكملوا بالأصوات الثانية بدون تضييع وقت
    return False

def piper(text, model, path):
    try:
        subprocess.run(['piper', '--model', model, '--output_file', path], input=text.encode('utf-8'), check=True,
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=60)
        return os.path.getsize(path) > 1000
    except Exception as e:
        print('piper fail', repr(e), flush=True)
        return False

async def main():
    made = 0
    for c in cases:
        cid, text = c[0], c[1]
        for name, voice, variants in VOICES:
            mp3 = f'/tmp/{cid}_{name}.mp3'
            if await edge(text, voice, mp3):
                finish(mp3, f'{cid}__{name}', variants); made += len(variants)
        for pm, pname, pvars in PIPER:
            if os.path.exists(pm) and piper(text, pm, f'/tmp/{cid}_{pname}.wav'):
                finish(f'/tmp/{cid}_{pname}.wav', f'{cid}__{pname}', pvars); made += len(pvars)
        try:
            from gtts import gTTS
            gTTS(text, lang='ar').save(f'/tmp/{cid}_g.mp3')
            finish(f'/tmp/{cid}_g.mp3', f'{cid}__google', ['clean']); made += 1
        except Exception as e:
            print('gtts fail', e, file=sys.stderr)
        print(cid, 'clips so far', made, flush=True)
    print('clips', made)

asyncio.run(main())
