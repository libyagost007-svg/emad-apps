#!/usr/bin/env python3
"""سناب شات في متصفح كروم حقيقي (نفس محرك WebView في الجوال)، حسابات علامات تجارية عامة بس، بلا دخول:
نفتحوا صفحة الحساب ونسجلوا: طلبات البيانات (JSON) اللي فيها القصة، وروابط الفيديو/الصور من sc-cdn، و<video> في الصفحة.
وبعدها نجربوا شكل رابط المشاركة /add/<user>/<snapId> بلقطة حقيقية."""
import json, re, sys, asyncio
from playwright.async_api import async_playwright
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
USERS = ["nba", "espn", "cnn", "complex", "mtv", "nasa"]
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
    print(f"  snapIds in DOM/RSC: {sids}")
    await page.close(); return sids, vm, final
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(user_agent=UA, viewport={"width": 412, "height": 915}, is_mobile=True, has_touch=True, locale="en-US")
        first = None
        for u in USERS:
            sids, vm, final = await visit(ctx, f"https://www.snapchat.com/@{u}", u)
            if sids and not first: first = (u, sids[0])
        if first:
            u, sid = first
            for url in [f"https://www.snapchat.com/add/{u}/{sid}?share_id=AAAA&locale=en-US", f"https://www.snapchat.com/@{u}/{sid}"]:
                await visit(ctx, url, "share-form")
        await b.close()
asyncio.run(main())
