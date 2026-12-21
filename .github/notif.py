#!/usr/bin/env python3
"""يقرا مخرجات «dumpsys notification --noredact» من stdin، ويلقى إشعار التطبيق اللي فيه نص معيّن.

  notif.py channel "<نص>"  → قناة الإشعار (line_… لما يكون على نغمة الخط)
  notif.py silent  "<نص>"  → yes لو الإشعار في المجموعة الصامتة (ما يصوّتش بروحه)، وإلا no
"""
import re
import sys

what, key = sys.argv[1], sys.argv[2]
text = sys.stdin.read()
for block in text.split("NotificationRecord(")[1:]:
    head = block.split("\n", 1)[0]
    if "pkg=ly.emad.rasaili" not in head or key not in block:
        continue
    if what == "channel":
        m = re.search(r"Notification\(channel=(\S+)", block)
        print(m.group(1) if m else "-")
    else:
        print("yes" if re.search(r"groupKey=(silent\b|\S*g:silent\b)", block) else "no")
    sys.exit(0)
print("notfound")
sys.exit(1)
