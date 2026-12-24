#!/usr/bin/env python3
"""منشورات إنستغرام اللي بيانتها بلا دخول فيها موسيقى: شن نوعها (صورة/فيديو/ألبوم)، وشن في music_info بالكامل،
وفيه رابط صوت؟ وشن يرجع المحرك (yt-dlp) لنفس المنشور."""
import asyncio, json, re, subprocess
from playwright.async_api import async_playwright
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
CODES = ["DXMl0MNDFks", "DYyhGzHtszp", "Ck2yDEfr-ee", "CugQtV7LZXj", "C2xiOlzr1Na", "DYmvmjzkSUL"]
def objs(t, key):
    out = []
    for m in re.finditer('"' + key + '":', t):
        i = m.end()
        if t[i] != "{": continue
        d = 0
        for j in range(i, min(len(t), i + 20000)):
            if t[j] == "{": d += 1
            elif t[j] == "}":
                d -= 1
                if d == 0: out.append(t[i:j + 1]); break
    return out
def strip_urls(s): return re.sub(r'(https:[^"]{60})[^"]*', r'\1…', s)
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(user_agent=UA, viewport={"width": 412, "height": 915}, is_mobile=True, locale="en-US")
        for c in CODES:
            page = await ctx.new_page(); bodies = []
            async def on_resp(r):
                try:
                    if "graphql" in r.url or "json" in r.headers.get("content-type", ""):
                        t = await r.text()
                        if c in t: bodies.append(t)
                except Exception: pass
            page.on("response", on_resp)
            await page.goto(f"https://www.instagram.com/p/{c}/", wait_until="domcontentloaded", timeout=40000); await page.wait_for_timeout(4500)
            t = (await page.content()) + "".join(bodies)
            t = t.replace("\\/", "/").replace('\\"', '"')
            def first(k):
                m = re.search('"' + k + r'":("[^"]*"|[^,}]+)', t); return m.group(1)[:60] if m else None
            print(f"\n=== /p/{c}: __typename={first('__typename')} product_type={first('product_type')} media_type={first('media_type')} is_video={first('is_video')} has_audio={first('has_audio')} carousel={'carousel_media' in t or 'edge_sidecar_to_children' in t}")
            for o in objs(t, "music_info")[:1]: print("  music_info:", strip_urls(o)[:1800])
            for o in objs(t, "music_metadata")[:1]: print("  music_metadata:", strip_urls(o)[:900])
            au = re.findall(r'"(?:progressive_download_url|audio_url|dash_manifest|fast_start_progressive_download_url)":"', t)
            print("  audio url keys:", au[:5], " video_versions:", t.count('"video_versions"'), " video_url:", t.count('"video_url"'))
            await page.close()
            r = subprocess.run(["yt-dlp", "-J", "--ignore-no-formats-error", "--no-warnings", f"https://www.instagram.com/p/{c}/"], capture_output=True, text=True, timeout=120)
            if r.returncode == 0:
                j = json.loads(r.stdout); ents = j.get("entries") or [j]
                print("  yt-dlp:", j.get("_type", "video"), "entries", len(ents), [(e.get("vcodec"), e.get("acodec"), e.get("duration"), len(e.get("formats") or [])) for e in ents][:4])
                for e in ents[:1]:
                    print("    formats:", [(f.get("format_id"), f.get("vcodec"), f.get("acodec"), f.get("ext")) for f in (e.get("formats") or [])][:8])
            else: print("  yt-dlp ERR", r.stderr.strip()[-200:])
        await b.close()
asyncio.run(main())
