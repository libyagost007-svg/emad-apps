#!/usr/bin/env python3
"""مختبر جالب 1.4: صور إنستغرام. يلقى منشورات عامة (صورة وحدة، ومنشور فيه أكثر من حاجة) من حسابات رسمية،
ويجرّب نفس طريق الجوال: yt-dlp بلا curl_cffi، مع --ignore-no-formats-error، وبعدين تحميل أكبر صورة مباشرة."""
import json, os, subprocess, sys, urllib.request, struct, time
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True)
LOG = open(os.path.join(OUT, "lab.txt"), "a")
def log(s): print(s, flush=True); LOG.write(s + "\n"); LOG.flush()
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

def profile(user):
    r = urllib.request.Request(f"https://www.instagram.com/api/v1/users/web_profile_info/?username={user}",
        headers={"x-ig-app-id": "936619743392459", "User-Agent": UA, "Accept": "*/*", "Referer": f"https://www.instagram.com/{user}/"})
    try:
        d = json.load(urllib.request.urlopen(r, timeout=20))
    except Exception as e:
        log(f"profile {user}: {e}"); return []
    edges = d["data"]["user"]["edge_owner_to_timeline_media"]["edges"]
    out = []
    for e in edges:
        n = e["node"]; kinds = None
        if n["__typename"] == "GraphSidecar":
            kinds = [c["node"]["__typename"] for c in n.get("edge_sidecar_to_children", {}).get("edges", [])]
        out.append((n["shortcode"], n["__typename"], kinds))
    log(f"profile {user}: " + ", ".join(f"{s}:{t}{'' if k is None else k}" for s, t, k in out))
    return out

def jpeg_size(b):
    i = 2
    while i < len(b):
        if b[i] != 0xFF: i += 1; continue
        m = b[i + 1]
        if m in (0xC0, 0xC1, 0xC2):
            h, w = struct.unpack(">HH", b[i + 5:i + 9]); return w, h
        i += 2 + struct.unpack(">H", b[i + 2:i + 4])[0]
    return None

import re
def score(u, w=0, h=0):
    # نفس قاعدة Engine.thumbScore في جالب
    m = re.search(r"[?&]stp=([^&]+)", u); stp = m.group(1) if m else ""
    crop = re.search(r"(^|_)c\d+\.\d+\.\d+\.\d+a", stp) is not None
    sz = re.search(r"_[ps](\d+)x(\d+)", stp)
    area = w * h if w and h else (int(sz.group(1)) * int(sz.group(2)) if sz else (100_000_000 if (stp or "cdninstagram" in u or "fbcdn" in u) else 1))
    return area // 1000 if crop else area

def ytdlp(*a):
    r = subprocess.run([sys.executable, "-m", "yt_dlp", *a], capture_output=True, text=True, timeout=120)
    return r.returncode, r.stdout, r.stderr

def check(code, label):
    url = f"https://www.instagram.com/p/{code}/"
    rc, o, e = ytdlp("-J", "--flat-playlist", "--no-playlist", url)
    log(f"[{label}] plain -J rc={rc} err={e.strip().splitlines()[-1] if e.strip() else ''}")
    rc, o, e = ytdlp("-J", "--flat-playlist", "--ignore-no-formats-error", url)
    if rc != 0 or not o.strip():
        log(f"[{label}] FAIL -J with ignore: rc={rc} {e.strip()[-600:]}"); return False
    j = json.loads(o.strip().splitlines()[-1])
    with open(os.path.join(OUT, f"{label}-{code}.json"), "w") as f: json.dump(j, f, ensure_ascii=False)
    print("JSONDUMP " + code + " " + json.dumps(j, ensure_ascii=False)[:20000])
    items = j.get("entries") if j.get("_type") == "playlist" else [j]
    log(f"[{label}] type={j.get('_type','video')} title={j.get('title')} items={len(items)}")
    ok = True
    for i, it in enumerate(items):
        fm = [f for f in (it.get("formats") or []) if f.get("vcodec") not in (None, "none")]
        th = it.get("thumbnails") or []
        best = max(th, key=lambda t: score(t["url"], t.get("width") or 0, t.get("height") or 0)) if th else None
        kind = "video" if fm else ("image" if best else "none")
        log(f"  item {i+1}: {kind} formats={len(fm)} thumbs={len(th)} best={best and (best.get('width'), best.get('height'))} url={'yes' if it.get('url') else 'no'}")
        if kind == "image":
            req = urllib.request.Request(best["url"], headers={"User-Agent": UA, "Referer": "https://www.instagram.com/"})
            b = urllib.request.urlopen(req, timeout=30).read()
            wh = jpeg_size(b) if b[:2] == b"\xff\xd8" else None
            log(f"    chosen stp={re.search(r'stp=([^&]+)', best['url']).group(1) if 'stp=' in best['url'] else '-'}")
            log(f"    direct download {len(b)} B {'jpeg' if b[:2]==b'\\xff\\xd8' else b[:4]} size={wh}")
            open(os.path.join(OUT, f"{label}-{code}-{i+1}.jpg"), "wb").write(b)
            ok = ok and len(b) > 20000 and (wh or (0, 0))[0] >= 640
    # نفس الصورة عن طريق المحرك (احتياطي): --playlist-items + --write-thumbnail
    rc, o, e = ytdlp("--skip-download", "--write-thumbnail", "--convert-thumbnails", "jpg", "--ignore-no-formats-error", "--playlist-items", "1", "-o", os.path.join(OUT, f"eng-{label}-%(id)s.%(ext)s"), url)
    log(f"[{label}] engine write-thumbnail rc={rc} files={[x for x in os.listdir(OUT) if x.startswith('eng-'+label)]}")
    return ok

# منشورات عامة عادية (أمثلة منشورة في صفحات أدوات عامة؛ حساب ناسا الرسمي وغيره)
codes = ["DP861NijuwE", "DbtErSrlB2J", "Cuf4s0MNqNr", "DbTB7BCDhX2", "DWZitMjgHp1"]
res = {}
for c in codes:
    try: res[c] = check(c, "post")
    except Exception as e: log(f"[{c}] EXC {e}"); res[c] = False
    time.sleep(3)
# فيديو داخل منشور فيه أكثر من حاجة: برقمه
for f in sorted(os.listdir(OUT)):
    if f.startswith("post-") and f.endswith(".json"):
        j = json.load(open(os.path.join(OUT, f)))
        if j.get("_type") == "playlist":
            for i, it in enumerate(j.get("entries") or []):
                if it.get("formats"):
                    code = f[5:-5]
                    rc, o, e = ytdlp("--playlist-items", str(i + 1), "-f", "b/bv*+ba", "-o", os.path.join(OUT, f"item-{code}-{i+1}.%(ext)s"), f"https://www.instagram.com/p/{code}/")
                    log(f"[{code}] carousel video item {i+1} rc={rc} files={[x for x in os.listdir(OUT) if x.startswith('item-'+code)]} {e.strip()[-300:] if rc else ''}")
                    break
log("RESULT " + json.dumps(res))
