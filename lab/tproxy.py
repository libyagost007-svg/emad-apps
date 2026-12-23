#!/usr/bin/env python3
"""وكيل HTTP بطيء للهاتف الافتراضي: كل اللي ينزل للهاتف يمر بسرعة محددة (ك.ب في الثانية) زي نت المستخدم البطيء.
tproxy.py <KB/s> [port]"""
import asyncio, sys, time
RATE = float(sys.argv[1]) * 1024; PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8899
tokens, last = 0.0, time.monotonic(); lock = None; total = 0
async def take(n):
    global tokens, last, total
    async with lock:
        while True:
            now = time.monotonic(); tokens = min(RATE, tokens + (now - last) * RATE); last = now
            if tokens >= n: tokens -= n; total += n; return
            await asyncio.sleep((n - tokens) / RATE)
async def pipe(r, w, slow):
    try:
        while True:
            d = await r.read(4096)
            if not d: break
            if slow: await take(len(d))
            w.write(d); await w.drain()
    except Exception: pass
    finally:
        try: w.close()
        except Exception: pass
async def handle(cr, cw):
    try:
        head = await cr.readuntil(b"\r\n\r\n")
        line = head.split(b"\r\n")[0].decode(errors="replace"); method, target = line.split(" ")[:2]
        if method == "CONNECT":
            host, port = target.rsplit(":", 1); sr, sw = await asyncio.open_connection(host, int(port))
            cw.write(b"HTTP/1.1 200 Connection established\r\n\r\n"); await cw.drain()
        else:
            from urllib.parse import urlsplit
            u = urlsplit(target); sr, sw = await asyncio.open_connection(u.hostname, u.port or 80)
            path = (u.path or "/") + ("?" + u.query if u.query else "")
            sw.write(head.replace(target.encode(), path.encode(), 1)); await sw.drain()
        await asyncio.gather(pipe(cr, sw, False), pipe(sr, cw, True))
    except Exception:
        try: cw.close()
        except Exception: pass
async def stats():
    while True:
        await asyncio.sleep(10); print(f"proxy: {total // 1024} KB sent to the phone", flush=True)
async def main():
    global lock; lock = asyncio.Lock()
    s = await asyncio.start_server(handle, "0.0.0.0", PORT); print(f"slow proxy on {PORT} at {RATE / 1024:.0f} KB/s", flush=True)
    asyncio.create_task(stats())
    async with s: await s.serve_forever()
asyncio.run(main())
