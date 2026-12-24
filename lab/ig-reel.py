#!/usr/bin/env python3
"""ريل إنستغرام بلا دخول (جالب 1.6): المحرك (yt-dlp) مقابل صفحة المنشور في متصفح كروم نظيف (بلا أي كوكيز).
هل الصفحة تشغّل الفيديو لزائر؟ ومن وين يجي ملفه (video_versions في بيانات الصفحة، أو طلبات الشبكة)؟ وهل الملف فيه صوت؟
المنشورات عامة بس، ومنشور المستخدم يجي من مدخل مخفي في السجل (ما ينكتبش في المستودع)."""
import re, os, sys, time, json, asyncio, subprocess, urllib.request
from playwright.async_api import async_playwright
UA = "Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
CODES = [("public", c) for c in ["Chunk8-jurw", "C2xiOlzr1Na", "CugQtV7LZXj", "DXMl0MNDFks", "DYmvmjzkSUL", "Ck2yDEfr-ee"]]
CODES = [] if os.environ.get("EXTRA") else CODES
CODES = [("his", c.strip()) for c in os.environ.get("EXTRA", "").split(",") if c.strip()] + CODES
def tag(kind, c): return "HIS" if kind == "his" else c
def ytdlp(url):
    t = time.time(); p = subprocess.run(["yt-dlp", "-J", "--no-cache-dir", url], capture_output=True, text=True, timeout=120)
    ok = p.stdout.strip().startswith("{"); err = "" if ok else (p.stderr.strip().splitlines() or ["?"])[-1]
    return f"yt-dlp {time.time()-t:.1f}s ok={ok} {err[:160]}"
def probe(u):
    try:
        r = urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": UA, "Range": "bytes=0-65535"}), timeout=30); b = r.read()
        return f"http={r.status} {r.headers.get('content-type')} range={r.headers.get('content-range')} mp4a={b.find(b'mp4a')>=0} avc1={b.find(b'avc1')>=0}"
    except Exception as e: return f"ERR {e}"
def vv(text):
    t = text.replace("\\/", "/").replace("\\u0026", "&")
    m = re.search(r'"video_versions"\s*:\s*\[\s*\{[^\]]*?"url"\s*:\s*"([^"]+)"', t)
    return m.group(1) if m else None
async def page(b, url, block):
    ctx = await b.new_context(user_agent=UA, is_mobile=True, viewport={"width": 412, "height": 915}, locale="ar")
    if block:
        async def rt(route):
            if route.request.resource_type in ("image", "font", "media", "stylesheet"): await route.abort()
            else: await route.continue_()
        await ctx.route("**/*", rt)
    p = await ctx.new_page(); mp4 = []; jsonvv = []; n = {"bytes": 0, "req": 0}
    async def onresp(r):
        n["req"] += 1
        try:
            u = r.url
            if ".mp4" in u: mp4.append(u)
            ct = r.headers.get("content-type", "")
            if "json" in ct or "javascript" in ct or "/graphql" in u or "/api/" in u:
                body = await r.text(); n["bytes"] += len(body)
                v = vv(body)
                if v: jsonvv.append((u.split("?")[0][-40:], v))
        except Exception: pass
    p.on("response", lambda r: asyncio.ensure_future(onresp(r)))
    t0 = time.time()
    try: r = await p.goto(url, wait_until="domcontentloaded", timeout=45000); st = r.status if r else None; html = await r.text() if r else ""
    except Exception as e: print(f"   page ERR {str(e)[:100]}"); await ctx.close(); return
    tdcl = time.time() - t0
    hv = vv(html); src = ""; t_src = None
    for k in range(40):
        src = await p.evaluate("() => { const v = document.querySelector('video'); return v ? (v.currentSrc || v.src || '') : '' }")
        if src or hv or jsonvv: t_src = time.time() - t0; break
        await p.wait_for_timeout(500)
    if not (src or hv or jsonvv):
        await p.wait_for_timeout(8000)
        txt = (await p.evaluate("() => document.body ? document.body.innerText : ''")).lower()
        keys = ["log in", "sign up", "تسجيل الدخول", "age", "18", "21", "restricted", "isn't available", "not available", "غير متاح", "sensitive", "قيود", "العمر", "continue as", "see this video", "watch this reel"]
        print("   visible phrases:", [k for k in keys if k in txt], "text_len=", len(txt))
        src = await p.evaluate("() => { const v = document.querySelector('video'); return v ? (v.currentSrc || v.src || 'novideo-src') : 'no-video-el' }")
        print("   after 8s more:", src[:30])
    login = await p.evaluate("() => !!document.querySelector('input[name=username]') || /accounts\\/login/.test(location.href)")
    print(f"   page block={block} http={st} final={'login' if 'login' in p.url else 'post'} dcl={tdcl:.1f}s found={t_src and round(t_src,1)} html_vv={bool(hv)} json_vv={len(jsonvv)} "
          f"video_src={src[:40]!r} mp4_reqs={len(mp4)} login_wall={login} reqs={n['req']} html={len(html)//1024}KB")
    u = hv or (jsonvv[0][1] if jsonvv else None) or (mp4[0] if mp4 else None)
    if u:
        clean = re.sub(r"&?bytestart=\d+&byteend=\d+", "", u)
        print(f"   file: {probe(clean)}  src={'html' if hv else ('json '+jsonvv[0][0] if jsonvv else 'mp4req')}")
    await ctx.close()
async def main():
    for line in os.environ.get("EXTRA", "").split(","):
        if line.strip(): print(f"::add-mask::{line.strip()}")
    async with async_playwright() as pw:
        b = await pw.chromium.launch()
        for kind, c in CODES:
            url = f"https://www.instagram.com/reel/{c}/"
            print(f"{tag(kind, c)}: {ytdlp(url)}")
            await page(b, url, False)
            await page(b, url, True)
        await b.close()
asyncio.run(main())
