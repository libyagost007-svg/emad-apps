#!/usr/bin/env python3
"""Runs the test parts of one app from its own workflow file, with a read-only token and a throwaway signing key.

  plan     read run.txt, choose the app and the branch, and split its workflow into parts
  pre      one part: the steps before its emulator step (or all of them when it has none)
  emu      one part: the script of its emulator step, inside the emulator action
  post     one part: the steps after the emulator, then the result
  summary  one page for the whole run

Nothing here can publish: steps that publish are left out, «git push» does nothing, and the token can only read.
"""
import collections, glob, itertools, json, os, re, shutil, subprocess, sys, time, xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
TMP = os.environ.get("RUNNER_TEMP", "/tmp")
MT = os.path.join(TMP, "mt")            # state of this part
IN = os.path.join(TMP, "mt-in")         # files of earlier parts
ART = os.path.join(MT, "art")           # files this part hands on
STATE = os.path.join(MT, "state.json")
MESSAGE = "[apk]"                       # opens the parts that some apps run only in a release round
MAX_STAGE = 3
API = {"10": "29", "11": "30", "12": "31", "13": "33", "14": "34", "15": "35", "16": "36", "17": "37.2"}   # android=14,15 in run.txt
EMU = re.compile(r"lab/emu\.sh|emu-img\.sh|avdmanager create|emulator -avd")

PUBLISH = re.compile(r"gh release (create|delete|upload|edit)|action-gh-release")
GUARD = re.compile(r"release-guard\.py")
REALKEY = re.compile(r"upgrade_check\.sh|install-over\.sh|lab/over\.sh|MIDAD_PREV_APK")

W_PUBLISH = "خطوة نشر، ولا يُنشر شيء من هنا"
W_GUARD = "فحص يخص النشر: يقارن المفتاح ورقم النسخة بآخر إصدار"
W_REALKEY = "تحتاج إلى مفتاح التوقيع الحقيقي للتطبيق"
W_COND = "لا يشغّلها ملف التطبيق إلا بطلب خاص"


# ---------------------------------------------------------------- expressions
TOK = re.compile(r"\s*(?:(?P<num>-?\d+(?:\.\d+)?)|(?P<str>'(?:[^']|'')*')|(?P<op>&&|\|\||==|!=|<=|>=|[!<>()\[\],.])|(?P<id>[A-Za-z_][\w-]*|\*))")


def truthy(v):
    return not (v is None or v is False or v == "" or v == 0)


def text(v):
    if v is None:
        return ""
    if v is True or v is False:
        return "true" if v else "false"
    if isinstance(v, float) and v == int(v):
        return str(int(v))
    if isinstance(v, (dict, list)):
        return json.dumps(v, ensure_ascii=False)
    return str(v)


def num(v):
    if v is None or v is False or v == "":
        return 0.0
    if v is True:
        return 1.0
    try:
        return float(v)
    except (TypeError, ValueError):
        return float("nan")


def equal(a, b):
    if isinstance(a, str) and isinstance(b, str):
        return a.lower() == b.lower()
    if type(a) is type(b) and not isinstance(a, (int, float)):
        return a == b
    return num(a) == num(b)


class Expr:
    def __init__(self, src, ctx):
        self.t, self.i, self.ctx, p = [], 0, ctx, 0
        src = src.rstrip()
        while p < len(src):
            m = TOK.match(src, p)
            if not m:
                raise ValueError(f"cannot read expression at {src[p:p + 30]!r}")
            self.t.append((m.lastgroup, m.group(m.lastgroup)))
            p = m.end()

    def peek(self):
        return self.t[self.i] if self.i < len(self.t) else (None, None)

    def take(self, v=None):
        k = self.peek()
        if v is not None and k[1] != v:
            raise ValueError(f"expected {v}, found {k[1]}")
        self.i += 1
        return k

    def value(self):
        v = self.either()
        if self.i != len(self.t):
            raise ValueError("text left after the expression")
        return v

    def either(self):
        v = self.both()
        while self.peek() == ("op", "||"):
            self.take()
            w = self.both()
            v = v if truthy(v) else w
        return v

    def both(self):
        v = self.compare()
        while self.peek() == ("op", "&&"):
            self.take()
            w = self.compare()
            v = w if truthy(v) else v
        return v

    def compare(self):
        v = self.unary()
        while self.peek()[0] == "op" and self.peek()[1] in ("==", "!=", "<", ">", "<=", ">="):
            o = self.take()[1]
            w = self.unary()
            v = {"==": lambda: equal(v, w), "!=": lambda: not equal(v, w), "<": lambda: num(v) < num(w), ">": lambda: num(v) > num(w),
                 "<=": lambda: num(v) <= num(w), ">=": lambda: num(v) >= num(w)}[o]()
        return v

    def unary(self):
        if self.peek() == ("op", "!"):
            self.take()
            return not truthy(self.unary())
        return self.atom()

    def atom(self):
        k, s = self.take()
        if k == "num":
            return float(s) if "." in s else int(s)
        if k == "str":
            return s[1:-1].replace("''", "'")
        if s == "(":
            v = self.either()
            self.take(")")
            return v
        if k != "id":
            raise ValueError(f"unexpected {s}")
        if self.peek() == ("op", "("):
            self.take()
            a = []
            while self.peek() != ("op", ")"):
                a.append(self.either())
                if self.peek() == ("op", ","):
                    self.take()
            self.take(")")
            return self.call(s, a)
        if s in ("true", "false", "null"):
            return {"true": True, "false": False, "null": None}[s]
        v = self.ctx.get(s)
        while self.peek()[1] in (".", "["):
            if self.take()[1] == ".":
                key = self.take()[1]
            else:
                key = self.either()
                self.take("]")
            v = v.get(key) if isinstance(v, dict) else None
        return v

    def call(self, f, a):
        f = f.lower()
        if f == "contains":
            return any(equal(x, a[1]) for x in a[0]) if isinstance(a[0], list) else text(a[1]).lower() in text(a[0]).lower()
        if f == "startswith":
            return text(a[0]).lower().startswith(text(a[1]).lower())
        if f == "endswith":
            return text(a[0]).lower().endswith(text(a[1]).lower())
        if f == "format":
            return re.sub(r"\{(\d+)\}", lambda m: text(a[1 + int(m.group(1))]), a[0])
        if f == "fromjson":
            return json.loads(a[0])
        if f == "tojson":
            return json.dumps(a[0])
        if f == "join":
            return (text(a[1]) if len(a) > 1 else ",").join(text(x) for x in a[0])
        if f == "hashfiles":
            return ""
        if f == "always":
            return True
        if f == "cancelled":
            return False
        if f == "success":
            return not self.ctx.get("_failed")
        if f == "failure":
            return bool(self.ctx.get("_failed"))
        raise ValueError(f"unknown function {f}")


def fill(v, ctx):
    """${{ }} inside any value; a value that is one expression keeps its type."""
    if isinstance(v, dict):
        return {k: fill(x, ctx) for k, x in v.items()}
    if isinstance(v, list):
        return [fill(x, ctx) for x in v]
    if not isinstance(v, str) or "${{" not in v:
        return v
    m = re.fullmatch(r"\s*\$\{\{(.*?)\}\}\s*", v, re.S)
    if m and "${{" not in m.group(1):
        return Expr(m.group(1), ctx).value()
    return re.sub(r"\$\{\{(.*?)\}\}", lambda x: text(Expr(x.group(1), ctx).value()), v, flags=re.S)


def cond(src, ctx):
    """An «if:» as GitHub reads it: without always()/failure()/success() it also needs that nothing failed before."""
    if src is None:
        return not ctx.get("_failed")
    s = text(src).strip()
    m = re.fullmatch(r"\$\{\{(.*)\}\}", s, re.S)
    if m and "${{" not in m.group(1):
        s = m.group(1)
    v = truthy(Expr(s, ctx).value())
    return v if re.search(r"\b(always|failure|success|cancelled)\s*\(", s) else v and not ctx.get("_failed")


# ---------------------------------------------------------------- shared
def config():
    return json.load(open(os.path.join(HERE, "apps.json"), encoding="utf8"))


def github(app, repo, sha):
    return {"ref": f"refs/heads/{app}", "ref_name": app, "repository": repo, "sha": sha, "token": os.environ.get("MT_TOKEN", ""),
            "run_id": os.environ.get("GITHUB_RUN_ID", "0"), "event_name": "push", "actor": "github-actions",
            "event": {"head_commit": {"message": MESSAGE}}}


def output(**kw):
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf8") as f:
        for k, v in kw.items():
            f.write(f"{k}<<MT_END\n{v}\nMT_END\n")


def runs_of(job):
    return [s.get("run") or "" for s in job.get("steps", [])]


def slug_of(s):
    return re.sub(r"[^A-Za-z0-9_.-]+", "-", s).strip("-")[:60]


def stop(msg):
    print(f"::error title=لم يبدأ الاختبار::{msg}")
    with open(os.environ.get("GITHUB_STEP_SUMMARY", os.devnull), "a", encoding="utf8") as f:
        f.write(f"## لم يبدأ الاختبار\n\n{msg}\n")
    sys.exit(1)


# ---------------------------------------------------------------- plan
def choose():
    """run.txt -> app, branch, parts. Everything outside the fixed list is refused."""
    apps, d = config(), {}
    for line in open("run.txt", encoding="utf8"):
        line = line.split("#")[0].strip()
        if "=" in line:
            k, v = line.split("=", 1)
            d[k.strip().lower()] = v.strip()
    app = d.get("app", "").lower()
    if app not in apps:
        stop("اكتب في الملف run.txt سطر app= باسم من هذه القائمة: " + "، ".join(sorted(apps)))
    ref = d.get("branch", "") or app
    if ref != app and not (re.fullmatch(r"manus/[A-Za-z0-9._/-]+", ref) and ".." not in ref and not ref.startswith("manus/test-")):
        stop(f"الفرع {ref!r} غير مقبول. اترك branch= فارغًا لاختبار فرع التطبيق نفسه، أو اكتب فرعًا يبدأ بـ manus/ (وليس manus/test-).")
    parts = [p for p in re.split(r"[\s,]+", d.get("parts", "")) if p]
    droid = [re.sub(r"\.0$", "", v) for v in re.split(r"[\s,،]+", d.get("android", "")) if v]
    wrong = [v for v in droid if v not in API]
    if wrong:
        stop(f"نسخة أندرويد غير مقبولة: {'، '.join(wrong)}. اكتب أرقامًا من هذه القائمة وبينها فواصل: " + "، ".join(API))
    output(app=app, ref=ref, parts=",".join(parts), android=",".join(dict.fromkeys(droid)))
    print(f"app={app} branch={ref} parts={','.join(parts) or 'all'}")


def combos(job, ctx):
    m = fill((job.get("strategy") or {}).get("matrix"), ctx)
    if not m:
        return [({}, "")]
    keys = [k for k in m if k not in ("include", "exclude")]
    out = [dict(zip(keys, v)) for v in itertools.product(*[m[k] for k in keys])] if keys else []
    out = [c for c in out if not any(all(equal(c.get(k), v) for k, v in x.items()) for x in m.get("exclude") or [])]
    base = [dict(c) for c in out]
    for inc in m.get("include") or []:
        hit = [i for i, c in enumerate(base) if all(k not in c or equal(c[k], v) for k, v in inc.items())]
        if hit:
            for i in hit:
                out[i].update(inc)
        else:
            out.append(dict(inc))
    res = []
    for c in out:
        name = "-".join(text(c[k]) for k in keys if k in c) if keys else text(next((c[k] for k in ("part", "run", "name", "cls", "api") if k in c), next(iter(c.values()))))
        res.append((c, name))
    return res


def load_yaml(path):
    try:
        import yaml
        return yaml.safe_load(open(path, encoding="utf8"))
    except ImportError:
        return json.loads(subprocess.run(["yq", "-o=json", ".", path], check=True, capture_output=True, text=True).stdout)


def unseen_tests(wf):
    """Device test classes that no run file of the app names: they would silently not run."""
    words = wf
    for p in glob.glob("**/*.sh", recursive=True) + glob.glob("**/*.py", recursive=True) + glob.glob("**/*.mjs", recursive=True):
        words += open(p, encoding="utf8", errors="replace").read()
    if re.search(r"connectedDebugAndroidTest(?!.*class=)", words) or re.search(r"am instrument (?!.*-e class).*Runner", words):
        return []
    out = []
    for p in glob.glob("**/src/androidTest/**/*.*", recursive=True):
        if p.endswith((".kt", ".java")):
            src = open(p, encoding="utf8", errors="replace").read()
            if re.search(r"@Test\b", src):
                for c in re.findall(r"\bclass\s+(\w+)", src):
                    if re.search(r"Test", c) and not re.search(rf"\b{c}\b", words):
                        out.append(c)
    return sorted(set(out))


def on_android(parts, jobs, versions, floor, notrun):
    """android=14,15,16: every emulator part of the app once on each of these versions, whatever versions its run file has."""
    emu = {j for j, job in jobs.items() if any(EMU.search(text(s.get("run"))) or "android-emulator-runner" in text(s.get("uses")) for s in job["steps"])}

    def after_emu(j):
        return any(n in emu or after_emu(n) for n in jobs[j]["_needs"] if n in jobs)

    out, groups = [], {}
    for p in parts:
        m, j = p["matrix"], p["job"]
        if j in emu and re.search("battery", p["slug"] + text(m.get("cls"))):
            notrun.append({"what": p["slug"], "why": "قياس البطارية على أندرويد 14 فقط، ليُقارن بالنسخة المنشورة"})
        elif j in emu:
            groups.setdefault((j, json.dumps({k: v for k, v in m.items() if k not in ("part", "run", "name", "api", "img", "gpu", "profile")}
                                             if any(k in m for k in ("cls", "mode", "shard", "api", "img")) and not ("part" in m and "cls" not in m) else
                                             {k: v for k, v in m.items() if k not in ("api", "img")}, sort_keys=True, default=text)), []).append(p)
        elif after_emu(j):
            notrun.append({"what": p["slug"], "why": "يجمع نتائج نسخ أندرويد الثابتة في ملف التطبيق"})
        else:
            out.append(p)
    used = set()
    for (j, _), ps in groups.items():
        first = ps[0]
        label = re.sub(r"(-?(29|31|33|34|35|36|37)(\.\d)?)(?=ar$|$|-)", "", first["slug"]).rstrip("-0123456789" if "mode" in first["matrix"] else "-")
        label = re.sub(r"-a$", "", label) if "mode" in first["matrix"] else label
        while label in used:
            label += "x"
        used.add(label)
        key = next((k for k in ("api", "img") if any(k in p["matrix"] for p in ps)), "api")
        for v in versions:
            if floor and float(API[v]) < floor:
                notrun.append({"what": f"{label}-android{v}", "why": f"التطبيق لا يعمل على أندرويد {v}: أقل نسخة يدعمها هي API {floor}", "android": v})
                continue
            want = float(API[v])
            near = min(ps, key=lambda p: abs(num(p["matrix"].get(key, 34)) - want))
            old = next((p["matrix"][key] for p in ps if key in p["matrix"] and int(num(p["matrix"][key])) == int(want)), None)
            kind = near["matrix"].get(key)
            val = old if old is not None else API[v] if isinstance(kind, str) else (int(want) if want == int(want) else want)
            out.append({**near, "slug": f"{label}-android{v}", "matrix": {**near["matrix"], key: val}, "android": v, "api": text(val), "from": [p["slug"] for p in ps]})
    return out


def version(src):
    n, c = re.search(r"versionName\s*=?\s*\"([^\"]+)\"", src), re.search(r"versionCode\s*=?\s*(\d+)", src)
    return n.group(1) if n else "", c.group(1) if c else ""


def plan():
    apps, app, ref = config(), os.environ["MT_APP"], os.environ["MT_REF"]
    conf = apps[app]
    want = [p for p in os.environ.get("MT_PARTS", "").split(",") if p]
    sha = subprocess.run(["git", "rev-parse", "HEAD"], check=True, capture_output=True, text=True).stdout.strip()
    path = ".github/workflows/" + conf["workflow"]
    if not os.path.isfile(path):
        stop(f"لا يوجد {path} في الفرع {ref}")
    wf = load_yaml(path)
    gh = github(app, os.environ["GITHUB_REPOSITORY"], sha)
    wenv = fill(wf.get("env") or {}, {"github": gh, "secrets": {}})
    jobs, dropped, notrun = wf["jobs"], {}, []
    # logic tests in app/src/test that the app's own run file never starts would silently not run: they get a part of their own
    if not any("UnitTest" in x for j in jobs.values() for x in runs_of(j)) and \
            any(re.search(r"@Test\b", open(p, encoding="utf8", errors="replace").read()) for p in glob.glob("app/src/test/**/*.*", recursive=True) if p.endswith((".kt", ".java"))):
        task = conf.get("unit", "testDebugUnitTest")
        jobs["logic"] = {"timeout-minutes": 25, "steps": [
            {"uses": "actions/setup-java", "with": {"java-version": conf.get("java", 17)}},
            {"name": "اختبارات المنطق في app/src/test", "run": f"chmod +x gradlew; for i in 1 2; do ./gradlew --no-daemon {task} && exit 0; "
             "grep -rqs '<failure' app/build/test-results && exit 1; sleep 30; done; exit 1"}]}
    for jid, job in jobs.items():
        r = runs_of(job)
        jc = text(job.get("if"))
        ctx = {"github": gh, "env": wenv, "secrets": {}, "inputs": {}, "matrix": {},
               "needs": {n: {"result": "success", "outputs": {}} for n in jobs}}
        needs = [job["needs"]] if isinstance(job.get("needs"), str) else list(job.get("needs") or [])
        job["_needs"] = needs
        if jid in conf.get("skip", []) or (needs and "always()" not in jc and any(PUBLISH.search(x) or PUBLISH.search(text(s.get("uses"))) for x, s in zip(r, job["steps"]))):
            dropped[jid] = "publish"
        elif [x for x in r if x] and all("git push" in x or not x for x in r):
            dropped[jid] = "pictures"
        elif job.get("if") is not None and not cond(job["if"], ctx):
            dropped[jid] = "cond"
            notrun.append({"what": jid, "why": W_COND})
    for _ in jobs:   # a job that needs a dropped one does not run either
        for jid, job in jobs.items():
            if jid not in dropped and any(n in dropped for n in job["_needs"]) and "always()" not in text(job.get("if")):
                dropped[jid] = "needs"
                notrun.append({"what": jid, "why": "يعتمد على جزء لا يعمل هنا"})

    # parts
    parts = []
    for jid, job in jobs.items():
        if jid in dropped:
            continue
        ctx = {"github": gh, "env": wenv, "secrets": {}, "inputs": {}}
        cs = combos(job, ctx)
        for m, name in cs:
            slug = slug_of(jid + ("-" + name if name else ""))
            sel = next((s for s in job["steps"] if s.get("id") == "sel" and s.get("run")), None)
            if sel:
                f = os.path.join(TMP, "sel.txt")
                open(f, "w").close()
                env = {**os.environ, "GITHUB_OUTPUT": f, **{k: text(v) for k, v in fill(sel.get("env") or {}, {**ctx, "matrix": m}).items()}}
                subprocess.run(["bash", "-e", "-c", fill(sel["run"], {**ctx, "matrix": m})], env=env, check=True)
                if "run=false" in open(f).read():
                    notrun.append({"what": slug, "why": W_COND})
                    continue
            java = node = py = ""
            for s in job["steps"]:
                u, w = text(s.get("uses")), fill(s.get("with") or {}, {**ctx, "matrix": m})
                if u.startswith("actions/setup-java"):
                    java = text(w.get("java-version"))
                if u.startswith("actions/setup-node"):
                    node = text(w.get("node-version"))
                if u.startswith("actions/setup-python"):
                    py = text(w.get("python-version"))
            parts.append({"job": jid, "slug": slug, "matrix": m, "java": java, "node": node, "python": py,
                          "timeout": int(job.get("timeout-minutes") or 60) + 15 + conf.get("extra_minutes", 0)})

    droid = [v for v in os.environ.get("MT_ANDROID", "").split(",") if v]
    if droid:
        lo = re.search(r"minSdk(?:Version)?\s*=?\s*(\d+)", open(glob.glob("app/build.gradle*")[0], encoding="utf8").read())
        parts = on_android(parts, jobs, droid, int(lo.group(1)) if lo else 0, notrun)
    slugs = [p["slug"] for p in parts]
    assert len(slugs) == len(set(slugs)), "two parts with one name"
    if want and not droid and any(p["job"] in conf.get("judged_by", {}) and (p["slug"] in want or p["job"] in want) for p in parts):
        notrun.append({"what": "parts=" + ",".join(want), "why": "أجزاء هذا التطبيق تُحكم معًا، فشُغّلت كلها"})
        want = []
    if want:
        def asked(p):
            m = p["matrix"]
            names = {p["slug"], p["job"], text(m.get("part")), text(m.get("run")), text(m.get("mode")), re.sub(r"-android\d+$", "", p["slug"]), *p.get("from", [])}
            names |= {c.split(".")[-1].split("#")[0] for c in re.split(r"[,\s]+", text(m.get("cls"))) if c}
            return bool(names & set(want))

        keep = {p["slug"] for p in parts if asked(p)}
        if not keep:
            names = sorted({re.sub(r"-android\d+$", "", x) for x in slugs})
            stop(f"لا يوجد جزء باسم {'، '.join(want)}. اترك parts= فارغًا لتشغيل الكل، أو اختر من: " + "، ".join(names))
        need, todo = set(), {p["job"] for p in parts if p["slug"] in keep}
        while todo:
            j = todo.pop()
            for n in jobs[j]["_needs"]:
                if n not in need:
                    need.add(n)
                    todo.add(n)
        for p in parts:
            if p["slug"] not in keep and p["job"] not in need:
                notrun.append({"what": p["slug"], "why": "لم يُطلب في هذا التشغيل"})
        parts = [p for p in parts if p["slug"] in keep or p["job"] in need]

    level = {}

    def depth(j):
        if j not in level:
            level[j] = 1 + max([depth(n) for n in jobs[j]["_needs"] if n not in dropped] or [0])
        return level[j]

    stages = {i: [] for i in range(1, MAX_STAGE + 1)}
    for p in parts:
        d = depth(p["job"])
        if d > MAX_STAGE:
            notrun.append({"what": p["slug"], "why": "سلسلة الأجزاء أطول مما تدعمه هذه الأداة"})
            continue
        needs = [n for n in jobs[p["job"]]["_needs"] if n not in dropped]
        p["needs"] = "|".join(needs)
        stages[d].append({k: p[k] for k in ("slug", "job", "matrix", "java", "node", "python", "timeout", "needs", "android", "api") if k in p})
    if not stages[1]:
        stop("لم يبق أي جزء قابل للتشغيل في ملف هذا التطبيق")
    for c in [] if conf.get("all_tests") else unseen_tests(open(path, encoding="utf8").read()):
        notrun.append({"what": f"صنف الاختبار {c}", "why": "غير مذكور في ملف تشغيل التطبيق، فلا يعمل. ضع اختبارك في صنف موجود"})

    gradle = glob.glob("app/build.gradle*")[0]
    name, code = version(open(gradle, encoding="utf8").read())
    warn = []
    if ref != app:
        subprocess.run(["git", "fetch", "-q", "--depth", "1", "origin", f"refs/heads/{app}"], check=True)
        n0, c0 = version(subprocess.run(["git", "show", f"FETCH_HEAD:{gradle}"], check=True, capture_output=True, text=True).stdout)
        if int(code or 0) <= int(c0 or 0) or name == n0:
            warn.append(f"لم يرتفع رقم النسخة: في فرعك versionName={name} وversionCode={code}، وفي فرع التطبيق {n0} و{c0}. ارفع الاثنين قبل طلب الدمج.")
    os.makedirs("/tmp/plan", exist_ok=True)
    json.dump({"app": app, "ref": ref, "sha": sha, "conf": conf, "env": wf.get("env") or {}, "jobs": jobs, "dropped": dropped, "notrun": notrun,
               "parts": [x for s in stages.values() for x in s], "version": name, "code": code, "warn": warn, "android": droid},
              open("/tmp/plan/plan.json", "w", encoding="utf8"), ensure_ascii=False)
    # one throwaway key for the whole run, so that files made by different parts install beside each other
    for alias in ["androiddebugkey"] + conf.get("aliases", []):
        subprocess.run(f"keytool -genkeypair -keystore /tmp/plan/throwaway.keystore -storepass android -keypass android -alias {alias} "
                       "-keyalg RSA -keysize 2048 -validity 30 -dname 'CN=Throwaway test key' 2>/dev/null", shell=True, check=True)
    output(sha=sha, **{f"s{i}": json.dumps(s, ensure_ascii=False) for i, s in stages.items()})
    for i, s in stages.items():
        print(f"stage {i}: {len(s)} parts: " + " ".join(x["slug"] for x in s))
    for n in notrun:
        print("not run:", n["what"], "|", n["why"])


# ---------------------------------------------------------------- one part
def setup():
    shutil.rmtree(MT, ignore_errors=True)
    os.makedirs(ART)
    P = json.load(open(os.path.join(IN, "plan", "plan.json"), encoding="utf8"))
    x = json.loads(os.environ["MT_PART"])
    key = os.path.join(IN, "plan", "throwaway.keystore")
    shutil.copy(key, "/tmp/fallback.keystore")
    fp = subprocess.run(["keytool", "-list", "-v", "-keystore", key, "-storepass", "android", "-alias", "androiddebugkey"], capture_output=True, text=True).stdout
    fp = re.search(r"SHA256: ([0-9A-F:]+)", fp).group(1)
    for p in glob.glob(".github/*-key.sha256"):   # the app's pinned key: in this folder only, never committed
        open(p, "w").write(fp + "\n")
    results = {}
    for n in P["jobs"][x["job"]]["_needs"]:
        rs = [json.load(open(p, encoding="utf8")) for p in glob.glob(os.path.join(IN, "res", f"res--{n}--*", "result.json"))]
        planned = [y["slug"] for y in P["parts"] if y["job"] == n]
        ok = planned and len(rs) == len(planned) and all(r["status"] == "passed" for r in rs)
        results[n] = {"result": "success" if ok else "skipped" if not planned else "failure", "outputs": next((r["outputs"] for r in rs if r["outputs"]), {})}
    return {"x": x, "fp": fp.replace(":", "").lower(), "own_key": os.path.getsize("app/app.keystore") > 0 if os.path.isfile("app/app.keystore") else False,
            "needs": results, "env": {}, "path": [], "steps": {}, "at": 0, "failed": False, "fail": None, "skipped": [], "ran": 0, "t0": time.time()}, P


def save(st):
    json.dump(st, open(STATE, "w", encoding="utf8"), ensure_ascii=False)


def load():
    return json.load(open(STATE, encoding="utf8")), json.load(open(os.path.join(IN, "plan", "plan.json"), encoding="utf8"))


def context(st, P, env=None):
    gh = github(P["app"], os.environ["GITHUB_REPOSITORY"], P["sha"])
    c = {"github": gh, "secrets": {}, "inputs": {}, "matrix": st["x"]["matrix"], "needs": st["needs"], "steps": st["steps"], "_failed": st["failed"],
         "runner": {"os": "Linux", "temp": TMP}, "job": {"status": "failure" if st["failed"] else "success"}}
    e = fill(P["env"], c)
    e.update(fill(P["jobs"][st["x"]["job"]].get("env") or {}, {**c, "env": e}))
    e.update(st["env"])
    e.update(env or {})
    c["env"] = e
    return c


def shell_env(st, P, ctx):
    e = {k: v for k, v in os.environ.items() if not k.startswith("MT_")}
    e.update({k: text(v) for k, v in ctx["env"].items()})
    e.update({"GITHUB_REF": f"refs/heads/{P['app']}", "GITHUB_REF_NAME": P["app"], "GITHUB_SHA": P["sha"], "GITHUB_EVENT_NAME": "push",
              "MT_REALGIT": shutil.which("git"), "MT_REALGH": shutil.which("gh") or "gh"})
    if P["conf"].get("old_apk") and not st["own_key"]:
        e.update({"MT_OLDAPK": P["conf"]["old_apk"], "MT_MARK": os.path.join(MT, "old.txt")})
    e["PATH"] = ":".join([os.path.join(HERE, "bin")] + st["path"][::-1] + [os.environ["PATH"]])
    return e


def shell(cmd, env, cwd=None, timeout=None):
    """Runs a command, shows its output as it comes, and keeps the end of it. It ends when the command ends: an emulator or a
    log reader left running in the background holds the output open, so the output goes through a file and not a pipe."""
    tail = collections.deque(maxlen=60)
    raw = os.path.join(MT, "raw.txt")
    end = time.time() + timeout if timeout else None
    with open(raw, "wb") as w:
        p = subprocess.Popen(cmd, env=env, cwd=cwd, stdout=w, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, start_new_session=True)
    rest, hit = b"", False
    with open(raw, "rb") as r, open(os.path.join(MT, "log.txt"), "a", encoding="utf8") as f:
        while True:
            over = p.poll() is not None
            part = r.read()
            rest += part
            *lines, rest = rest.split(b"\n")
            if over and rest:
                lines, rest = lines + [rest], b""
            for line in lines:
                t = line.decode("utf8", "replace").rstrip("\r")
                print(t, flush=True)
                f.write(t + "\n")
                tail.append(t.rstrip()[:400])
            if over:
                break
            if end and time.time() > end:
                hit, end = True, None
                os.killpg(p.pid, 9)
            if not part:
                time.sleep(0.3)
    return (124 if hit else p.returncode), list(tail)


TELL = re.compile(r"\bFAIL(ED|URE)?\b|AssertionError|^e: |error:|Exception:|CRASH|\bexpected\b|✗", re.I)


STEP = "########## step"
NAMED = re.compile(r"\s*(FAIL(ED)?\b[: ]|\d+\) \w+\(|\S+ > \S.*\bFAILED\b)")


def note_failure(st, name, tail):
    """What failed: the lines that say so, wherever they stood, then the end of the output."""
    if not st["fail"]:
        log, said = os.path.join(MT, "log.txt"), []
        if tail and os.path.exists(log):
            every = open(log, encoding="utf8", errors="replace").read().split("\n")
            lines = every[st.get("log_from", 0):]
            # the app's own step that counts may come after the step that tested, so the test's name is looked for everywhere
            named = next((x for x in (lines, every) if any(NAMED.match(l) for l in x)), None)
            for i, l in enumerate(named or lines):
                if named and NAMED.match(l) and len(said) < 30:
                    said += [x.rstrip()[:300] for k, x in enumerate(named[i:i + 4]) if x.strip() and (not k or x[:1] in " \t") and x.rstrip()[:300] not in said]
                elif not named and TELL.search(l) and len(said) < 30:
                    said += [x.rstrip()[:300] for x in lines[i:i + 2] if x.strip() and x.rstrip()[:300] not in said]
        st["fail"] = {"step": name, "said": said, "tail": tail[-30:]}


def upload(w):
    """actions/upload-artifact, into a folder that later parts receive."""
    dst = os.path.join(ART, text(w.get("name") or "artifact"))
    lines = [x.strip() for x in text(w.get("path")).splitlines() if x.strip()]
    roots, files = [], []
    for l in lines:
        l = os.path.expanduser(l)
        head = l
        while glob.has_magic(head):
            head = os.path.dirname(head)
        roots.append(os.path.abspath(head or "."))
        for g in glob.glob(l, recursive=True) if glob.has_magic(l) else ([l] if os.path.exists(l) else []):
            if os.path.isdir(g):
                files += [os.path.join(d, f) for d, _, fs in os.walk(g) for f in fs]
            else:
                files.append(g)
    files = sorted({os.path.abspath(f) for f in files})
    if not files:
        print("upload: no files at", lines)
        return w.get("if-no-files-found") != "error"
    root = os.path.commonpath(roots) if len(roots) > 1 else roots[0]
    if os.path.isfile(root):
        root = os.path.dirname(root)
    for f in files:
        t = os.path.join(dst, os.path.relpath(f, root))
        os.makedirs(os.path.dirname(t), exist_ok=True)
        shutil.copy2(f, t)
    print(f"upload: {text(w.get('name'))}, {len(files)} files")
    return True


def download(w):
    import fnmatch
    have = {}
    for p in glob.glob(os.path.join(IN, "art", "art--*", "*")):
        have.setdefault(os.path.basename(p), []).append(p)
    base = os.path.expanduser(text(w.get("path")) or ".")
    if w.get("name"):
        if text(w["name"]) not in have:
            print("download: nothing named", w["name"])
            return False
        todo = [(p, base) for p in have[text(w["name"])]]
    else:
        pat = text(w.get("pattern")) or "*"
        todo = [(p, base if truthy(w.get("merge-multiple")) else os.path.join(base, n)) for n, ps in have.items() if fnmatch.fnmatch(n, pat) for p in ps]
    for p, d in todo:
        for root, _, files in os.walk(p):   # not copytree: it also tries to change the owner's settings of a folder like /tmp
            to = os.path.normpath(os.path.join(d, os.path.relpath(root, p)))
            os.makedirs(to, exist_ok=True)
            for n in files:
                shutil.copy2(os.path.join(root, n), os.path.join(to, n))
        print("download:", os.path.basename(p), "->", d)
    return True


def fix_key(st):
    """A key made from an empty secret is an empty file: put the throwaway key there."""
    k = "app/app.keystore"
    if os.path.isdir("app") and (not os.path.exists(k) or os.path.getsize(k) == 0):
        shutil.copy("/tmp/fallback.keystore", k)


def skip(st, what, why):
    st["skipped"].append({"what": what, "why": why})
    print(f"::notice title=لم تعمل::{st['x']['slug']}: {what} ({why})")


def peer_build(st, P):
    """مِداد asks رسائلي for the code, and رسائلي answers only a keyboard signed with مِداد's own key.
    So the same published version of رسائلي is built again from its tag, for the emulator only, trusting this run's throwaway key."""
    conf = P["conf"]["peer"]
    url = json.load(open(conf["json"]))["url"]
    tag = url.split("/releases/download/")[1].split("/")[0]
    d = os.path.join(TMP, "peer")
    cmd = f"""set -e; git clone -q --depth 1 -b {tag} https://github.com/{os.environ['GITHUB_REPOSITORY']} {d}; cd {d}
f=$(grep -rl 'MIDAD_CERT *=' app/src/main/java | head -1); sed -i -E '/MIDAD_CERT *=/ s/"[0-9a-fA-F]{{64}}"/"{st['fp']}"/' "$f"; grep -c '{st['fp']}' "$f"
chmod +x gradlew; for i in 1 2 3; do ./gradlew --no-daemon -q assembleRelease && break; [ $i = 3 ] && exit 1; sleep 45; done
mkdir -p {ART}/_peer; cp app/build/outputs/apk/release/app-release.apk {ART}/_peer/{conf['file']}; ls -l {ART}/_peer"""
    code, tail = shell(["bash", "-c", cmd], shell_env(st, P, context(st, P)))
    if code:
        note_failure(st, "بناء رسائلي للاختبار المشترك", tail)
        st["failed"] = True


def step(st, P, s, i):
    """One step. Returns True when it is the emulator step and must run inside the action."""
    ctx = context(st, P)
    os.makedirs(MT, exist_ok=True)
    with open(os.path.join(MT, "log.txt"), "a") as f:
        f.write(STEP + "\n")
    st["log_from"] = log_lines()
    run, uses = s.get("run"), text(s.get("uses")).split("@")[0]
    name = text(fill(s.get("name"), ctx)) or uses or (run or "").strip().splitlines()[0][:70]
    ctx = context(st, P, fill(s.get("env") or {}, ctx))
    sid = s.get("id")
    if not cond(s.get("if"), ctx):
        if sid:
            st["steps"][sid] = {"outputs": {}, "outcome": "skipped", "conclusion": "skipped"}
        return False
    print(f"::group::{name}", flush=True)
    ok, tail, outs = True, [], {}
    try:
        if uses == "reactivecircus/android-emulator-runner":
            w = fill(s.get("with") or {}, ctx)
            if st["x"].get("api"):
                w["api-level"] = st["x"]["api"]
            st["emu"] = {"script": text(w.get("script")), "env": {k: text(v) for k, v in fill(s.get("env") or {}, ctx).items()}, "name": name, "id": sid}
            d = {"api-level": "", "target": "default", "arch": "x86", "profile": "", "cores": "2", "ram-size": "", "disk-size": "",
                 "emulator-boot-timeout": "600", "disable-animations": "true",
                 "emulator-options": "-no-window -gpu swiftshader_indirect -no-snapshot -noaudio -no-boot-anim"}
            output(emu="true", **{k.replace("-", "_"): text(w.get(k)) if w.get(k) not in (None, "") else v for k, v in d.items()})
            return True
        if uses.startswith("actions/upload-artifact"):
            ok = upload(fill(s.get("with") or {}, ctx))
        elif uses.startswith("actions/download-artifact"):
            ok = download(fill(s.get("with") or {}, ctx))
        elif PUBLISH.search(uses) or run and PUBLISH.search(run):
            print("left out: publishing")
        elif uses:
            print("done by the tool itself, or not needed here")
        elif GUARD.search(run):
            skip(st, name, W_GUARD)
        elif REALKEY.search(run) and not st["own_key"]:
            skip(st, name, W_REALKEY)
        else:
            peer = P["conf"].get("peer")
            if peer and "curl" in run and peer["file"] in run:
                have = glob.glob(os.path.join(IN, "art", "*", "_peer", peer["file"]))
                run = f'cp "{have[0]}" {peer["file"]} && ls -l {peer["file"]}' if have else "echo 'no test build of the other app'; exit 1"
            fix_key(st)
            f = {k: os.path.join(MT, k) for k in ("GITHUB_ENV", "GITHUB_OUTPUT", "GITHUB_PATH", "GITHUB_STEP_SUMMARY", "GITHUB_STATE")}
            for p in f.values():
                open(p, "w").close()
            sh = os.path.join(MT, "step.sh")
            open(sh, "w", encoding="utf8").write(fill(run, ctx))
            cmd = ["bash", "--noprofile", "--norc", "-eo", "pipefail", sh] if s.get("shell") == "bash" else ["bash", "-e", sh]
            t = s.get("timeout-minutes")
            for wait in (60, 150, 0):
                came = log_lines()
                code, tail = shell(cmd, {**shell_env(st, P, ctx), **f}, cwd=fill(s.get("working-directory"), ctx), timeout=float(t) * 60 if t else None)
                if not code or not refused(came):
                    break
                if wait:   # nothing was built or tested yet, so the same step may simply start again
                    print(f"library server refused the download: trying this step again after {wait} s", flush=True)
                    time.sleep(wait)
                else:
                    tail = ["تعذّر تنزيل مكتبات البناء من خادمها (ليس عيبًا في التطبيق). أعد التشغيل بعد قليل."] + tail
            ok = code == 0
            if os.path.exists(os.path.join(MT, "old.txt")):
                os.remove(os.path.join(MT, "old.txt"))
                skip(st, "تركيب النسخة الجديدة فوق المنشورة " + P["conf"]["old_apk"], W_REALKEY)
            st["env"].update(pairs(f["GITHUB_ENV"]))
            outs = pairs(f["GITHUB_OUTPUT"])
            st["path"] += [x for x in open(f["GITHUB_PATH"], encoding="utf8").read().split("\n") if x]
            st["ran"] += 1
            if not ok:
                print(f"exit code {code}")
    finally:
        print("::endgroup::", flush=True)
    finish_step(st, s, sid, name, ok, tail, outs)
    return False


def log_lines():
    p = os.path.join(MT, "log.txt")
    return open(p, encoding="utf8", errors="replace").read().count("\n") if os.path.exists(p) else 0


def refused(came):
    """Did the build stop only because a library server refused or was busy?"""
    p = os.path.join(MT, "log.txt")
    said = "\n".join(open(p, encoding="utf8", errors="replace").read().split("\n")[came:]) if os.path.exists(p) else ""
    return bool(re.search(r"Could not (GET|HEAD|resolve)", said) and re.search(r"Too Many Requests|Received status code (429|5\d\d)", said) and not re.search(r"There were failing tests|^DEVICE |Tests run", said, re.M))


def finish_step(st, s, sid, name, ok, tail, outs):
    c = counts()   # now, because a later step may clean the folder
    if len(c) >= len(st.get("count", "")):
        st["count"] = c
    soft = truthy(s.get("continue-on-error"))
    if sid:
        st["steps"][sid] = {"outputs": outs, "outcome": "success" if ok else "failure", "conclusion": "success" if ok or soft else "failure"}
    if not ok and not soft:
        print(f"::error title={st['x']['slug']}::فشلت الخطوة: {name}")
        note_failure(st, name, tail)
        st["failed"] = True


def pairs(path):
    out, lines, i = {}, open(path, encoding="utf8", errors="replace").read().split("\n"), 0
    while i < len(lines):
        l = lines[i]
        m = re.match(r"([^=\n]+?)<<(.+)$", l)
        if m and ("=" not in l or l.index("<<") < l.index("=")):
            j = i + 1
            while j < len(lines) and lines[j] != m.group(2):
                j += 1
            out[m.group(1)] = "\n".join(lines[i + 1:j])
            i = j
        elif "=" in l:
            k, v = l.split("=", 1)
            out[k] = v
        i += 1
    return out


def walk(st, P):
    steps = P["jobs"][st["x"]["job"]]["steps"]
    while st["at"] < len(steps):
        i = st["at"]
        if step(st, P, steps[i], i):
            save(st)
            return True
        st["at"] += 1
        save(st)
    return False


def pre():
    st, P = setup()
    job = P["jobs"][st["x"]["job"]]
    bad = [n for n, r in st["needs"].items() if r["result"] != "success" and n not in P["dropped"]]
    ctx = context(st, P)
    if bad and "always()" not in text(job.get("if")):
        st["blocked"] = "، ".join(bad)
        save(st)
        print("::warning::not run: an earlier part failed:", ", ".join(bad))
        return
    if job.get("if") is not None and not cond(job["if"], ctx):
        st["blocked"] = "شرط الجزء لم يتحقق"
        save(st)
        return
    if not walk(st, P):
        if st["x"]["job"] == P["conf"].get("peer", {}).get("job") and not st["failed"]:
            peer_build(st, P)
        st["at"] = 10 ** 6
        save(st)


def emu():
    """The script of the emulator step, line by line as the action does it."""
    st, P = load()
    e = st["emu"]
    ctx = context(st, P, e["env"])
    fix_key(st)
    f = {k: os.path.join(MT, "E" + k) for k in ("GITHUB_ENV", "GITHUB_OUTPUT", "GITHUB_PATH", "GITHUB_STEP_SUMMARY")}
    for p in f.values():
        open(p, "w").close()
    env = {**shell_env(st, P, ctx), **f}
    ok, tail = True, []
    for line in e["script"].splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        if REALKEY.search(line) and not st["own_key"]:
            skip(st, line[:80], W_REALKEY)
            continue
        print("+", line[:300], flush=True)
        code, tail = shell(["sh", "-c", line], env)
        if code:
            print(f"exit code {code}")
            ok = False
            break
    st["env"].update(pairs(f["GITHUB_ENV"]))
    st["emu"].update(done=True, ok=ok, tail=tail)
    st["ran"] += 1
    save(st)
    sys.exit(0 if ok else 1)


def counts():
    """How many tests ran, from the reports the app's own tools leave."""
    u = [0, 0]
    d = [0, 0]
    for p in glob.glob("**/build/test-results/**/*.xml", recursive=True) + glob.glob("**/androidTest-results/connected/**/*.xml", recursive=True):
        try:
            r = ET.parse(p).getroot()
        except ET.ParseError:
            continue
        for s in ([r] if r.tag == "testsuite" else r.iter("testsuite")):
            k = d if "androidTest-results" in p else u
            k[0] += int(s.get("tests") or 0)
            k[1] += int(s.get("failures") or 0) + int(s.get("errors") or 0)
    log = os.path.join(MT, "log.txt")
    t = open(log, encoding="utf8", errors="replace").read() if os.path.exists(log) else ""
    out = []
    if u[0]:
        out.append(f"اختبارات المنطق: {u[0]}، الفاشل منها {u[1]}")
    if d[0]:
        out.append(f"اختبارات الجهاز: {d[0]}، الفاشل منها {d[1]}")
    m = re.findall(r"^(\d+) passed, (\d+) failed", t, re.M)
    if m:
        out.append(f"فحوص: نجح {sum(int(a) for a, _ in m)}، فشل {sum(int(b) for _, b in m)}")
    else:
        # a later step may print the same result again: the count is that of the one step that shows the most
        def most(kind):
            return max((re.findall(kind, x, re.M) for x in t.split(STEP)), key=lambda x: sum(int(y if isinstance(y, str) and y.isdigit() else y[0] if isinstance(y, tuple) else 1) for y in x))

        n = most(r"^\s*OK \((\d+) tests?\)")
        if n and not d[0]:
            out.append(f"اختبارات الجهاز: {sum(map(int, n))} نجحت")
        dev = most(r"^DEVICE (\d+) tests, (\d+) passed, (\d+) failed")
        lines = most(r"^(PASS|FAIL)[: ]")
        if not n and not d[0] and (dev or lines):
            a, b = (sum(int(x[0]) for x in dev), sum(int(x[2]) for x in dev)) if dev else (len(lines), lines.count("FAIL"))
            out.append(f"اختبارات الجهاز: {a}، الفاشل منها {b}")
    return "؛ ".join(out)


def post():
    st, P = load()
    x = st["x"]
    if not st.get("blocked"):
        if "emu" in st and st["at"] < 10 ** 6:
            e, steps = st["emu"], P["jobs"][x["job"]]["steps"]
            ok = bool(e.get("done") and e["ok"])
            finish_step(st, steps[st["at"]], e["id"], e["name"], ok, e.get("tail") or ["لم يعمل المحاكي، أو توقف قبل أن تبدأ الاختبارات"], {})
            st["at"] += 1
            if walk(st, P):
                note_failure(st, "محاكٍ ثانٍ في الجزء نفسه", ["هذه الأداة تدعم محاكيًا واحدًا في كل جزء"])
                st["failed"] = True
    judge = P["conf"].get("verdict", {}).get(x["job"])
    if judge and st["ran"] and not st["failed"] and not st.get("blocked"):
        ctx = context(st, P)
        code, tail = shell(["bash", "-c", judge], shell_env(st, P, ctx))
        if code:
            st["failed"], st["log_from"] = True, 0
            note_failure(st, "نتيجة اختبارات الجهاز", tail or ["لم يكتب التطبيق سطر النجاح OK"])
    job = P["jobs"][x["job"]]
    status = "notrun" if st.get("blocked") else "failed" if st["failed"] else "passed" if st["ran"] else "notrun"
    outs = {}
    if status == "passed":
        outs = {k: text(v) for k, v in fill(job.get("outputs") or {}, context(st, P)).items()}
    os.makedirs(os.path.join(MT, "res"), exist_ok=True)
    r = {"slug": x["slug"], "job": x["job"], "status": status, "why": st.get("blocked") and f"سبقه جزء لم ينجح: {st['blocked']}" or "", "outputs": outs,
         "skipped": st["skipped"], "fail": st["fail"], "count": st.get("count", ""), "seconds": int(time.time() - st["t0"])}
    json.dump(r, open(os.path.join(MT, "res", "result.json"), "w", encoding="utf8"), ensure_ascii=False)
    print(f"{x['slug']}: {status} {r['count']}")
    if status != "passed":
        sys.exit(1)


# ---------------------------------------------------------------- summary
def summary():
    P = json.load(open(os.path.join(IN, "plan", "plan.json"), encoding="utf8"))
    res = {}
    for p in glob.glob(os.path.join(IN, "res", "**", "result.json"), recursive=True):
        r = json.load(open(p, encoding="utf8"))
        res[r["slug"]] = r
    good, bad, none = [], [], list(P["notrun"])
    for p in P["parts"]:
        r = res.get(p["slug"])
        if not r:
            none.append({"what": p["slug"], "why": "توقف الخادم أو أُلغي الجزء قبل النتيجة", "hard": True})
        elif r["status"] == "passed":
            good.append(r)
        elif r["status"] == "failed":
            bad.append(r)
        else:
            none.append({"what": p["slug"], "why": r["why"] or "لم تعمل فيه أي خطوة", "hard": True})
        if r:
            none += [{"what": f"{p['slug']}: {s['what']}", "why": s["why"]} for s in r["skipped"]]
            judge = P["conf"].get("judged_by", {}).get(p["job"])
            if judge and r["status"] == "passed" and res.get(judge, {}).get("status") != "passed":
                good.remove(r)
                none.append({"what": p["slug"], "why": f"نتيجته يحكم عليها الجزء {judge}، وهو لم ينجح"})
    hard = [n for n in none if n.get("hard")]
    done = not bad and not hard and good
    droid = {}
    for v in P.get("android", []):
        mine = [p["slug"] for p in P["parts"] if p.get("android") == v]
        got = [res[x]["status"] if x in res else "notrun" for x in mine]
        droid[v] = (got.count("passed"), got.count("failed"), got.count("notrun") + sum(n.get("android") == v for n in P["notrun"]))
    head = "نجح كل ما شُغّل" if done else "لم تنجح التجارب"
    line = f"app={P['app']} branch={P['ref']} version={P['version']} versionCode={P['code']} commit={P['sha'][:8]} passed={len(good)} failed={len(bad)} not_run={len(none)}"
    word = lambda c: "failed" if c[1] else "not_run" if c[2] or not c[0] else "passed"
    line += "".join(f" android{v}={word(c)}" for v, c in droid.items())
    md = [f"## {head}: {P['app']} {P['version']}", "", f"الفرع `{P['ref']}`، الالتزام `{P['sha'][:8]}`، رقم النسخة {P['code']}.", "",
          f"| نجح | فشل | لم يعمل |", "|---|---|---|", f"| {len(good)} | {len(bad)} | {len(none)} |", ""]
    tx = [head, "RESULT " + line, ""]
    if droid:
        ar = {"passed": "نجح", "failed": "فشل", "not_run": "لم يعمل كله"}
        md += ["### على كل نسخة أندرويد", "", "| أندرويد | النتيجة | نجح | فشل | لم يعمل |", "|---|---|---|---|---|",
               *[f"| {v} | {ar[word(c)]} | {c[0]} | {c[1]} | {c[2]} |" for v, c in droid.items()], ""]
        tx += ["== ANDROID", *[f"  Android {v}: {word(c)} (passed {c[0]}, failed {c[1]}, not run {c[2]})" for v, c in droid.items()], ""]
    for w in P["warn"]:
        md += [f"**تنبيه:** {w}", ""]
        tx += ["WARNING " + w, ""]
    if bad:
        md += ["### ما فشل", ""]
        tx += ["== FAILED"]
        for r in bad:
            f = r["fail"] or {"step": "؟", "tail": []}
            show = (f.get("said") or []) + ["..."] + f["tail"] if f.get("said") else f["tail"]
            md += [f"**{r['slug']}**: توقف في «{f['step']}». {r['count']}", "", "```", *[t.replace("```", "'''") for t in show], "```", ""]
            tx += [f"--- {r['slug']}: {f['step']} | {r['count']}", *["    " + t for t in show]]
        tx += [""]
    if none:
        md += ["### ما لم يعمل (لا يُحسب ناجحًا)", "", *[f"- **{n['what']}**: {n['why']}" for n in none], ""]
        tx += ["== NOT RUN (never counted as passed)", *[f"  {n['what']} | {n['why']}" for n in none], ""]
    if good:
        md += ["### ما نجح", "", *[f"- {r['slug']}" + (f": {r['count']}" if r["count"] else "") + f" ({r['seconds'] // 60} د)" for r in good], ""]
        tx += ["== PASSED", *[f"  {r['slug']} | {r['count']}" for r in good], ""]
    md += ["الاختبار على محاكيات فقط وبمفتاح توقيع مؤقت. لا يُنشر شيء من هنا، ولا يصلح أي ملف منه للتركيب على الهاتف."]
    open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf8").write("\n".join(md) + "\n")
    print("\n".join(tx))
    print(f"::{'notice' if done else 'error'} title=RESULT::{line}")
    os.makedirs("/tmp/summary", exist_ok=True)
    open("/tmp/summary/summary.md", "w", encoding="utf8").write("\n".join(md) + "\n")
    open("/tmp/summary/summary.txt", "w", encoding="utf8").write("\n".join(tx) + "\n")
    sys.exit(0 if done else 1)


if __name__ == "__main__":
    {"choose": choose, "plan": plan, "pre": pre, "emu": emu, "post": post, "summary": summary}[sys.argv[1]]()
