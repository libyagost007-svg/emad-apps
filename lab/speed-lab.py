#!/usr/bin/env python3
"""سرعة جلب البيانات (جالب 1.6): وين يضيع الوقت قبل ما تبان الخيارات. حسابات عامة بس، بلا دخول.
1) سناب: صفحة الحساب في كروم: متى توصل الصفحة، وهل بيانات القصة (أرقام اللقطات وروابط ملفاتها) موجودة في HTML نفسه
   قبل ما يشتغل أي سكربت، وهل تبقى لو منعنا الصور والفيديو والخطوط والسكربتات (أخف على نت بطيء).
2) إنستغرام: yt-dlp -J لمنشور صورة وريل وكاروسيل: الوقت، وعدد الطلبات وأسماؤها.
3) باقي المواقع: yt-dlp -J، ووقت تشغيل بايثون واستيراد yt_dlp وحده."""
import re, time, json, asyncio, subprocess, sys
from playwright.async_api import async_playwright
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
USERS = ["nba", "nfl", "espn", "bleacherreport", "nickelodeon", "mtv", "complex", "ladbible", "dailymail", "foodnetwork"]

def hunt(html):
    ids = set(re.findall(r'"snapId"\s*:\s*\{?\s*"value"\s*:\s*"([A-Za-z0-9_-]{20,})"', html)) | set(re.findall(r'"snapId"\s*:\s*"([A-Za-z0-9_-]{20,})"', html))
    media = re.findall(r'https://[a-z0-9.-]*sc-cdn\.net/[^"\\\s]{20,}', html.replace('\\u002F', '/').replace('\\/', '/'))
    keys = sorted(set(re.findall(r'"(snap[A-Za-z]*Url[A-Za-z]*|mediaUrl|snapUrls|snapList|storyMediaUrl|mediaPreviewUrl)"', html)))
    return ids, media, keys

async def snap(pw):
    b = await pw.chromium.launch()
    for block in (False, True):
        ctx = await b.new_context(user_agent=UA, viewport={"width": 412, "height": 915}, is_mobile=True)
        if block:
            async def rt(route):
                if route.request.resource_type in ("image", "media", "font", "script", "stylesheet"): await route.abort()
                else: await route.continue_()
            await ctx.route("**/*", rt)
        found = 0
        for u in USERS:
            p = await ctx.new_page(); n = {"b": 0, "r": 0}
            def on(r):
                n["r"] += 1
            p.on("response", on)
            t0 = time.time()
            try: r = await p.goto(f"https://www.snapchat.com/@{u}", wait_until="domcontentloaded", timeout=45000)
            except Exception as e: print(f"snap block={block} @{u}: ERR {str(e)[:80]}"); await p.close(); continue
            dcl = time.time() - t0
            html = await p.content(); ids, media, keys = hunt(html)
            raw = await r.text() if r else ""
            rids, rmedia, rkeys = hunt(raw)
            print(f"snap block={block} @{u}: http={r.status if r else None} dcl={dcl:.2f}s html={len(html)//1024}KB raw={len(raw)//1024}KB "
                  f"raw-ids={len(rids)} raw-media={len(rmedia)} raw-keys={rkeys[:8]} reqs={n['r']}")
            if rmedia: print(f"    sample media: {rmedia[0][:90]}"); found += 1
            if rids and u == USERS[0]:
                i = raw.find(list(rids)[0]); print("    ctx:", raw[max(0, i-300):i+400].replace("\n", " ")[:700])
            await p.close()
        print(f"snap block={block}: story data in raw HTML for {found}/{len(USERS)}")
        await ctx.close()
    await b.close()

def ytdlp(url, extra=()):
    t0 = time.time()
    p = subprocess.run(["yt-dlp", "-J", "--flat-playlist", "-v", "--no-cache-dir", *extra, url], capture_output=True, text=True, timeout=180)
    dt = time.time() - t0
    steps = [l.split("] ", 1)[-1][:90] for l in p.stderr.splitlines() if "Downloading" in l or "Extracting" in l]
    ok = p.stdout.strip().startswith("{")
    j = json.loads(p.stdout) if ok else {}
    nf = len(j.get("formats") or []); ne = len(j.get("entries") or [])
    err = "" if ok else (p.stderr.strip().splitlines() or ["?"])[-1][:160]
    print(f"yt-dlp {dt:.2f}s ok={ok} formats={nf} entries={ne} {url}\n    steps: {steps}\n    {err}")

async def main():
    t0 = time.time(); subprocess.run([sys.executable, "-c", "import yt_dlp"]); print(f"python+import yt_dlp: {time.time()-t0:.2f}s")
    t0 = time.time(); subprocess.run(["yt-dlp", "--version"]); print(f"yt-dlp --version: {time.time()-t0:.2f}s")
    for u in ["https://www.instagram.com/p/DP861NijuwE/", "https://www.instagram.com/p/Cuf4s0MNqNr/", "https://www.instagram.com/reel/Chunk8-jurw/"]:
        ytdlp(u, ["--ignore-no-formats-error"])
    for u in ["https://www.tiktok.com/@scout2015/video/6718335390845095173", "https://www.youtube.com/watch?v=jNQXAC9IVRw",
              "https://www.facebook.com/facebook/videos/10153231379946729/", "https://x.com/NASA/status/1810386226446029107"]:
        ytdlp(u, ["--no-playlist"])
    async with async_playwright() as pw: await snap(pw)
asyncio.run(main())
