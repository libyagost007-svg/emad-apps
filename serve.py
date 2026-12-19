# خادم ملفات صغير يدعم طلبات المدى (Range) مثل مواقع الفيديو الحقيقية، للاختبار فقط
import http.server, os, re, sys
class H(http.server.SimpleHTTPRequestHandler):
    def send_head(self):
        p = self.translate_path(self.path)
        if not os.path.isfile(p): return super().send_head()
        size = os.path.getsize(p); m = re.match(r"bytes=(\d*)-(\d*)", self.headers.get("Range", ""))
        f = open(p, "rb")
        if not m:
            self.send_response(200); s, e = 0, size - 1
        else:
            s = int(m.group(1)) if m.group(1) else size - int(m.group(2)); e = int(m.group(2)) if m.group(1) and m.group(2) else size - 1
            self.send_response(206); self.send_header("Content-Range", f"bytes {s}-{e}/{size}")
        self.send_header("Content-Type", self.guess_type(p)); self.send_header("Accept-Ranges", "bytes"); self.send_header("Content-Length", str(e - s + 1)); self.end_headers()
        f.seek(s); self._left = e - s + 1; return f
    def copyfile(self, src, dst):
        left = getattr(self, "_left", None)
        while left is None or left > 0:
            b = src.read(65536 if left is None else min(65536, left))
            if not b: break
            dst.write(b)
            if left is not None: left -= len(b)
http.server.ThreadingHTTPServer(("", int(sys.argv[1])), H).serve_forever()
