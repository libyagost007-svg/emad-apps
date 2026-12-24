#!/usr/bin/env python3
"""شن اللي يخلي سناب يرد 403 على متصفح التطبيق؟ نفس كروم، ونغيروا حاجة وحدة كل مرة:
ترويسة X-Requested-With باسم التطبيق، علامة «wv» في هوية المتصفح، نسخة كروم قديمة، اسم جهاز المحاكي."""
import asyncio
from playwright.async_api import async_playwright
BASE = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
CASES = {
    "chrome": (BASE, {}),
    "xrw-app-header": (BASE, {"X-Requested-With": "ly.emad.jalib"}),
    "wv-ua": ("Mozilla/5.0 (Linux; Android 14; sdk_gphone64_x86_64 Build/UE1A.230829.036; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/113.0.5672.136 Mobile Safari/537.36", {}),
    "old-chrome-113": ("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/113.0.0.0 Mobile Safari/537.36", {}),
    "emu-model": ("Mozilla/5.0 (Linux; Android 14; sdk_gphone64_x86_64 Build/UE1A.230829.036) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", {}),
    "phone-wv-ua": ("Mozilla/5.0 (Linux; Android 16; SM-S938B Build/BP2A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36", {}),
    "phone-wv-ua+xrw": ("Mozilla/5.0 (Linux; Android 16; SM-S938B Build/BP2A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36", {"X-Requested-With": "ly.emad.jalib"}),
}
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        print("chromium", b.version)
        for name, (ua, hdr) in CASES.items():
            ctx = await b.new_context(user_agent=ua, extra_http_headers=hdr, viewport={"width": 412, "height": 915}, is_mobile=True, has_touch=True)
            page = await ctx.new_page()
            try: r = await page.goto("https://www.snapchat.com/add/nba", wait_until="domcontentloaded", timeout=40000); st = r.status
            except Exception as e: st = f"ERR {str(e)[:60]}"
            await page.wait_for_timeout(2500)
            print(f"{name:18} http={st} final={page.url[:80]}"); await ctx.close()
        await b.close()
asyncio.run(main())
