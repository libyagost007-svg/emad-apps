#!/bin/bash
# ملفات خادم الاختبار: مقطع قصير، مقطع كبير (للإكمال بعد قطع النت)، وصفحة فيها فيديو بصورة (للغلاف)
mkdir -p /tmp/srv; cd /tmp/srv
ffmpeg -y -loglevel error -f lavfi -i testsrc=size=640x360:rate=25 -f lavfi -i sine=frequency=440:sample_rate=44100 -t 12 -c:v libx264 -pix_fmt yuv420p -c:a aac -b:a 128k clip.mp4
ffmpeg -y -loglevel error -f lavfi -i testsrc2=size=854x480:rate=25 -f lavfi -i sine=frequency=330:sample_rate=44100 -t 40 -c:v libx264 -b:v 2M -maxrate 2M -bufsize 1M -pix_fmt yuv420p -c:a aac -b:a 128k big.mp4
ffmpeg -y -loglevel error -f lavfi -i "testsrc2=size=1440x1800" -frames:v 1 -q:v 2 photo.jpg
ffmpeg -y -loglevel error -f lavfi -i "color=c=0x1A47A0:size=500x500,drawbox=x=100:y=100:w=300:h=300:color=white@0.9:t=fill" -frames:v 1 cover.jpg
cat > song.html <<'H'
<!DOCTYPE html><html><head><meta charset="utf-8"><title>أغنية تجريبية</title></head>
<body><video controls poster="http://10.0.2.2:8080/cover.jpg"><source src="http://10.0.2.2:8080/clip.mp4" type="video/mp4"></video></body></html>
H
ls -la /tmp/srv
