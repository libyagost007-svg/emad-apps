# Made samples only: test cards, plain colours, tones, a computer voice. Nothing of anyone's.
set -e; mkdir -p s; cd s; X="-loglevel error -y"; ENC="-c:v libx264 -preset veryfast -pix_fmt yuv420p -g 30"; T="-colorspace bt709 -color_primaries bt709 -color_trc bt709 -color_range tv"; V="scale=out_color_matrix=bt709:out_range=tv,format=yuv420p"
ffmpeg $X -f lavfi -i testsrc2=s=1920x1080:r=30:d=12 -f lavfi -i sine=440:r=48000:d=12 $ENC -b:v 8M -c:a aac a.mp4 &
ffmpeg $X -f lavfi -i testsrc=s=1080x1920:r=60:d=6 -f lavfi -i sine=660:r=44100:d=6 $ENC -b:v 8M -c:a aac b.mp4 &
ffmpeg $X -f lavfi -i "mandelbrot=s=1080x1920:r=30:start_scale=2:end_scale=0.3:end_pts=180" -t 6 $ENC -b:v 8M -an b30.mp4 & wait
(ffmpeg $X -f lavfi -i smptehdbars=s=1280x720:r=24:d=5 $ENC -an c0.mp4 && ffmpeg $X -display_rotation 90 -i c0.mp4 -c copy c.mp4) &
ffmpeg $X -f lavfi -i testsrc2=s=3840x2160:r=30:d=4 -f lavfi -i sine=500:d=4 $ENC -b:v 40M -c:a aac k4.mp4 &
ffmpeg $X -f lavfi -i testsrc2=s=1920x1080:r=30:d=3 -vf format=yuv420p10le -c:v libx265 -preset ultrafast -x265-params "log-level=error:colorprim=bt2020:transfer=arib-std-b67:colormatrix=bt2020nc" -tag:v hvc1 -an hdr.mp4 & wait
(ffmpeg $X -f lavfi -i testsrc=s=640x360:r=15:d=60 -f lavfi -i sine=300:d=60 $ENC -b:v 150k -c:a aac -b:a 32k l0.mp4 && ffmpeg $X -stream_loop 59 -i l0.mp4 -c copy long.mp4) &
for q in "red 0xE02020 440 720x1280" "blue 0x2040E0 660 720x1280" "red_wide 0xE02020 440 1280x720"; do set -- $q; ffmpeg $X -f lavfi -i color=c=$2:s=$4:r=30:d=4 -f lavfi -i sine=$3:r=48000:d=4 -vf "$V" $ENC $T -c:a aac $1.mp4 & done
ffmpeg $X -f lavfi -i color=c=0xE02020:s=360x720:r=30:d=2 -f lavfi -i color=c=0x20C040:s=360x720:r=30:d=2 -filter_complex "hstack,$V" $ENC $T -an halves.mp4 &
ffmpeg $X -f lavfi -i sine=1000:r=44100:d=4 -b:a 128k music.mp3 & wait
python3 - <<'P'
import numpy as np,wave,asyncio,subprocess
from PIL import Image
r=44100; t=np.arange(r*24)/r; x=np.zeros(len(t))
for i,c in enumerate([(220,277,330),(196,247,294),(174,220,262),(196,247,330)]*3): m=(t>=i*2)&(t<i*2+2); x[m]+=sum(np.sin(2*np.pi*f*t[m]) for f in c)*.08
for k in np.arange(0,24,.5): q=t-k; m=(q>=0)&(q<.25); x[m]+=.7*np.sin(2*np.pi*(60*q[m]+18*(1-np.exp(-q[m]*20))))*np.exp(-q[m]*14)
w=wave.open('song.wav','wb'); w.setparams((1,2,r,0,'NONE','')); w.writeframes((np.clip(x,-1,1)*30000).astype('<i2').tobytes()); w.close()
a=np.zeros((600,800,3),'uint8'); a[:,:400]=(224,32,32); a[:,400:]=(32,192,64); im=Image.fromarray(a); e=im.getexif(); e[274]=6; im.save('turned.jpg',quality=95,exif=e)
y,z=np.mgrid[0:9000:3,0:12000:3]; g=np.stack([(z/12000*200+30),(y/9000*200+30),((z//300+y//300)%2*60+90)],-1).astype('uint8'); Image.fromarray(g).resize((12000,9000)).save('photo12k.jpg',quality=80)
TXT='السلام عليكم، توا وصلتنا بضاعة جديدة هلبا في المحل. عندنا شناطي وساعات وكنادر، والأسعار كويسة ومناسبة للكل. الشنطة هذي بمية وعشرين دينار، والساعة بخمسة وثمانين. لو تبي تحجز ابعتلنا على الواتساب، والتوصيل داخل بنغازي في نفس اليوم.'
import edge_tts
async def go():
    m=[]; f=open('v.mp3','wb')
    async for c in edge_tts.Communicate(TXT,'ar-LY-OmarNeural',boundary='WordBoundary').stream():
        if c['type']=='audio': f.write(c['data'])
        elif c['type']=='WordBoundary': m.append((c['offset']/1e7,c['text']))
    f.close(); return m
for i in range(5):
    try: M=asyncio.run(go()); break
    except Exception as e: print('voice',e)
open('speech.txt','w').write(TXT); open('speech.times','w').write('\n'.join(f'{a:.3f}\t{b}' for a,b in M))
P
ffmpeg $X -i song.wav -b:a 160k song.mp3; ffmpeg $X -f lavfi -i color=c=0x553344:s=720x1280:r=30:d=60 -i v.mp3 -shortest $ENC -c:a aac -b:a 128k speech.mp4; ffmpeg $X -f lavfi -i color=c=black:s=320x568:r=15:d=8 -f lavfi -i anullsrc=r=44100:cl=mono -shortest $ENC -c:a aac silent.mp4
head -c 90000 a.mp4 > broken.mp4; head -c 3000 /dev/urandom > broken.jpg; : > empty.mp4; : > empty.jpg
cp ../lab/img/*.jpg ../lab/img/*.mask.png .; cp ../lab/img/er0_clean.png photo.jpg; cp ../lab/img/er1.png erase.png; cp ../lab/img/er1_mask.png erase_mask.png; rm -f c0.mp4 l0.mp4 song.wav v.mp3; ls -la
