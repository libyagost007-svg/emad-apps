#!/usr/bin/env python3
"""منشورات صور إنستغرام عليها موسيقى، في كروم حقيقي بلا دخول (حسابات علامات تجارية عامة):
1) نلقوا منشورات /p/ من صفحات حسابات موسيقية
2) في صفحة المنشور: فيه رابط صوت (/reels/audio/)؟
3) ردود الصفحة (JSON) فيها رابط الموسيقى؟ وبداية المقطع وطوله؟
4) الرابط يتحمل بلا دخول؟ ونوعه وطوله (ffprobe)"""
import asyncio, json, re, subprocess, urllib.request
from playwright.async_api import async_playwright
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
ACCOUNTS = ["spotify", "applemusic", "billboard", "rollingstone", "atlanticrecords", "republicrecords", "interscope", "columbiarecords", "capitolrecords", "defjam", "warnerrecords", "pitchfork"]
KEYS = ["music_metadata", "music_info", "music_asset_info", "progressive_download_url", "audio_asset_start_time_in_ms", "overlap_duration_in_ms",
        "clips_music_attribution_info", "audio_asset_id", "dash_manifest", "original_sound_info", "music_canonical_id", "should_mute_audio", "is_muted"]
def ffprobe(u):
    try:
        b = urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": UA, "Referer": "https://www.instagram.com/"}), timeout=30).read()
        open("/tmp/a.bin", "wb").write(b)
        r = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration,format_name:stream=codec_type,codec_name", "-of", "compact", "/tmp/a.bin"], capture_output=True, text=True)
        return f"{len(b)}B {r.stdout.strip().replace(chr(10), ' | ')[:200]}"
    except Exception as e: return f"ERR {e}"
def find_keys(t):
    out = {}
    for k in KEYS:
        i = t.find('"' + k + '"')
        if i >= 0: out[k] = t[max(0, i - 220):i + 420].replace("\\/", "/")
    return out
async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        ctx = await b.new_context(user_agent=UA, viewport={"width": 412, "height": 915}, is_mobile=True, has_touch=True, locale="en-US")
        # صفحات الحسابات بلا دخول ما تبينش المنشورات، فنجمعوا منشورات مدموجة في مقالات مواقع أخبار عامة
        codes = [("known", c) for c in ["DP861NijuwE", "Cuf4s0MNqNr", "DWZitMjgHp1", "DbtErSrlB2J", "DbTB7BCDhX2"]]
        SITES = ["https://hypebeast.com/music", "https://www.billboard.com/c/music/", "https://www.rollingstone.com/music/music-news/",
                 "https://www.vogue.com/fashion", "https://www.complex.com/music", "https://www.eonline.com/news", "https://people.com/celebrity/", "https://www.elle.com/culture/celebrities/", "https://www.harpersbazaar.com/celebrity/", "https://www.instyle.com/celebrity", "https://www.cosmopolitan.com/entertainment/celebs/", "https://www.teenvogue.com/culture", "https://www.nme.com/news/music", "https://www.thefader.com/news"]
        arts = []
        for site in SITES:
            page = await ctx.new_page()
            try:
                await page.goto(site, wait_until="domcontentloaded", timeout=40000); await page.wait_for_timeout(2500)
                host = re.match(r"https://[^/]+", site).group(0)
                links = await page.evaluate("Array.from(document.querySelectorAll('a[href]')).map(a=>a.href)")
                links = [l for l in dict.fromkeys(links) if l.startswith(host) and l.count("/") >= 4 and len(l) > len(host) + 25][:20]
                arts += links; print(f"{site}: {len(links)} articles")
            except Exception as e: print(f"{site}: {str(e)[:80]}")
            await page.close()
        for u in arts[:160]:
            page = await ctx.new_page()
            try:
                await page.goto(u, wait_until="domcontentloaded", timeout=30000); await page.wait_for_timeout(1500)
                found = list(dict.fromkeys(re.findall(r'instagram\.com/(?:[A-Za-z0-9_.]+/)?p/([A-Za-z0-9_-]{9,})', await page.content())))
                codes += [(u.split("/")[2], c) for c in found if (u, c) not in codes]
            except Exception: pass
            await page.close()
            if len(codes) >= 150: break
        codes = list(dict.fromkeys(codes)); print(f"posts collected: {len(codes)}")
        withmusic = 0
        for a, c in codes:
            page = await ctx.new_page(); bodies = []
            async def on_resp(r):
                try:
                    if "json" in r.headers.get("content-type", "") or "graphql" in r.url:
                        t = await r.text()
                        if c in t or "music" in t: bodies.append((r.url, t))
                except Exception: pass
            page.on("response", on_resp)
            try: await page.goto(f"https://www.instagram.com/p/{c}/", wait_until="domcontentloaded", timeout=40000); await page.wait_for_timeout(4500)
            except Exception as e: print(f"  {c}: {e}"); await page.close(); continue
            html = await page.content()
            audio_link = re.search(r'/reels/audio/(\d+)', html)
            allt = html + "".join(t for _, t in bodies)
            ks = find_keys(allt)
            mi = re.search(r'"music_info":\{', allt) or re.search(r'"music_metadata":\{', allt) or re.search(r'"clips_music_attribution_info":\{', allt)
            if a == "known" and not mi: print(f"  {c}: keys={list(ks.keys())} music_info-sample={ks.get('music_info', '')[:300]}")
            if audio_link or mi:
                withmusic += 1
                print(f"\n=== @{a} /p/{c}: audio-link={audio_link.group(1) if audio_link else None} json-bodies={len(bodies)}")
                for k, v in ks.items(): print(f"    {k}: {v[:240]}")
                urls = list(dict.fromkeys(u.replace("\\u0026", "&") for u in re.findall(r'"progressive_download_url":"(https:[^"]+)"', allt.replace("\\/", "/"))))[:2]
                for u in urls: print(f"    download {u[:90]}... -> {ffprobe(u)}")
                if withmusic >= 5: await page.close(); break
            await page.close()
        print(f"\nposts checked={len(codes)} with music={withmusic}")
        await b.close()
asyncio.run(main())
