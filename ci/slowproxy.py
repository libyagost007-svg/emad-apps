#!/usr/bin/env python3
"""A weak mobile network for the emulator: an HTTPS (CONNECT) proxy that waits 8 s per connection and then passes about
half a KB a second each way. ci/device.sh points the emulator's system proxy at it for the weak-network test only."""
import asyncio, sys

RATE = 512           # bytes a second, each way
FIRST_WAIT = 8.0     # seconds before a connection starts moving

async def pump(r, w):
    try:
        while True:
            data = await r.read(256)
            if not data:
                break
            w.write(data); await w.drain()
            await asyncio.sleep(len(data) / RATE)
    except Exception:
        pass
    finally:
        try: w.close()
        except Exception: pass

async def handle(cr, cw):
    try:
        head = await cr.readuntil(b"\r\n\r\n")
        line = head.split(b"\r\n")[0].decode()
        method, target, _ = line.split(" ", 2)
        if method != "CONNECT":
            cw.write(b"HTTP/1.1 405 Only CONNECT\r\n\r\n"); await cw.drain(); cw.close(); return
        host, port = target.rsplit(":", 1)
        await asyncio.sleep(FIRST_WAIT)
        sr, sw = await asyncio.open_connection(host, int(port))
        cw.write(b"HTTP/1.1 200 Connection established\r\n\r\n"); await cw.drain()
        print("slow tunnel", target, flush=True)
        await asyncio.gather(pump(cr, sw), pump(sr, cw))
    except Exception as e:
        print("proxy error", e, flush=True)
        try: cw.close()
        except Exception: pass

async def main():
    srv = await asyncio.start_server(handle, "0.0.0.0", int(sys.argv[1]) if len(sys.argv) > 1 else 8899)
    async with srv: await srv.serve_forever()

asyncio.run(main())
