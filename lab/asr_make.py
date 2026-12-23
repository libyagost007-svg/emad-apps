# عينات التفريغ: مكالمة بلهجة بنغازي (خط وواتساب) + رد آلي زي 120، وتمشي في نفس طريق صدى 1.02 (تسجيل → صدى 8 على 24).
import asyncio, subprocess, json
import numpy as np, soundfile as sf, edge_tts
sr = 16000
def sh(*a): subprocess.run([str(x) for x in a], check=True, capture_output=True)
IVR = ["مرحباً بكم في المدار الجديد.", "لإعادة تعبئة الرصيد، اضغط واحد.", "لمعرفة رصيدك، اضغط اثنين.",
       "لشراء باقات الإنترنت، اضغط ثلاثة.", "للتحدث مع موظف خدمة العملاء، اضغط تسعة."]
async def tts(text, voice, out):
    await edge_tts.Communicate(text, voice).save(out + '.mp3')
    sh('ffmpeg', '-y', '-i', out + '.mp3', '-ar', sr, '-ac', 1, out + '.wav')
async def main():
    await tts(' '.join(IVR), 'ar-SA-ZariyahNeural', 'ivr_clean')
asyncio.run(main())
x, _ = sf.read('ivr_clean.wav', dtype='float32')
sf.write('ivr_in.wav', x, sr)
# الرد الآلي يجي من الشبكة بنطاق الخط، والجوال يسجله من سماعة الأذن (واطي + صدى غرفة + ضجة)
sh('ffmpeg', '-y', '-i', 'ivr_in.wav', '-af', 'highpass=f=300,lowpass=f=3400', '-ar', 8000, 'ivr8.wav')
sh('ffmpeg', '-y', '-i', 'ivr8.wav', '-ar', sr, '-ac', 1, 'ivr_net.wav')
sh('ffmpeg', '-y', '-i', 'ivr_net.wav', '-af', 'aecho=0.7:0.4:18|37:0.22|0.12,volume=-14dB', 'ivr_leak.wav')
sh('ffmpeg', '-y', '-i', 'ivr_leak.wav', '-f', 'lavfi', '-i', 'anoisesrc=c=pink:a=0.002', '-filter_complex', 'amix=inputs=2:duration=first:weights=1 1', '-ar', sr, '-ac', 1, 'ivr_room.wav')
sh('ffmpeg', '-y', '-i', 'ivr_room.wav', '-ar', 24000, '-c:a', 'libopus', '-b:a', '32k', '-application', 'voip', 'ivr_phone.ogg')
sh('ffmpeg', '-y', '-i', 'ivr_phone.ogg', '-ar', sr, '-ac', 1, '-f', 's16le', 'ivr_rec16.pcm')
open('ivr_ref.txt', 'w', encoding='utf-8').write(' '.join(IVR))
calls = [l.strip() for l in open('lab/call.txt', encoding='utf-8') if l.strip() and l.strip() != 'SILENCE']
open('call_ref.txt', 'w', encoding='utf-8').write(' '.join(calls))
print('ok')
