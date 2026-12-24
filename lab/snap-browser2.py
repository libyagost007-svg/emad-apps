#!/usr/bin/env python3
"""سناب شات في كروم حقيقي (نفس محرك WebView)، حسابات علامات تجارية عامة بس، بلا دخول:
1) قصص الصور: نلقوا لقطة صورة، ونشوفوا كيف تبان (img كبيرة) ورابطها يتحمل بلا كروم
2) التنقل بين لقطات القصة (للاختيار): ضغطة يمين، رقم اللقطة في الرابط يتغير، وملف كل وحدة
3) الروابط المختصرة t.snapchat.com و snapchat.com/t/ : شن تعمل
4) سبوتلايت في المتصفح"""
import re, asyncio, urllib.request
from playwright.async_api import async_playwright
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
USERS = ["nba", "nfl", "nasa", "mtv", "bbcnews", "dailymail", "ladbible", "hypebeast", "nickelodeon", "foodnetwork", "tastemade", "vogue",
         "buzzfeed", "people", "eonline", "cosmopolitan", "nbcnews", "skynews", "espn", "complex", "sportscenter", "bleacherreport", "snapchat", "team"]
JS = """() => { const v = document.querySelector('video'); const imgs = Array.from(document.images).filter(i => i.naturalWidth >= 480 && i.getBoundingClientRect().height > 400)
  .map(i => (i.naturalWidth + 'x' + i.naturalHeight + ' ' + (i.currentSrc || i.src)));
  return {url: location.href, video: v ? (v.currentSrc || v.src || '') : '', imgs: imgs.slice(0, 2)} }"""
def plain(u):
    try:
        r = urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": UA, "Referer": "https://www.snapchat.com/"}), timeout=30); b = r.read()
        return f"http={r.status} {r.headers.get('content-type')} {len(b)}B"
    except Exception as e: return f"ERR {e}"
def sid(u):
    m = re.search(r"/@[^/?#]+/([A-Za-z0-9_-]{20,})", u); return m.group(1) if m else None
async def story(ctx, user, steps=6):
    page = await ctx.new_page()
    try: r = await page.goto(f"https://www.snapchat.com/@{user}", wait_until="domcontentloaded", timeout=45000)
    except Exception as e: print(f"@{user}: {e}"); await page.close(); return
    await page.wait_for_timeout(5000)
    if not sid(page.url):
        el = await page.query_selector('[data-testid*="story"]')
        if el:
            try: await el.click(timeout=3000); await page.wait_for_timeout(4000)
            except Exception: pass
    if not sid(page.url): print(f"@{user}: http={r.status if r else None} no live story"); await page.close(); return
    seen = []; kinds = {"video": 0, "image": 0}
    for k in range(steps):
        st = await page.evaluate(JS); s = sid(st["url"])
        if s in [x[0] for x in seen]: break
        kind = "video" if st["video"] else ("image" if st["imgs"] else "?")
        kinds[kind] = kinds.get(kind, 0) + 1
        src = st["video"] or (st["imgs"][0].split(" ", 1)[1] if st["imgs"] else "")
        seen.append((s, kind, src))
        print(f"@{user} snap {k+1}: id=..{s[-10:] if s else None} {kind} {st['imgs'][0].split(' ')[0] if kind=='image' else ''} {src[:70]}")
        if kind == "image" and kinds["image"] <= 2: print(f"    plain image download: {plain(src)}")
        # الضغط في يمين الشاشة يمشي للقطة الجاية
        await page.mouse.click(380, 450); await page.wait_for_timeout(3500)
    print(f"@{user}: snaps seen={len(seen)} video={kinds['video']} image={kinds['image']} unknown={kinds.get('?',0)}")
    await page.close(); return kinds
async def visit(ctx, url):
    page = await ctx.new_page()
    try: r = await page.goto(url, wait_until="domcontentloaded", timeout=45000); st = r.status if r else None
    except Exception as e: st = f"ERR {str(e)[:80]}"
    await page.wait_for_timeout(5000); s = await page.evaluate(JS)
    print(f"VISIT {url[:70]} -> http={st} final={s['url'][:100]} video={'yes' if s['video'] else 'no'} imgs={len(s['imgs'])}")
    if s["video"]: print(f"    plain video download: {plain(s['video'])}")
    await page.close()
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(user_agent=UA, viewport={"width": 412, "height": 915}, is_mobile=True, has_touch=True, locale="en-US")
        img_found = 0
        for u in USERS:
            k = await story(ctx, u)
            if k and k.get("image"): img_found += 1
            if img_found >= 2: break
        for url in ["https://t.snapchat.com/abcdEFGH", "https://www.snapchat.com/t/abcdEFGH", "https://snapchat.com/add/nba"]:
            await visit(ctx, url)
        page = await ctx.new_page(); await page.goto("https://www.snapchat.com/spotlight", wait_until="domcontentloaded"); await page.wait_for_timeout(4000)
        html = await page.content(); ids = list(dict.fromkeys(re.findall(r'/spotlight/([A-Za-z0-9_-]{30,})', html)))[:2]; await page.close()
        print("spotlight ids:", len(ids))
        for i in ids: await visit(ctx, "https://www.snapchat.com/spotlight/" + i)
        await b.close()
asyncio.run(main())
