#!/usr/bin/env python3
"""فحص البطارية قبل أي رابط: كم يصرف التطبيق وهو في الخلفية والشاشة مطفية، مقارنة بالنسخة اللي قبله.

  battery-check.py measure <apk> <out.json> [seconds]   على المحاكي: يثبّت ويفتح ويطفي الشاشة ويقيس
  battery-check.py compare <tag-prefix> <out.json>      يقارن بقياس آخر نسخة منشورة (battery.json في إصدارها)
  battery-check.py report <out.json>                     يطبع القياس

القياس (dumpsys batterystats لنفس uid التطبيق، من لحظة ما تنطفي الشاشة):
  mah      الطاقة المقدّرة اللي صرفها التطبيق (مقدّر من النظام)
  cpu_ms   وقت المعالج
  wl_ms    وقت أقفال الإيقاظ الجزئية (تخلي المعالج صاحي)
  wakeups  منبهات تصحّي الجهاز
  jobs     مهام الخلفية اللي اشتغلت
  fg       خدمات أمامية شغالة (إشعار دائم) بعد الانتظار
الفشل: لو أي رقم زاد عن النسخة اللي قبله أكثر من الهامش (القياس على محاكي فيه تفاوت بسيط بين مرة ومرة)."""
import json, os, re, subprocess, sys, time, zipfile

def sh(cmd, timeout=120):
    r = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    return r.stdout

def adb(args, timeout=120):
    return sh("adb " + args, timeout)

def package_of(apk):
    for tool in sorted(os.popen("ls -d $ANDROID_HOME/build-tools/*/aapt 2>/dev/null").read().split(), reverse=True):
        out = sh(f'"{tool}" dump badging "{apk}"')
        m = re.search(r"package: name='([^']+)'", out)
        if m:
            return m.group(1)
    raise SystemExit("could not read the package name of " + apk)

def uid_of(pkg):
    m = re.search(r"package:" + re.escape(pkg) + r"\s+uid:(\d+)", adb(f"shell cmd package list packages -U {pkg}"))
    if not m:
        m = re.search(r"(?:userId|appId)=(\d+)", adb(f"shell dumpsys package {pkg}"))
    if not m:
        raise SystemExit("could not read the uid of " + pkg)
    return int(m.group(1))

def collect(uid, pkg):
    chk = adb("shell dumpsys batterystats --checkin", 180)
    v = dict(mah=0.0, cpu_ms=0, wl_ms=0, wakeups=0, jobs=0)
    for line in chk.splitlines():
        p = line.split(",")
        if len(p) < 5 or p[1] != str(uid) or p[2] != "l":
            continue
        kind = p[3]
        try:
            if kind == "cpu":            # cpu,user_ms,system_ms,...
                v["cpu_ms"] += int(p[4]) + int(p[5])
            elif kind == "wl":           # wl,name,full_ms,f,count,partial_ms,p,count,...
                i = p.index("p", 5)
                v["wl_ms"] += int(p[i - 1])
            elif kind == "wua":          # wua,alarm name,count
                v["wakeups"] += int(p[-1])
            elif kind == "jb":           # jb,job name,total_ms,count
                v["jobs"] += int(p[-1])
            elif kind == "pwi" and p[4] == "uid":   # pwi,uid,mAh,...
                v["mah"] += float(p[5])
        except (ValueError, IndexError):
            pass
    mine = [l for l in chk.splitlines() if l.split(",")[1:2] == [str(uid)]]
    open("battery-raw.txt", "a").write(f"# uid {uid}: {len(mine)} of {len(chk.splitlines())} checkin lines\n" + "\n".join(mine) + "\n")
    if not chk.strip():
        raise SystemExit("batterystats gave nothing: no measurement")
    # منبهات وتصحيات مجدولة للتطبيق (تصحّي الجهاز حتى لو بعد ما خلص القياس)
    al = adb("shell dumpsys alarm")
    jsd = adb(f"shell dumpsys jobscheduler {pkg}")
    v.update(scheduled(al, jsd, pkg))
    svc = adb(f"shell dumpsys activity services {pkg}")
    v["fg"] = len(re.findall(r"isForeground=true", svc))
    v["mah"] = round(v["mah"], 4)
    return v

def dur_s(t):
    """+1h0m30s0ms -> 3630"""
    sec = 0.0
    for n, u in re.findall(r"(\d+)(ms|d|h|m|s)", t):
        sec += int(n) * dict(d=86400, h=3600, m=60, s=1, ms=0.001)[u]
    return sec

def scheduled(al, jsd, pkg):
    """عدد المنبهات اللي تصحّي الجهاز والمهام المجدولة، وأقصر تكرار ثابت بينهم (ثواني). المنبه اللي يعيد جدولة نفسه ينحسب في wakeups."""
    lines = al.splitlines()
    alarms, periods, raw = 0, [], []
    head = re.compile(r"(RTC|ELAPSED)(_WAKEUP)? #\d+: Alarm\{\S+ type (\d) origWhen (\d+) whenElapsed (\d+) (\S+)\}")
    for i, l in enumerate(lines):
        m = head.search(l)
        if not m or m.group(6) != pkg or not m.group(2):
            continue
        alarms += 1
        block = [l]
        for k in lines[i + 1:i + 12]:
            if head.search(k) or re.search(r"#\d+: Alarm\{", k):
                break
            block.append(k)
        raw += block
        rep = re.search(r"repeatInterval=(\d+)", "\n".join(block))
        if rep and int(rep.group(1)) > 0:
            periods.append(int(rep.group(1)) / 1000)
    reg = jsd.split("Registered", 1)[-1] if "Registered" in jsd else ""
    reg = re.split(r"\n\S", reg, 1)[0]
    jobs = re.findall(r"JOB #\S+: \S+ " + re.escape(pkg) + r"/", reg)
    for t in re.findall(r"PERIODIC: interval=(\S+)", reg):
        periods.append(dur_s(t))
    open("battery-raw.txt", "a").write("# wakeup alarms:\n" + "\n".join(raw)[:4000] + "\n# periodic jobs: " +
                                        ", ".join(re.findall(r"PERIODIC: interval=\S+", reg)) + "\n")
    return dict(alarms=alarms, sched_jobs=len(jobs),
                period_s=round(min(periods)) if periods else 0)

def measure(apk, out, seconds):
    pkg = package_of(apk)
    adb(f"uninstall {pkg}")
    r = adb(f'install -r -g "{apk}"', 300)
    if "Success" not in r:
        raise SystemExit("install failed: " + r[-400:])
    uid = uid_of(pkg)
    ime = os.environ.get("BATTERY_IME")   # a keyboard: turned on and chosen, as on his phone (its service stays bound)
    if ime:
        adb(f"shell ime enable {ime}"); adb(f"shell ime set {ime}")
    adb("shell svc power stayon false"); adb("shell settings put system screen_off_timeout 600000")
    adb("shell input keyevent KEYCODE_WAKEUP"); adb("shell wm dismiss-keyguard")
    adb(f"shell monkey -p {pkg} -c android.intent.category.LAUNCHER 1"); time.sleep(15)
    adb("shell input keyevent KEYCODE_HOME"); time.sleep(3)
    # من هنا: التطبيق في الخلفية والشاشة مطفية، على البطارية (مش على الشاحن)
    adb("shell dumpsys battery unplug")
    adb("shell dumpsys batterystats --reset")
    adb("shell input keyevent KEYCODE_SLEEP")
    time.sleep(seconds)
    v = collect(uid, pkg)
    adb("shell input keyevent KEYCODE_WAKEUP"); adb("shell dumpsys battery reset")
    v.update(pkg=pkg, seconds=seconds, apk=os.path.basename(apk),
             api=adb("shell getprop ro.build.version.sdk").strip())
    json.dump(v, open(out, "w"), ensure_ascii=False, indent=1)
    report(out)

# الهامش: نسبة + حد أدنى ثابت لكل رقم (تفاوت المحاكي)
MARGIN = dict(mah=(0.30, 0.02), cpu_ms=(0.30, 1500), wl_ms=(0.30, 2000), wakeups=(0.30, 2), jobs=(0.30, 2), fg=(0.0, 0),
              alarms=(0.0, 1), sched_jobs=(0.0, 1), period_s=(0.30, 60))
LABEL = dict(mah="الطاقة المقدّرة (mAh)", cpu_ms="وقت المعالج (ms)", wl_ms="أقفال الإيقاظ (ms)",
             wakeups="منبهات تصحّي الجهاز", jobs="مهام الخلفية", fg="خدمات أمامية شغالة",
             alarms="منبهات مجدولة تصحّي الجهاز", sched_jobs="مهام خلفية مجدولة",
             period_s="أقصر مدة بين تصحية وتصحية (ثانية)")

def report(out):
    v = json.load(open(out))
    print(f"battery idle {v.get('seconds')}s, screen off, API {v.get('api')}: " +
          ", ".join(f"{k}={v.get(k, 0)}" for k in MARGIN))

def previous(prefix):
    # كل الصفحات (أكثر من 100 نسخة)، سطر لكل نسخة
    out = sh(f"gh api 'repos/{os.environ['GITHUB_REPOSITORY']}/releases?per_page=100' --paginate --jq "
             "'.[] | {tag: .tag_name, at: .created_at, b: ([.assets[] | select(.name == \"battery.json\") | .id][0])} | @json'")
    rel = [json.loads(l) for l in out.splitlines() if l.strip()]
    rel = sorted([r for r in rel if r["tag"].startswith(prefix) and r["b"]], key=lambda r: r["at"])
    if not rel:
        return None, None
    best = rel[-1]
    data = sh(f"gh api -H 'Accept: application/octet-stream' repos/{os.environ['GITHUB_REPOSITORY']}/releases/assets/{best['b']}")
    return best["tag"], json.loads(data)

# حدود ثابتة لأي نسخة، حتى أول نسخة بدون قياس قبلها: 3 دقايق في الخلفية والشاشة مطفية
CEILING = dict(cpu_ms=10000, wl_ms=15000, wakeups=6, jobs=6)
MIN_PERIOD_S = 900   # ما فيش تكرار ثابت أقصر من ربع ساعة

def compare(prefix, out):
    new = json.load(open(out))
    tag, old = previous(prefix)
    report(out)
    bad = []
    for k, cap in CEILING.items():
        if float(new.get(k, 0)) > cap:
            print(f"  MORE {LABEL[k]}: {new.get(k)} (most allowed for any version {cap})"); bad.append(LABEL[k])
    if 0 < float(new.get("period_s", 0)) < MIN_PERIOD_S:
        print(f"  MORE {LABEL['period_s']}: {new.get('period_s')} (shortest allowed {MIN_PERIOD_S})"); bad.append(LABEL["period_s"])
    if not old:
        if bad:
            return fail("uses too much battery in the background: " + ", ".join(bad))
        print("no battery measurement on an earlier release yet: this one becomes the reference")
        return 0
    print(f"compared with {tag}:")
    for k, (pct, slack) in MARGIN.items():
        o, n = float(old.get(k, 0)), float(new.get(k, 0))
        if k == "period_s":                     # أقصر = يصحّي أكثر. 0 = ما فيش تصحية مجدولة
            limit = max(0.0, o * (1 - pct) - slack)
            ok = n == 0 or (o != 0 and n >= limit)
            if o == 0 and n != 0:
                ok = n >= 6 * 3600              # تصحية جديدة: مقبولة لو مرة كل 6 ساعات أو أقل
            print(f"  {'OK  ' if ok else 'MORE'} {LABEL[k]}: {n:g} (before {o:g})")
            if not ok:
                bad.append(LABEL[k])
            continue
        limit = o * (1 + pct) + slack
        ok = n <= limit
        print(f"  {'OK  ' if ok else 'MORE'} {LABEL[k]}: {n:g} (before {o:g}, limit {limit:g})")
        if not ok:
            bad.append(LABEL[k])
    if bad:
        return fail("uses more battery than " + tag + ": " + ", ".join(bad))
    print("battery: not more than the previous release")
    return 0

def fail(msg):
    # زيادة مقصودة (ميزة جديدة تحتاجها): تنكتب في رسالة الحفظ [battery-ok: السبب] وتطلع في ملاحظات النسخة
    ok = re.search(r"\[battery-ok:\s*([^\]]+)\]", os.environ.get("COMMIT_MSG", ""))
    if ok:
        print("::warning::" + msg + " (accepted in the commit: " + ok.group(1).strip() + ")")
        open("battery-note.txt", "w").write("زيادة مقبولة في البطارية: " + ok.group(1).strip())
        return 0
    print("::error::" + msg)
    return 1

if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "measure":
        measure(sys.argv[2], sys.argv[3], int(sys.argv[4]) if len(sys.argv) > 4 else 180)
    elif cmd == "compare":
        sys.exit(compare(sys.argv[2], sys.argv[3]))
    elif cmd == "report":
        report(sys.argv[2])
