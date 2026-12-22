#!/usr/bin/env python3
"""probe.py <dumpfile> <text> <prevkey>: for the app's notification containing <text>, print its key, channel, sound,
and which notification the system last played a sound for (mSoundNotificationKey)."""
import re, sys
text = open(sys.argv[1], encoding="utf-8", errors="replace").read()
key_txt, prev = sys.argv[2], sys.argv[3]
sk = re.search(r"mSoundNotificationKey=(\S+)", text)
sk = sk.group(1) if sk else "none"
blocks = text.split("NotificationRecord(")[1:]
rec = None
keys = {}
for b in blocks:
    head = b.split("\n", 1)[0]
    if "pkg=ly.emad.rasaili" not in head: continue
    if re.search(r"Notification\(channel=(bank_alert|salary|bundles)", b) and key_txt not in ("bank_alert_q", "salary_q"):
        # التنبيه المرافق (خصم كبير، راتب، باقة) فيه نفس اسم المرسل؛ نبوا إشعار الرسالة نفسها
        k = re.search(r"key=(\S+?):", head); ch = re.search(r"Notification\(channel=(\S+)", b)
        if k: keys[k.group(1)] = (k.group(1), ch.group(1) if ch else "?", "?")
        continue
    k = re.search(r"key=(\S+?):", head)
    ch = re.search(r"Notification\(channel=(\S+)", b)
    snd = re.search(r"\bmSound=(\S+)|\bsound=(\S+)", b)
    info = (k.group(1) if k else "?", ch.group(1) if ch else "?", (snd.group(1) or snd.group(2)) if snd else "?")
    keys[info[0]] = info
    if key_txt in b and rec is None: rec = info
if rec is None:
    print("RESULT notification-not-found soundKey=%s" % sk); sys.exit(0)
played = "no-new-sound" if sk == prev else ("message" if sk == rec[0] else "OTHER:" + str(keys.get(sk, (sk, "?", "?"))))
print("RESULT key=%s channel=%s sound=%s soundKey=%s played=%s" % (rec[0], rec[1], rec[2], sk, played))
