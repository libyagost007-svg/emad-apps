"""تسجيلات للمختبر الكبير: python make_audio2.py cases.tsv out shard nshards
أصوات: ليبي (عمر) نظيف، ليبية (إيمان) بضجة، قوقل نظيف. المهام الكثيرة بوقفات بين المهام زي الكلام الحقيقي."""
import asyncio, os, subprocess, sys, hashlib

CASES, OUT, SH, NSH = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
os.makedirs(OUT, exist_ok=True)
rows = [l.rstrip('\n').split('\t') for l in open(CASES, encoding='utf-8') if l.strip()]
rows = [r for r in rows if int(hashlib.md5(r[0].encode()).hexdigest(), 16) % NSH == SH]

def ff(*a):
    subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', *a], check=True)

def finish(src, dst, v):
    if v == 'clean':
        ff('-i', src, '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', dst)
    elif v == 'noisy':
        ff('-i', src, '-f', 'lavfi', '-i', 'anoisesrc=color=pink:amplitude=0.04:sample_rate=16000',
           '-filter_complex', '[0:a]aresample=16000,adelay=400|400,apad=pad_dur=0.5,highpass=f=150,lowpass=f=6500,volume=0.9[s];[s][1:a]amix=inputs=2:duration=first:normalize=0[o]',
           '-map', '[o]', '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', dst)
    elif v == 'fast':
        ff('-i', src, '-af', 'atempo=1.15', '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', dst)

async def edge(text, voice, path):
    import edge_tts
    for _ in range(3):
        try:
            await asyncio.wait_for(edge_tts.Communicate(text, voice).save(path), 30)
            if os.path.getsize(path) > 1000: return True
        except Exception as e:
            print('edge fail', voice, repr(e)[:100], flush=True)
            await asyncio.sleep(1)
    return False

def speakable(t):
    # بين المهام في الجملة الطويلة: فاصلة = وقفة قصيرة زي ما يتنفس اللي يحكي
    for sep in [' ومن بعد ', ' وبعدين ', ' وكمان ']:
        t = t.replace(sep, '،' + sep)
    return t

async def main():
    n = 0
    for r in rows:
        cid, text = r[0], speakable(r[1])
        for name, voice, v in [('ly-omar', 'ar-LY-OmarNeural', 'clean'), ('ly-iman', 'ar-LY-ImanNeural', 'noisy'), ('sa-hamed', 'ar-SA-HamedNeural', 'fast')]:
            if r[2] == 'MULTI' and name == 'sa-hamed': continue
            mp3 = f'/tmp/{cid}_{name}.mp3'
            if await edge(text, voice, mp3):
                finish(mp3, os.path.join(OUT, f'{cid}__{name}-{v}.wav'), v); n += 1
        try:
            from gtts import gTTS
            gTTS(text, lang='ar').save(f'/tmp/{cid}_g.mp3')
            finish(f'/tmp/{cid}_g.mp3', os.path.join(OUT, f'{cid}__google-clean.wav'), 'clean'); n += 1
        except Exception as e:
            print('gtts fail', repr(e)[:100], flush=True)
    print('clips', n, 'cases', len(rows))

asyncio.run(main())
