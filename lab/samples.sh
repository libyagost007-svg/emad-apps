set -e; mkdir -p s; cd s; X="-loglevel error -y"; ENC="-c:v libx264 -preset veryfast -pix_fmt yuv420p -g 60"
ffmpeg $X -f lavfi -i testsrc2=s=1920x1080:r=30:d=12 -f lavfi -i sine=440:r=48000:d=12 $ENC -b:v 8M -c:a aac a.mp4 &
ffmpeg $X -f lavfi -i testsrc=s=1080x1920:r=60:d=6 -f lavfi -i sine=660:r=44100:d=6 $ENC -b:v 8M -c:a aac b.mp4 &
ffmpeg $X -f lavfi -i "mandelbrot=s=1080x1920:r=30:start_scale=2:end_scale=0.3:end_pts=180" -t 6 $ENC -b:v 8M -an b30.mp4 & wait
ffmpeg $X -f lavfi -i smptehdbars=s=1280x720:r=24:d=5 $ENC -an c0.mp4 && ffmpeg $X -display_rotation 90 -i c0.mp4 -c copy c.mp4
ffmpeg $X -f lavfi -i testsrc2=s=3840x2160:r=30:d=4 -f lavfi -i sine=500:d=4 $ENC -b:v 40M -c:a aac k4.mp4 &
ffmpeg $X -f lavfi -i testsrc2=s=1920x1080:r=30:d=3 -vf format=yuv420p10le -c:v libx265 -preset ultrafast -x265-params "log-level=error:colorprim=bt2020:transfer=arib-std-b67:colormatrix=bt2020nc" -tag:v hvc1 -an hdr.mp4 &
ffmpeg $X -f lavfi -i testsrc=s=640x360:r=15:d=60 -f lavfi -i sine=300:d=60 $ENC -b:v 150k -c:a aac -b:a 32k l0.mp4 && ffmpeg $X -stream_loop 59 -i l0.mp4 -c copy long.mp4 &
ffmpeg $X -f lavfi -i sine=1000:r=44100:d=4 -b:a 128k music.mp3 & wait
rm c0.mp4 l0.mp4; ls -la
