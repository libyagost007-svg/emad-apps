#!/usr/bin/env python3
"""سناب شات في متصفح كروم حقيقي (نفس محرك WebView في الجوال)، حسابات علامات تجارية عامة بس، بلا دخول:
نفتحوا صفحة الحساب ونسجلوا: طلبات البيانات (JSON) اللي فيها القصة، وروابط الفيديو/الصور من sc-cdn، و<video> في الصفحة.
وبعدها نجربوا شكل رابط المشاركة /add/<user>/<snapId> بلقطة حقيقية."""
import json, re, sys, asyncio
from playwright.async_api import async_playwright
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
USERS = ["nba", "nasa", "mtv", "nfl", "espn", "bleacherreport", "complex"]
def ids_in(o, out):
    if isinstance(o, dict):
        for k, v in o.items():
            if k in ("snapId", "storyId") and isinstance(v, (str, dict)): out.append(v.get("value") if isinstance(v, dict) else v)
            ids_in(v, out)
    elif isinstance(o, list):
        for v in o: ids_in(v, out)
async def visit(ctx, url, tag):
    page = await ctx.new_page(); media, apis = [], []
    async def on_resp(r):
        ct = r.headers.get("content-type", ""); u = r.url
        if ("video" in ct or "image" in ct) and "sc-cdn" in u: media.append((ct, u, r.headers.get("content-length")))
        elif "json" in ct and "snapchat" in u:
            try:
                t = await r.text()
                if "snap" in t.lower(): apis.append((u, len(t), t[:20000]))
            except Exception: pass
    page.on("response", on_resp)
    try: resp = await page.goto(url, wait_until="domcontentloaded", timeout=45000); st = resp.status if resp else None
    except Exception as e: st = f"ERR {e}"
    await page.wait_for_timeout(6000)
    # نضغطوا على القصة لو فيه زر (الحلقة حول الصورة)
    for sel in ['[data-testid*="story"]', 'button:has-text("Watch")', 'a[href*="/add/"]', 'img[alt*="story" i]']:
        try:
            el = await page.query_selector(sel)
            if el: await el.click(timeout=3000); await page.wait_for_timeout(5000); print(f"  [{tag}] clicked {sel}"); break
        except Exception: pass
    vids = await page.evaluate("Array.from(document.querySelectorAll('video')).map(v=>(v.currentSrc||v.src||'').slice(0,160))")
    final = page.url; title = await page.title()
    print(f"\n=== [{tag}] {url} -> http={st} final={final} title={title[:60]}")
    print(f"  <video>: {vids[:4]}")
    vm = [m for m in media if "video" in m[0]]; im = [m for m in media if "image" in m[0]]
    print(f"  media from sc-cdn: video={len(vm)} image={len(im)}")
    for ct, u, ln in vm[:4]: print(f"    VIDEO {ct} len={ln} {u[:150]}")
    for u, n, t in apis[:6]:
        print(f"  API {u[:150]} bytes={n}")
        try:
            j = json.loads(t); found = []; ids_in(j, found); print(f"    ids: {[x for x in found if x][:6]}")
        except Exception: print(f"    head: {t[:200]}")
    html = await page.content()
    sids = sorted(set(re.findall(r'"snapId":\{"value":"([A-Za-z0-9_-]{10,})"', html)))[:5]
    m = re.search(r"/@[^/]+/([A-Za-z0-9_-]{20,})", page.url)
    if m: sids = [m.group(1)] + sids
    imgs = await page.evaluate("Array.from(document.images).filter(i=>i.naturalWidth>=500&&i.getBoundingClientRect().height>300).map(i=>i.naturalWidth+'x'+i.naturalHeight+' '+(i.currentSrc||i.src).slice(0,120))")
    print(f"  big images on screen: {imgs[:3]}")
    print(f"  snapIds in DOM/RSC: {sids}")
    await page.close(); return sids, vm, final
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(user_agent=UA, viewport={"width": 412, "height": 915}, is_mobile=True, has_touch=True, locale="en-US")
        found = []
        for u in USERS:
            sids, vm, final = await visit(ctx, f"https://www.snapchat.com/@{u}", u)
            if sids: found.append((u, sids[0], vm[0][1] if vm else None))
        import urllib.request
        for u, sid, vurl in found[:3]:
            # شكل رابط المشاركة من التطبيق: /add/<user>/<snapId>?share_id=...
            s2, vm2, fin2 = await visit(ctx, f"https://www.snapchat.com/add/{u}/{sid}?share_id=AAAA&locale=en-US", f"share-add {u}")
            print(f"  same snap after share link: {sid in fin2}")
            if vurl:
                # الفيديو من sc-cdn بعميل HTTP عادي (زي جالب، بلا بصمة كروم)
                try:
                    r = urllib.request.urlopen(urllib.request.Request(vurl, headers={"User-Agent": UA, "Referer": "https://www.snapchat.com/"}), timeout=30); b3 = r.read()
                    print(f"  PLAIN DOWNLOAD {u}: http={r.status} type={r.headers.get('content-type')} bytes={len(b3)} head={b3[4:12]!r}")
                except Exception as e: print(f"  PLAIN DOWNLOAD {u}: {e}")
        # لقطة ما عادش موجودة (رقم غلط): شن تقول الصفحة
        await visit(ctx, "https://www.snapchat.com/add/nba/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA?share_id=AAAA", "expired-id")
        await visit(ctx, "https://www.snapchat.com/add/this-user-should-not-exist-xq81", "no-user")
        await b.close()
asyncio.run(main())
