# Captions: a shop reel in Libyan speech (made voices), clean and under music; letter/word errors and how late each word lights up
import asyncio,edge_tts,subprocess,json,re,time,sys,numpy as np,soundfile as sf
sr=16000
def sh(*a): return subprocess.run([str(x) for x in a],check=True,capture_output=True,text=True)
TXT={'omar':('ar-LY-OmarNeural','السلام عليكم، توا وصلتنا بضاعة جديدة هلبا في المحل. عندنا شناطي وساعات وكنادر، والأسعار كويسة ومناسبة للكل. الشنطة هذي بمية وعشرين دينار، والساعة بخمسة وثمانين. لو تبي تحجز ابعتلنا على الواتساب، والتوصيل داخل بنغازي في نفس اليوم. تعالوا للمحل وشوفوا بروحكم، نستنوا فيكم.'),
 'iman':('ar-LY-ImanNeural','مساء الخير، اليوم نوريكم كيف تنظفوا الشنطة الجلد في الحوش. أول حاجة نمسحوها بقطعة قماش ناشفة، وبعدين نحطوا شوية صابون في مية دافية. ما تحطوهاش في الشمس، خلوها تنشف بروحها. وفي الآخر ندهنوها بالكريم باش ترجع تلمع كيف الجديدة. لو عجبكم الفيديو تابعونا، وغدوة نوريكم حاجة ثانية.')}
P="فيديو باللهجة الليبية من بنغازي. توا، هلبا، نبي، تبي، شن، باهي، كويسة، باش، بروحكم، غدوة، الحوش، نوريكم، المحل، البضاعة، الشنطة، الكندرة، الساعة، دينار، الواتساب، التوصيل، بنغازي."
def norm(t):
    t=re.sub(r'[\u064B-\u0652\u0640]','',t); t=re.sub(r'[إأآٱ]','ا',t).replace('ى','ي').replace('ة','ه').replace('ؤ','و').replace('ئ','ي'); return ' '.join(re.sub(r'[^\u0621-\u064A0-9\s]',' ',t).split())
def ed(a,b):
    d=list(range(len(b)+1))
    for i in range(1,len(a)+1):
        p,d[0]=d[0],i
        for j in range(1,len(b)+1): p,d[j]=d[j],min(d[j]+1,d[j-1]+1,p+(a[i-1]!=b[j-1]))
    return d[len(b)]
async def tts(n,v,t):
    w=[]; f=open(n+'.mp3','wb')
    async for c in edge_tts.Communicate(t,v,boundary='WordBoundary').stream():
        if c['type']=='audio': f.write(c['data'])
        elif c['type']=='WordBoundary': w.append((c['offset']/1e7,c['text']))
    f.close(); sh('ffmpeg','-y','-i',n+'.mp3','-ar',sr,'-ac',1,n+'.wav'); return w
REF={n:asyncio.run(tts(n,*vt)) for n,vt in TXT.items()}
def music(n):
    t=np.arange(n)/sr; x=np.zeros(n)
    for i,ch in enumerate([(220,277,330),(196,247,294),(174,220,262),(196,247,330)]*20):
        a,b=int(i*2*sr),int((i+1)*2*sr)
        if a>=n: break
        tt=t[a:min(b,n)]; x[a:min(b,n)]+=sum(np.sin(2*np.pi*f*tt)+.4*np.sin(4*np.pi*f*tt) for f in ch)*.12
    rng=np.random.default_rng(1)
    for k in np.arange(0,n/sr,.5):
        a=int(k*sr); m=min(n-a,int(.25*sr)); q=np.arange(m)/sr; x[a:a+m]+=.8*np.sin(2*np.pi*(60*q+18*(1-np.exp(-q*20))))*np.exp(-q*14); a+=int(.25*sr); m=min(max(0,n-a),int(.08*sr)); x[a:a+m]+=.25*rng.normal(0,1,m)*np.exp(-np.arange(m)/sr*50)
    return x/np.sqrt((x**2).mean())
M=json.loads(sys.argv[1]); rows=[]
for n in TXT:
    x,_=sf.read(n+'.wav'); rv=np.sqrt((x**2).mean())
    for tag,db in[('clean',None),('music-15dB',-15),('music-8dB',-8)]:
        y=x if db is None else x+music(len(x))*rv*10**(db/20); y=y/max(1,abs(y).max()*1.02); wf=f'{n}_{tag}.wav'; sf.write(wf,y,sr)
        for mn,(mf,dtw) in M.items():
            t=time.time(); sh('./b/bin/whisper-cli','-m',mf,'-f',wf,'-l','ar','-t','4','-bs','1','-bo','1','-np','-sns','--prompt',P,'-ojf','-of','o','-dtw',dtw,'-nfa'); el=time.time()-t
            j=json.loads(open('o.json','rb').read().decode('utf-8','replace')); txt=' '.join(s['text'] for s in j['transcription']); r,h=norm(TXT[n][1]),norm(txt)
            # words with their times: a token that opens with a space opens a word
            W=[]
            for s in j['transcription']:
                for k in s['tokens']:
                    if k['text'].startswith('[_'): continue
                    if k['text'].startswith(' ') or not W: W.append([k['offsets']['from']/1000,k.get('t_dtw',-1)/100,k['text']])
                    else: W[-1][2]+=k['text']
            def err(ix):
                e=[]; i=0
                for ts,rw in REF[n]:
                    for q in range(i,min(i+8,len(W))):
                        if norm(W[q][2]) and norm(W[q][2])==norm(rw) and W[q][ix]>=0: e.append(W[q][ix]-ts); i=q+1; break
                return e
            o=dict(voice=n,mix=tag,model=mn,cer=round(ed(r.replace(' ',''),h.replace(' ',''))/len(r.replace(' ','')),3),wer=round(ed(r.split(),h.split())/len(r.split()),3),rtf=round(el/(len(x)/sr),2),dur=round(len(x)/sr,1))
            for nm,ix in(('tok',0),('dtw',1)):
                e=np.array(err(ix)); 
                if len(e): o[nm]=dict(n=len(e),of=len(REF[n]),median=round(float(np.median(e)),2),p90abs=round(float(np.percentile(abs(e-np.median(e)),90)),2))
            rows.append(o); print('ASR',json.dumps(o,ensure_ascii=False),flush=True); print('   ',txt[:400],flush=True)
json.dump(rows,open('out/asr.json','w'),ensure_ascii=False)
