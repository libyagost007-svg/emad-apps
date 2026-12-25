#!/usr/bin/env python3
"""جالب 1.7 الجولة 3: اختيار الصيغة الجديد (نفس Engine.select) على روابط عامة: شن يختار لكل جودة."""
import subprocess
THR = {2160: 2000, 1440: 1400, 1080: 1000, 720: 700, 480: 460, 360: 340, 240: 220, 144: 0}
def select(h, pref):
    C = "[vcodec~='^(avc|h264)']"; H = "[vcodec~='^(hev|hvc|h265)']"
    if h <= 0: r = ru = ""; tail = "bv*+ba/b"
    else:
        lo = THR.get(h, 0); hi = min([v for v in THR.values() if v > lo] or [100000])
        r = f"[height>={lo}][height<{hi}]"; ru = f"[height>=?{lo}][height<?{hi}]"; tail = f"bv*[height<{hi}]+ba/b[height<{hi}]/bv*+ba/b"
    comp = [f"bv*{r}{C}+ba[acodec^=mp4a]", f"bv*{r}{C}+ba", f"b{r}{C}", f"b{ru}[vcodec^=?avc][acodec!=?none]", f"bv*{r}{H}+ba", f"b{r}{H}", f"bv*{r}{C}"]
    rest = [f"bv*{r}+ba[ext=m4a]", f"bv*{r}+ba", f"b{r}"] if h > 0 else []
    return "/".join((comp if pref else []) + rest + [tail])
CASES = [("https://www.instagram.com/p/DXMl0MNDFks/", [(1080, True), (1440, False), (0, True)]),
         ("https://www.instagram.com/p/DYmvmjzkSUL/", [(1080, True), (1440, False), (720, False)]),
         ("https://www.instagram.com/reel/Chunk8-jurw/", [(1080, True), (720, True)]),
         ("https://www.instagram.com/p/CugQtV7LZXj/", [(1080, True), (720, True)]),
         ("https://www.instagram.com/p/C2xiOlzr1Na/", [(1080, True)]),
         ("https://www.tiktok.com/@scout2015/video/6718335390845095173", [(1080, True), (0, True)]),
         ("https://www.facebook.com/facebook/videos/10153231379946729/", [(0, True), (720, True)]),
         ("https://vimeo.com/76979871", [(1080, True), (720, True)]),
         ("https://x.com/NASA/status/1856404937838899649", [(720, True), (1080, True)])]
for u, qs in CASES:
    for h, pref in qs:
        p = subprocess.run(["yt-dlp", "--no-cache-dir", "-f", select(h, pref), "--print", "%(format_id)s | %(vcodec)s | %(acodec)s | %(width)sx%(height)s", u], capture_output=True, text=True)
        print(f"SEL {u.split('/')[2]}:{u.rstrip('/').split('/')[-1][:12]} h={h} pref={pref} -> " + (p.stdout.strip() or "ERR " + (p.stderr.strip().splitlines() or ['?'])[-1][:140]))
