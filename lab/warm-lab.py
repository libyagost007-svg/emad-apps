#!/usr/bin/env python3
"""المحرك الدافي (جالب 1.6): نفس الأوامر في عملية جديدة كل مرة، ومقابلها في عملية واحدة دافية. ليش إنستغرام وفيسبوك يفشلوا في الدافية؟"""
import subprocess, json, time, sys
YT = sys.argv[1]
URLS = ["https://www.instagram.com/p/DP861NijuwE/", "https://www.instagram.com/reel/Chunk8-jurw/", "https://www.facebook.com/facebook/videos/10153231379946729/",
        "https://www.tiktok.com/@scout2015/video/6718335390845095173"]
def args(u):
    a = ["-J", "--flat-playlist", "--no-mtime", "--socket-timeout", "20", "--retries", "10", "--fragment-retries", "10", "--no-cache-dir"]
    if "instagram" in u: a.append("--ignore-no-formats-error")
    return a + [u]
p = subprocess.Popen([sys.executable, "-u", "lab/warm_server.py", YT], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
print("warm:", p.stdout.readline().strip())
for u in URLS:
    t = time.time(); c = subprocess.run([sys.executable, YT, *args(u)], capture_output=True, text=True)
    print(f"COLD {time.time()-t:.1f}s code={c.returncode} json={c.stdout.strip().startswith('{')} err={c.stderr.strip()[-300:]!r}")
    t = time.time(); p.stdin.write(json.dumps(args(u)) + "\n"); p.stdin.flush(); r = json.loads(p.stdout.readline())
    print(f"WARM {time.time()-t:.1f}s code={r['code']} json={r['out'].strip().startswith('{')} err={r['err'].strip()[-600:]!r}\n")
