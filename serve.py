# خادم ملفات صغير يدعم طلبات المدى (Range) مثل مواقع الفيديو الحقيقية، للاختبار فقط
# /slow/<ملف> نفس الملف لكن ببطء (باش نلحقوا نقطعوا النت في النص)، و/stats كم بايت انبعث لكل ملف
import http.server, os, re, sys, json, time, threading
SENT = {}; RANGES = {}; LOCK = threading.Lock()
class H(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        if self.path.startswith("/forbidden"):
            self.send_response(403); self.send_header("Content-Length", "0"); self.end_headers(); return
        if self.path.startswith("/stats"):
            d = {}
            with LOCK:
                for k, v in SENT.items(): d["sent:" + k] = v
                for k, v in RANGES.items(): d["ranges:" + k] = " ".join(v)
            for f in os.listdir("."):
                if os.path.isfile(f): d["size:" + f] = os.path.getsize(f)
            b = json.dumps(d).encode(); self.send_response(200); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b); return
        return super().do_GET()
    def translate_path(self, path):
        self._slow = path.startswith("/slow/")
        return super().translate_path(path[5:] if self._slow else path)
    def send_head(self):
        p = self.translate_path(self.path)
        if not os.path.isfile(p): return super().send_head()
        self._name = os.path.basename(p)
        size = os.path.getsize(p); m = re.match(r"bytes=(\d*)-(\d*)", self.headers.get("Range", ""))
        f = open(p, "rb")
        if not m:
            self.send_response(200); s, e = 0, size - 1
        else:
            s = int(m.group(1)) if m.group(1) else size - int(m.group(2)); e = int(m.group(2)) if m.group(1) and m.group(2) else size - 1
            self.send_response(206); self.send_header("Content-Range", f"bytes {s}-{e}/{size}")
        with LOCK: RANGES.setdefault(self._name, []).append(f"{s}-{e}")
        self.send_header("Content-Type", self.guess_type(p)); self.send_header("Accept-Ranges", "bytes"); self.send_header("Content-Length", str(e - s + 1)); self.end_headers()
        f.seek(s); self._left = e - s + 1; return f
    def copyfile(self, src, dst):
        left = getattr(self, "_left", None); slow = getattr(self, "_slow", False); name = getattr(self, "_name", "?")
        while left is None or left > 0:
            n = 16384 if slow else 65536
            b = src.read(n if left is None else min(n, left))
            if not b: break
            try: dst.write(b)
            except Exception: break
            with LOCK: SENT[name] = SENT.get(name, 0) + len(b)
            if left is not None: left -= len(b)
            if slow: time.sleep(16384 / 150000)   # حوالي 150 ك.ب في الثانية
http.server.ThreadingHTTPServer(("", int(sys.argv[1])), H).serve_forever()
