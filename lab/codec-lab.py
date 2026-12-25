#!/usr/bin/env python3
"""جالب 1.7 الجولة 2: الصيغ 1/2/3 (بدون ترميز معروف) في منشورات إنستغرام الجديدة: شن ترميزها؟ وصفحة الزائر على الجوال."""
import subprocess, json, os, glob
POSTS = ["https://www.instagram.com/p/DXMl0MNDFks/", "https://www.instagram.com/p/DYmvmjzkSUL/", "https://www.instagram.com/reel/Chunk8-jurw/"]
def probe(f):
    p = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=codec_type,codec_name,profile,pix_fmt,width,height,bit_rate:format=duration,format_name",
                        "-of", "json", f], capture_output=True, text=True)
    j = json.loads(p.stdout or "{}")
    return " | ".join(f"{s.get('codec_type')}:{s.get('codec_name')}/{s.get('profile','')}/{s.get('pix_fmt','')}/{s.get('width','')}x{s.get('height','')}/{s.get('bit_rate','')}" for s in j.get("streams", []))
for u in POSTS:
    tag = u.rstrip("/").split("/")[-1]
    j = subprocess.run(["yt-dlp", "-J", "--no-cache-dir", u], capture_output=True, text=True)
    if not j.stdout.strip().startswith("{"): print(tag, "ERR", j.stderr[-200:]); continue
    info = json.loads(j.stdout)
    for f in info.get("formats") or []:
        print(f"{tag} {f.get('format_id')}: vcodec={f.get('vcodec')} acodec={f.get('acodec')} {f.get('width')}x{f.get('height')} tbr={f.get('tbr')} url={'dash' if 'dash' in f.get('format_id','') else 'prog'}")
    for fid in [f["format_id"] for f in info["formats"] if not f["format_id"].startswith("dash")]:
        d = f"/tmp/o/{tag}_{fid}"; os.makedirs(d, exist_ok=True)
        subprocess.run(["yt-dlp", "--no-cache-dir", "-f", fid, "-o", f"{d}/v.%(ext)s", u], capture_output=True)
        fs = glob.glob(f"{d}/v.*")
        print(f"   prog {fid}: " + (probe(fs[0]) + f" {os.path.getsize(fs[0])//1024}KB" if fs else "ERR"))
    # وقت تحويل VP9 إلى H.264 على جهاز التجربة (مرجع فقط، الجوال غير)
    d = f"/tmp/o/{tag}_best"; os.makedirs(d, exist_ok=True)
    subprocess.run(["yt-dlp", "--no-cache-dir", "-f", "bv*[ext=mp4]+ba[ext=m4a]/bv*+ba/b", "--merge-output-format", "mp4", "-o", f"{d}/v.%(ext)s", u], capture_output=True)
    fs = glob.glob(f"{d}/v.mp4")
    if fs:
        import time; t = time.time()
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", fs[0], "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-c:a", "copy", "-movflags", "+faststart", f"{d}/h.mp4"])
        print(f"   best: {probe(fs[0])} ; x264 veryfast {time.time()-t:.1f}s -> {probe(f'{d}/h.mp4')}")
