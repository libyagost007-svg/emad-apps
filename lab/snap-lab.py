#!/usr/bin/env python3
"""مختبر سناب شات (حسابات علامات تجارية عامة بس، بلا تسجيل دخول):
- شن يرجع المحرك (yt-dlp نفس نسخة الجوال) لكل شكل رابط: /add/<user>/<id>، /@user، /spotlight/، /p/، /add/<user>
- شن فيه صفحة الحساب العامة (__NEXT_DATA__): القصة ولقطاتها (فيديو/صورة) وروابطها
- هل رابط اللقطة يتحمل مباشرة بلا كوكيز"""
import json, re, sys, subprocess, urllib.request, urllib.error, os
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
OUT = sys.argv[1] if len(sys.argv) > 1 else "out"; os.makedirs(OUT, exist_ok=True)
IMP = os.environ.get("IMP") == "1"
def get(u, method="GET"):
    if IMP:
        from curl_cffi import requests as cr
        try:
            r = cr.get(u, impersonate="chrome", headers={"Accept-Language": "en-US,en;q=0.9"}, timeout=30, allow_redirects=True)
            return r.status_code, str(r.url), r.headers.get("content-type", ""), r.content
        except Exception as e: return -1, u, "", str(e).encode()
    req = urllib.request.Request(u, headers={"User-Agent": UA, "Accept-Language": "en-US,en;q=0.9"}, method=method)
    try:
        r = urllib.request.urlopen(req, timeout=30); return r.status, r.geturl(), r.headers.get("content-type", ""), (r.read() if method == "GET" else b"")
    except urllib.error.HTTPError as e: return e.code, u, e.headers.get("content-type", ""), e.read()
    except Exception as e: return -1, u, "", str(e).encode()
def ytdlp(u):
    r = subprocess.run(["yt-dlp", "-J", "--no-playlist", "--no-warnings"] + (["--impersonate", "chrome"] if IMP else []) + [u], capture_output=True, text=True, timeout=120)
    if r.returncode == 0:
        try:
            j = json.loads(r.stdout); ents = j.get("entries")
            return f"OK type={j.get('_type','video')} ext={j.get('ext')} id={j.get('id')} entries={len(ents) if ents else 0} url={'yes' if j.get('url') else 'no'} extractor={j.get('extractor')}"
        except Exception as e: return f"OK-but-bad-json {e}"
    return "ERR " + " | ".join(l for l in (r.stderr or "").splitlines() if "ERROR" in l)[:300]
def nd(html):
    m = re.search(rb'<script id="__NEXT_DATA__" type="application/json">(.*?)</script>', html, re.S)
    return json.loads(m.group(1)) if m else None
def rsc(html):
    """صفحات سناب الجديدة (App Router): البيانات في self.__next_f.push، مش __NEXT_DATA__. نجمعوها ونطلعوا القصة."""
    parts = re.findall(rb'self\.__next_f\.push\(\[1,"(.*?)"\]\)</script>', html, re.S)
    txt = "".join(json.loads('"' + p.decode("utf-8", "replace") + '"') for p in parts if True)
    print(f"  rsc chunks={len(parts)} chars={len(txt)} snapId={txt.count('snapId')} mediaUrl={txt.count('mediaUrl')} snapList={txt.count('snapList')} sc-cdn={txt.count('sc-cdn.net')} video-tags={html.count(b'<video')}")
    i = txt.find('"snapList"')
    if i >= 0: print("  around snapList:", txt[i:i+700].replace("\n", " "))
    # نلقوا كائن فيه "story" ونفكوه
    for key in ('"story":', '"pageProps":', '"userProfile":'):
        j = txt.find(key); print(f"  key {key} at {j}")
    m = re.search(r'"snapList":(\[.*?\])\s*,\s*"', txt, re.S)
    if m:
        try:
            snaps = json.loads(m.group(1)); return {"props": {"pageProps": {"story": {"snapList": snaps}}}}
        except Exception as e: print("  snapList json fail", e)
    return None
def walk(o, path=""):
    if isinstance(o, dict):
        for k, v in o.items(): yield from walk(v, f"{path}.{k}")
    elif isinstance(o, list):
        for i, v in enumerate(o[:3]): yield from walk(v, f"{path}[{i}]")
    else: yield path, o
print("yt-dlp", subprocess.run(["yt-dlp", "--version"], capture_output=True, text=True).stdout.strip())
users = ["snapchat", "nba", "espn", "nfl", "natgeo", "cnn", "nasa", "complex", "mtv", "bleacherreport"]
done_add = False
for u in users:
    st, final, ct, body = get(f"https://www.snapchat.com/@{u}")
    d = nd(body) if st == 200 else None
    if st == 200 and not d: d = rsc(body)
    print(f"\n=== @{u}: status={st} final={final} next_data={'yes' if d else 'no'} bytes={len(body)} body={body[:60]!r}")
    if not d: continue
    pp = d.get("props", {}).get("pageProps", {})
    print("pageProps keys:", list(pp.keys())[:40])
    story = pp.get("story") or {}
    snaps = story.get("snapList") or []
    print(f"story snaps: {len(snaps)}; story keys: {list(story.keys())[:20]}")
    for s in snaps[:4]:
        sid = (s.get("snapId") or {}).get("value") if isinstance(s.get("snapId"), dict) else s.get("snapId")
        urls = s.get("snapUrls") or {}
        mu = urls.get("mediaUrl", ""); print(f"  snap id={sid} type={s.get('snapMediaType')} keys={list(s.keys())[:12]} media={mu[:70]}")
    for k in ("spotlightHighlights", "curatedHighlights", "spotlightStoryMetadata", "lenses"):
        v = pp.get(k); print(f"  {k}: {type(v).__name__} {len(v) if isinstance(v,(list,dict)) else ''}")
    # كل المسارات اللي فيها snapId أو mediaUrl (أول ظهور)
    seen = set()
    for p, v in walk(pp):
        key = re.sub(r"\[\d+\]", "[]", p)
        if (key.endswith("mediaUrl") or "snapId" in key or key.endswith("webUrl") or "spotlight" in key.lower()) and key not in seen:
            seen.add(key); print("  path", key, str(v)[:90])
    if snaps and not done_add:
        done_add = True; s0 = snaps[0]
        sid = (s0.get("snapId") or {}).get("value") if isinstance(s0.get("snapId"), dict) else s0.get("snapId")
        mu = (s0.get("snapUrls") or {}).get("mediaUrl", "")
        forms = {"add-id": f"https://www.snapchat.com/add/{u}/{sid}?share_id=AAAA&locale=en-US",
                 "add-id-bare": f"https://www.snapchat.com/add/{u}/{sid}",
                 "add": f"https://www.snapchat.com/add/{u}", "at": f"https://www.snapchat.com/@{u}",
                 "at-id": f"https://www.snapchat.com/@{u}/{sid}", "story": f"https://story.snapchat.com/@{u}"}
        for name, url in forms.items():
            st2, fin2, ct2, b2 = get(url); d2 = nd(b2) if st2 == 200 else None
            hit = sid and sid.encode() in b2
            print(f"  FORM {name}: http={st2} final={fin2[:90]} next_data={'yes' if d2 else 'no'} contains-snap-id={hit}")
            print(f"    engine: {ytdlp(url)}")
        if mu:
            st3, fin3, ct3, b3 = get(mu); print(f"  MEDIA direct: http={st3} type={ct3} bytes={len(b3)} head={b3[:12]!r}")
# أشكال سبوتلايت من أي صفحة
st, fin, ct, body = get("https://www.snapchat.com/spotlight"); d = nd(body) if st == 200 else None
print(f"\n=== /spotlight: http={st} next_data={'yes' if d else 'no'}")
ids = re.findall(rb'/spotlight/([A-Za-z0-9_-]{20,})', body)[:2]
for i in ids:
    url = "https://www.snapchat.com/spotlight/" + i.decode(); print("  FORM spotlight:", url[:80], "->", ytdlp(url))
