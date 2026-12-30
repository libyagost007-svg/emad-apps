#!/bin/bash
# تجربة الخلفية المخفية على المحاكي: نفس أمر المحرّك اللي يطلقه مُعاوِد عبر ADB الداخلي، هنا عبر adb shell (نفس صلاحية shell).
# شاشة اختبار تحاكي بريستو (FakePresto) تنتقل لشاشة مخفية، والمحرّك يضغط «إعادة المحاولة» حتى «تم قبول الطلب».
set -u
P=ly.emad.retry
F=0
adb shell settings put system screen_off_timeout 1800000
adb shell locksettings set-disabled true >/dev/null 2>&1
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
adb logcat -c
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $P/.FakePresto -f 0x10200000 --ei accept 3
sleep 3
echo "----- tasks"; adb shell am stack list 2>&1 | grep -E "RootTask|taskId" | head -12
APK=$(adb shell pm path $P | head -1 | sed 's/package://' | tr -d '\r')
read W H <<< "$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr 'x' ' ')"
DPI=$(adb shell wm density | grep -oE '[0-9]+' | tail -1)
J=$(python3 -c "import json,sys;print(json.dumps({'pkg':'$P','comp':'$P/$P.FakePresto','busy':'السائقين مشغولين، السائقون مشغولون','button':'إعادة المحاولة','accept':'تم قبول','interval_ms':3000,'max':3,'tries':0,'w':int('$W'),'h':int('$H'),'dpi':int('$DPI')}))")
B=$(printf %s "$J" | base64 -w0)
( sleep 150 ) | timeout 160 adb shell "CLASSPATH=$APK exec app_process /system/bin --nice-name=muawid_engine $P.Engine $B 2>&1" > engine.log 2>&1 &
EP=$!
HID=0
for i in $(seq 1 120); do
  sleep 1
  if adb logcat -d -s FakePresto:I | grep -q "display=[1-9]"; then HID=1; fi
  if grep -qE '"state":"(accepted|changed|stuck|timeout|limit|error|stopped)"' engine.log; then break; fi
done
sleep 2
kill $EP 2>/dev/null
echo "----- engine (last lines)"; tail -5 engine.log
echo "----- clicks"; adb logcat -d -s FakePresto:I | grep clicks= | tail -5
C=$(adb logcat -d -s FakePresto:I | grep -oE 'clicks=[0-9]+' | tail -1 | cut -d= -f2)
grep -q '"state":"accepted"' engine.log && echo "PASS hidden.accepted" || { echo "FAIL hidden.accepted"; F=1; }
[ "${C:-0}" = "3" ] && echo "PASS hidden.threeClicks" || { echo "FAIL hidden.threeClicks (got ${C:-0})"; F=1; }
[ "$HID" = "1" ] && echo "PASS hidden.ranOnHiddenDisplay" || { echo "FAIL hidden.ranOnHiddenDisplay"; F=1; }
sleep 2
echo "----- after"; adb shell am stack list 2>&1 | grep -E "RootTask|FakePresto" | head -8
WD=$(adb shell am stack list | awk '/RootTask id=/{match($0,/displayId=[0-9]+/);d=substr($0,RSTART+10,RLENGTH-10)} /FakePresto/{print d; exit}')
[ "$WD" = "0" ] && echo "PASS hidden.returnedToScreen" || { echo "FAIL hidden.returnedToScreen (display=$WD)"; F=1; }
adb shell am force-stop $P
exit $F
