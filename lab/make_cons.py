import asyncio, subprocess, edge_tts, json
pairs=[l.split() for l in open('lab/cons.txt',encoding='utf-8') if l.strip()]
async def main():
    parts=[]; words=[]; i=0
    for a,b in pairs:
        for w,other in ((a,b),(b,a)):
            for v in ('ar-LY-OmarNeural','ar-LY-ImanNeural'):
                i+=1
                await edge_tts.Communicate(f"الكلمة هي {w}.", v).save(f'c{i}.mp3')
                subprocess.run(['ffmpeg','-loglevel','error','-y','-i',f'c{i}.mp3','-af','highpass=f=200,lowpass=f=7000,apad=pad_dur=0.7','-ar','16000','-ac','1',f'c{i}.wav'],check=True)
                parts.append(f"file 'c{i}.wav'"); words.append([w,other])
    open('clist.txt','w').write('\n'.join(parts)+'\n')
    json.dump(words, open('cons_words.json','w',encoding='utf-8'), ensure_ascii=False)
asyncio.run(main())
