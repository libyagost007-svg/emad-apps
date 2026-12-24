#!/usr/bin/env python3
"""سناب: شكل بيانات القصة في HTML صفحة الحساب (من غير ما يشتغل أي سكربت)، وصفحة رابط المشاركة /add/الحساب/الرقم.
حسابات علامات تجارية عامة بس."""
import re, json, asyncio
from playwright.async_api import async_playwright
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
def norm(h): return h.replace('\\u002F', '/').replace('\\/', '/').replace('\\"', '"')
async def raw(ctx, url):
    p = await ctx.new_page()
    async def rt(route):
        if route.request.resource_type != "document": await route.abort()
        else: await route.continue_()
    await p.route("**/*", rt)
    r = await p.goto(url, wait_until="domcontentloaded", timeout=45000); t = await r.text(); st = r.status; fin = p.url
    await p.close(); return st, norm(t), fin
async def main():
    async with async_playwright() as pw:
        b = await pw.chromium.launch(); ctx = await b.new_context(user_agent=UA, is_mobile=True, viewport={"width": 412, "height": 915})
        for u in ["nba", "nfl", "mtv", "bleacherreport"]:
            st, h, fin = await raw(ctx, f"https://www.snapchat.com/@{u}")
            keys = {}
            for k in re.findall(r'"([A-Za-z]{4,30})"\s*:', h): keys[k] = keys.get(k, 0) + 1
            print(f"@{u} http={st} len={len(h)} top keys:", sorted(keys.items(), key=lambda x: -x[1])[:60])
            for pat in ["startIndex", "endedPolicy", "dateMs", "stories", "snapUrls", "snapMediaType", "mediaPreviewUrl", "snapIndex"]:
                i = h.find('"' + pat + '"')
                if i >= 0: print(f"  [{pat}] ...{h[max(0,i-1500):i+1500]}...")
            ids = [x for x in re.findall(r'"snapId"\s*:\s*\{\s*"value"\s*:\s*"([^"]+)"', h) + re.findall(r'"id"\s*:\s*"([A-Za-z0-9_-]{30,})"', h) if not x.startswith("$")]
            print(f"  ids={len(ids)} sample={ids[:3]}")
            if ids and u == "nba":
                for sid in (ids[0], ids[-1]):
                    st2, h2, fin2 = await raw(ctx, f"https://www.snapchat.com/add/{u}/{sid}")
                    j = h2.find(sid); print(f"  share {sid[:12]}.. http={st2} final={fin2[:90]} len={len(h2)} id-found={j>=0} ctx={h2[max(0,j-300):j+600] if j>=0 else ''}")
        await b.close()
asyncio.run(main())
