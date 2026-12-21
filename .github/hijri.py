#!/usr/bin/env python3
"""التاريخ الهجري المتوقع (أم القرى) لموعد الجدولة الافتراضي: وقت الجهاز + 5 دقائق."""
import datetime, subprocess, zoneinfo
from hijridate import Gregorian

MONTHS = ["محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
          "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"]
sh = lambda *a: subprocess.run(["adb", "shell", *a], capture_output=True, text=True).stdout.strip()
epoch = int(sh("date", "+%s"))
tz = sh("getprop", "persist.sys.timezone") or "UTC"
try:
    z = zoneinfo.ZoneInfo(tz)
except Exception:
    z = datetime.timezone.utc
d = datetime.datetime.fromtimestamp(epoch + 300, z)
h = Gregorian(d.year, d.month, d.day).to_hijri()
print(f"{h.day} {MONTHS[h.month - 1]} {h.year}")
