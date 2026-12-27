# the same measurement with the reading of protected screens turned on: it sleeps between presses, so nothing may be added
adb root; sleep 3; adb wait-for-device; adb shell pm enable ly.emad.qabas/ly.emad.qabas.Hear; cp battery-raw.txt battery-raw-off.txt 2>/dev/null
BATTERY_SETUP="$BATTERY_SETUP;pm enable ly.emad.qabas/ly.emad.qabas.Hear;settings put secure enabled_accessibility_services ly.emad.qabas/ly.emad.qabas.Hear;settings put secure accessibility_enabled 1" python3 .github/tools/battery-check.py measure a/app-release.apk heard.json 180
adb shell dumpsys activity services ly.emad.qabas | grep -c "\.Hear" | tee dev/heard.txt; cat heard.json; cp heard.json battery-raw.txt dev/
grep -qv '^0' dev/heard.txt && python3 - <<'PY'
import json,sys; a=json.load(open("battery.json")); b=json.load(open("heard.json")); print("off",a,"\non",b); f=lambda k:(b.get(k) or 0)-(a.get(k) or 0); sys.exit(0 if f("mah")<=.3 and f("wakeups")<=0 and f("jobs")<=0 and f("wl_ms")<=2000 and f("cpu_ms")<=3000 else 1)
PY
