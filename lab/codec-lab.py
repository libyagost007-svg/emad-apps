#!/usr/bin/env python3
"""جالب 1.7: شن الصيغة اللي ينزلها جالب لكل موقع (نفس اختيار الصيغة في Engine.request)، وهل تيك توك يقدر يفكها.
روابط عامة بس. لكل رابط: الصيغ المتاحة (ترميز الفيديو والصوت)، اللي يختاره جالب 1.6، وفحص الملف الناتج بـ ffprobe."""
import subprocess, json, sys, os, glob
SEL16 = "bv*[ext=mp4]+ba[ext=m4a]/bv*+ba/b"
SEL17 = ("bv*[vcodec^=avc1][ext=mp4]+ba[acodec^=mp4a]/bv*[vcodec^=avc1]+ba[acodec^=mp4a]/b[vcodec^=avc1][acodec^=mp4a]/"
         "bv*[vcodec^=avc]+ba/b[vcodec^=avc]/bv*[ext=mp4]+ba[ext=m4a]/bv*+ba/b")
URLS = ["https://www.instagram.com/reel/Chunk8-jurw/", "https://www.instagram.com/p/C2xiOlzr1Na/", "https://www.instagram.com/p/CugQtV7LZXj/",
        "https://www.instagram.com/p/DXMl0MNDFks/", "https://www.instagram.com/p/DYmvmjzkSUL/", "https://www.instagram.com/p/Ck2yDEfr-ee/",
        "https://www.tiktok.com/@scout2015/video/6718335390845095173", "https://www.facebook.com/facebook/videos/10153231379946729/",
        "https://www.youtube.com/watch?v=jNQXAC9IVRw"]
def probe(f):
    p = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=codec_type,codec_name,profile,pix_fmt,width,height,color_transfer,bits_per_raw_sample:format=format_name",
                        "-of", "json", f], capture_output=True, text=True)
    j = json.loads(p.stdout or "{}")
    return " | ".join(f"{s.get('codec_type')}:{s.get('codec_name')}/{s.get('profile','')}/{s.get('pix_fmt','')}/{s.get('width','')}x{s.get('height','')}/{s.get('color_transfer','')}" for s in j.get("streams", [])) + f" [{j.get('format',{}).get('format_name')}]"
for u in URLS:
    tag = u.split("/")[2].split(".")[-2] + ":" + u.rstrip("/").split("/")[-1][:14]
    j = subprocess.run(["yt-dlp", "-J", "--no-cache-dir", u], capture_output=True, text=True)
    if not j.stdout.strip().startswith("{"): print(f"{tag}: ERR {(j.stderr.strip().splitlines() or ['?'])[-1][:150]}"); continue
    info = json.loads(j.stdout)
    fm = [f"{f.get('format_id')}:{f.get('vcodec')}/{f.get('acodec')}/{f.get('ext')}/{f.get('height')}" for f in info.get("formats") or []]
    print(f"{tag}: formats={fm}")
    for name, sel in (("1.6", SEL16), ("1.7", SEL17)):
        d = f"/tmp/out/{tag.replace(':','_')}_{name}"; os.makedirs(d, exist_ok=True)
        r = subprocess.run(["yt-dlp", "--no-cache-dir", "-f", sel, "--merge-output-format", "mp4", "-o", f"{d}/v.%(ext)s", u], capture_output=True, text=True)
        files = glob.glob(f"{d}/v.*")
        print(f"   {name}: " + (probe(files[0]) + f" {os.path.getsize(files[0])//1024}KB" if files else f"ERR {(r.stderr.strip().splitlines() or ['?'])[-1][:150]}"))
