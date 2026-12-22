import asyncio, subprocess, edge_tts
lines = open('lab/call.txt', encoding='utf-8').read().splitlines()
async def main():
    parts = []
    for i, line in enumerate(lines, 1):
        line = line.strip()
        if not line: continue
        if line == 'SILENCE':
            subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', 'anoisesrc=c=pink:a=0.003:d=12', '-ar', '16000', '-ac', '1', f'p{i}.wav'], check=True)
        else:
            v = 'ar-LY-OmarNeural' if i % 2 == 0 else 'ar-LY-ImanNeural'
            await edge_tts.Communicate(line, v).save(f'p{i}.mp3')
            subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', f'p{i}.mp3', '-af', 'highpass=f=200,lowpass=f=7000,apad=pad_dur=0.8', '-ar', '16000', '-ac', '1', f'p{i}.wav'], check=True)
        parts.append(f"file 'p{i}.wav'")
    open('list.txt', 'w').write('\n'.join(parts) + '\n')
asyncio.run(main())
