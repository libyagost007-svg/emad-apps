#!/bin/bash
# الطريقة المخفية بأزمنة قصيرة: المعدّل الذي يحدث فعلًا على الشاشة المخفية، من توقيت الضغطات نفسها.
set -u
P=ly.emad.retry; F=0
adb shell settings put system screen_off_timeout 1800000
adb shell locksettings set-disabled true >/dev/null 2>&1
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
APK=$(adb shell pm path $P | head -1 | sed 's/package://' | tr -d '\r')
read W H <<< "$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr 'x' ' ')"
DPI=$(adb shell wm density | grep -oE '[0-9]+' | tail -1)
one() { # name interval_ms accept reply least most [rows]
  adb shell am force-stop $P; adb logcat -c
  local X=""; [ "$4" = 0 ] && X="--ez banner true"; [ -n "${7:-}" ] && X="$X --ei rows $7"
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $P/.FakePresto -f 0x10200000 --ei accept $3 --ei reply $4 $X > /dev/null
  sleep 3
  J=$(python3 -c "import json;print(json.dumps({'pkg':'$P','comp':'$P/$P.FakePresto','busy':'السائقين مشغولين','button':'إعادة المحاولة','accept':'تم قبول','interval_ms':$2,'max':3,'tries':0,'w':int('$W'),'h':int('$H'),'dpi':int('$DPI')}))")
  B=$(printf %s "$J" | base64 -w0)
  ( sleep 80 ) | timeout 85 adb shell "CLASSPATH=$APK exec app_process /system/bin --nice-name=muawid_engine $P.Engine $B 2>&1" > engine-$1.log 2>&1 &
  local EP=$!
  for i in $(seq 1 75); do sleep 1; grep -qE '"state":"(accepted|changed|stuck|timeout|limit|error|stopped)"' engine-$1.log && break; done
  sleep 1; kill $EP 2>/dev/null
  adb logcat -d -s FakePresto:I | grep -oE 'clicks=[0-9]+ display=[0-9]+ t=[0-9]+' > t-$1.txt
  python3 - "$@" <<'PY' || F=1
import re, sys, json
name, ms, acc, reply, least, most = sys.argv[1], *map(int, sys.argv[2:7])
rows = [tuple(map(int, re.findall(r'\d+', l))) for l in open(f't-{name}.txt')]
last = [l for l in open(f'engine-{name}.log', encoding='utf8', errors='replace') if l.startswith('S ')][-1:]
if len(rows) < 2: print(f'FAIL hiddenSpeed.{name} only {len(rows)} presses', last); sys.exit(1)
g = sorted(b[2] - a[2] for a, b in zip(rows, rows[1:])); avg = (rows[-1][2] - rows[0][2]) / (len(rows) - 1); med = g[len(g) // 2]
shown = json.loads(last[0][2:]).get('real') if last else None
ok = len(rows) == acc and all(r[1] > 0 for r in rows) and least <= med <= most and '"accepted"' in (last[0] if last else '')
print(f"MEASURE hidden fullRead={json.loads(last[0][2:]).get("read") if last else None}ms chosen={ms} reply={reply} rows={sys.argv[7] if len(sys.argv) > 7 else 0} average={avg:.0f} median={med} shortest={g[0]} longest={g[-1]} presses={len(rows)} shown={shown}")
print(('PASS' if ok else 'FAIL') + f' hiddenSpeed.{name}', '' if ok else last)
sys.exit(0 if ok else 1)
PY
}
one tenth 100 50 0 95 220
one tenthCrowded 100 50 0 95 220 300
one slowCrowded 200 5 1500 1490 2400 300
one half 500 16 0 495 640
one second 1000 8 0 995 1150
one slow 200 6 1500 1490 2100
adb shell am force-stop $P
exit $F
