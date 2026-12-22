#!/usr/bin/env bash
# أصوات الاختبار: عينة 4 ثواني بكل الصيغ + كلام عربي حقيقي للتفريغ
set -e
OUT=app/src/androidTest/assets
mkdir -p "$OUT" /tmp/aud
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=440:duration=4" -f lavfi -i "sine=frequency=1200:duration=4" -filter_complex "amix=inputs=2:normalize=0,volume=1.6" -ar 44100 -ac 2 /tmp/aud/base.wav
ffmpeg -loglevel error -y -i /tmp/aud/base.wav -ac 1 -ar 16000 "$OUT/sample.wav"
ffmpeg -loglevel error -y -i /tmp/aud/base.wav -c:a libmp3lame -b:a 128k "$OUT/sample.mp3"
ffmpeg -loglevel error -y -i /tmp/aud/base.wav -c:a aac -b:a 96k "$OUT/sample.m4a"
ffmpeg -loglevel error -y -i /tmp/aud/base.wav -c:a libopus -b:a 32k "$OUT/sample.ogg"
ffmpeg -loglevel error -y -i /tmp/aud/base.wav -ar 8000 -ac 1 -c:a libopencore_amrnb -b:a 12.2k "$OUT/sample.amr" || echo "no amr encoder (AMR is covered by the round-trip test)"
ffmpeg -loglevel error -y -i /tmp/aud/base.wav -c:a aac -b:a 96k -f adts "$OUT/sample.aac" || true
ffmpeg -loglevel error -y -i /tmp/aud/base.wav -c:a flac "$OUT/sample.flac" || true
TXT="السلام عليكم يا خالد. الحوالة وصلت للمصرف اليوم الصبح، مية ألف دينار. والفرع في بنغازي يفتح بكرة الساعة ثمانية."
( gtts-cli -l ar "$TXT" -o /tmp/aud/speech.mp3 ) || ( edge-tts --voice ar-LY-OmarNeural --text "$TXT" --write-media /tmp/aud/speech.mp3 ) || ( edge-tts --voice ar-SA-HamedNeural --text "$TXT" --write-media /tmp/aud/speech.mp3 )
# نفس جودة المكالمة تقريباً: 16 كيلوهرتز قناة وحدة
ffmpeg -loglevel error -y -i /tmp/aud/speech.mp3 -ac 1 -ar 16000 -b:a 64k "$OUT/speech.mp3"
ls -la "$OUT"
# عيّنة صغيرة داخل التطبيق لزر «جرّب التفريغ» في الإعدادات
mkdir -p app/src/main/assets
ffmpeg -loglevel error -y -i /tmp/aud/speech.mp3 -ac 1 -ar 16000 -c:a libopus -b:a 24k app/src/main/assets/asr_test.ogg
ls -la app/src/main/assets
