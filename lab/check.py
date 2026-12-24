# what is really inside the files the phone wrote
import subprocess,json,glob,os,numpy as np
def sh(*a): return subprocess.run(a,capture_output=True)
def pr(f): return json.loads(sh('ffprobe','-v','error','-show_streams','-show_format','-of','json',f).stdout or '{}')
def tone(f,hz):
    x=np.frombuffer(sh('ffmpeg','-v','error','-i',f,'-ac','1','-ar','48000','-f','f32le','-').stdout,'f4'); x=x[4800:-4800]
    if len(x)<9600: return None
    w=np.hanning(len(x)); t=np.arange(len(x))/48000; return round(float(20*np.log10(abs((x*w*np.exp(-2j*np.pi*hz*t)).sum())*2/w.sum()+1e-9)),1)
for f in sorted(glob.glob('dev/files/*.mp4')):
    j=pr(f); v=[s for s in j.get('streams',[]) if s['codec_type']=='video']; a=[s for s in j.get('streams',[]) if s['codec_type']=='audio']; n=os.path.basename(f)
    print('FILE',n,j.get('format',{}).get('duration'),[(s['codec_name'],s['width'],s['height'],s['avg_frame_rate'],s.get('nb_frames'),s.get('color_transfer'),s.get('side_data_list',[{}])[0].get('rotation')) for s in v],[(s['codec_name'],s['sample_rate'],s.get('duration')) for s in a],end=' ')
    T={'c1_slow':(660,330),'c2_fast':(440,880),'d1_music':(440,1000),'a1_trim':(440,),'b1_join':(440,660)}.get(n[:-4])
    if T: print('dB',{h:tone(f,h) for h in T},end='')
    print()
for n in('t_circle','t_zoom','t_strips','e_stack','d_text','b1_join','h1_photo'):
    f=f'dev/files/{n}.mp4'
    if os.path.exists(f): sh('ffmpeg','-v','error','-y','-i',f,'-vf','fps=4,scale=200:-1,tile=12x2','-frames:v','1',f'dev/{n}.jpg')
