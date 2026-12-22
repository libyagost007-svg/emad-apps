#!/usr/bin/env python3
"""
اختبارات جسر قبل أي نسخة: تشغّل الكود الحقيقي للتطبيق (منسوخ من المصدر وقت التشغيل)
بدون أندرويد، وتفحص الموارد. الاستعمال:  python3 checks/run_checks.py
للتحقق من fx.js داخل متصفح: ضع مسار Chrome في المتغير CHROME (اختياري).
"""
import os, re, sys, glob, shutil, subprocess, tempfile, xml.dom.minidom

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'app/src/main/java/ly/emad/cards')
RES = os.path.join(ROOT, 'app/src/main/res')
results = []


def ok(name, cond, detail=''):
    results.append((name, bool(cond), detail))


def read(p):
    return open(p, encoding='utf-8').read()


def block(src, header):
    """ينسخ تعريفًا كاملًا (دالة أو صنف) من المصدر بعدّ الأقواس."""
    i = src.index(header)
    j = src.index('{', i)
    depth = 0
    for k in range(j, len(src)):
        if src[k] == '{':
            depth += 1
        elif src[k] == '}':
            depth -= 1
            if depth == 0:
                return src[i:k + 1]
    raise ValueError(header)


# ------------------------------------------------------------ اختبارات جافا على الكود الحقيقي
def java_tests():
    tmp = tempfile.mkdtemp()
    pkg = os.path.join(tmp, 'ly/emad/cards')
    os.makedirs(pkg)
    shutil.copy(os.path.join(SRC, 'Order.java'), pkg)
    tx = read(os.path.join(SRC, 'TxList.java'))
    open(os.path.join(pkg, 'TxList.java'), 'w', encoding='utf-8').write(
        'package ly.emad.cards;\nimport java.util.*;\nimport java.util.regex.*;\nfinal class TxList {\n'
        + block(tx, 'static final class Tx') + '\n' + block(tx, 'static List<Tx> parse(') + '\n}\n')
    store = read(os.path.join(SRC, 'Store.java'))
    consts = re.findall(r'static final int (WAIT_\w+) = (\d+);', store)
    open(os.path.join(pkg, 'Store.java'), 'w', encoding='utf-8').write(
        'package ly.emad.cards;\nfinal class Store {\n' + ''.join(
            '    static final int %s = %s;\n' % c for c in consts) + '}\n')
    rr = read(os.path.join(SRC, 'ReplyReceiver.java'))
    open(os.path.join(pkg, 'ReplyReceiver.java'), 'w', encoding='utf-8').write(
        'package ly.emad.cards;\nfinal class ReplyReceiver {\n' + block(rr, 'static int kindOf(') + '\n}\n')
    fx = read(os.path.join(SRC, 'FxActivity.java'))
    open(os.path.join(pkg, 'FxOtp.java'), 'w', encoding='utf-8').write(
        'package ly.emad.cards;\nimport java.util.*;\nimport java.util.regex.*;\nfinal class FxOtp {\n'
        + block(fx, 'static String otpFrom(') + '\n}\n')
    # DeviceGuide.familyOf يعتمد على Build، فننسخ منطق الاكتشاف فقط لاختباره بخصائص وهمية
    dg = read(os.path.join(SRC, 'DeviceGuide.java'))
    open(os.path.join(pkg, 'DevFam.java'), 'w', encoding='utf-8').write(
        'package ly.emad.cards;\nimport java.util.*;\nfinal class DevFam {\n'
        + '  enum Family { SAMSUNG, XIAOMI, OPPO, VIVO, TRANSSION, HUAWEI, STOCK }\n'
        + '  interface Prop { String get(String key); }\n'
        + block(dg, 'static Family familyOf(').replace('Family.', 'Family.')
        + '\n  private static boolean nb(String s){return s!=null&&!s.trim().isEmpty();}\n'
        + '  private static String low(String s){return s==null?"":s.toLowerCase(java.util.Locale.ROOT);}\n'
        + '  private static boolean has(String s,String sub){return s!=null&&s.contains(sub);}\n'
        + '  private static boolean in(String s,String... o){for(String x:o)if(x.equals(s))return true;return false;}\n}\n')
    shutil.copy(os.path.join(ROOT, 'checks/java/AppTests.java'), pkg)
    out = os.path.join(tmp, 'out')
    c = subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out] + glob.glob(pkg + '/*.java'),
                       capture_output=True, text=True)
    if c.returncode != 0:
        ok('compile: java tests', False, c.stderr[-1500:])
        return
    r = subprocess.run(['java', '-cp', out, 'ly.emad.cards.AppTests'], capture_output=True, text=True)
    for line in r.stdout.splitlines():
        m = re.match(r'(PASS|FAIL) (.+?)(?: :: (.*))?$', line)
        if m:
            ok(m.group(2), m.group(1) == 'PASS', m.group(3) or '')
    if r.returncode != 0 and not any(not x[1] for x in results):
        ok('java tests ran', False, r.stderr[-800:])


# ------------------------------------------------------------ fx.js
def js_tests():
    js = os.path.join(ROOT, 'app/src/main/assets/fx.js')
    node = shutil.which('node')
    if node:
        r = subprocess.run([node, '-e', "new Function(require('fs').readFileSync(process.argv[1],'utf8'))", js],
                           capture_output=True, text=True)
        ok('fx.js: syntax', r.returncode == 0, r.stderr[-400:])
    chrome = os.environ.get('CHROME')
    if not chrome or not os.path.exists(chrome):
        print('   (skip) fx.js page tests: set CHROME to a Chrome binary to run them')
        return
    tmp = tempfile.mkdtemp()
    shutil.copy(js, tmp)
    head = ('<header><form action="/logout" method="post" onsubmit="event.preventDefault();log(\'LOGOUT\')">'
            '<button>تسجيل الخروج</button></form></header>')
    sub = 'onsubmit="event.preventDefault();log(\'otp-form\')"'
    cases = {
        'otp: confirm button in form': ('<main><form %s><input name="otp"><button type="submit">تأكيد الهوية</button></form></main>' % sub, 'otp-form'),
        'otp: other confirm word': ('<main><form %s><input name="otp"><button type="submit">تحقق</button></form></main>' % sub, 'otp-form'),
        'otp: unnamed submit button': ('<main><form %s><input name="otp"><button type="submit">Go</button></form></main>' % sub, 'otp-form'),
        'otp: no form, nearby button': ('<main><div><input id="otp"><button onclick="log(\'div-btn\')">متابعة</button></div></main>', 'div-btn'),
        'otp: never submits logout': ('<main><div><input name="otp"></div></main>', ''),
        'otp: ignores resend button': ('<main><form %s><input name="otp"><button type="button" onclick="log(\'RESEND\')">إعادة إرسال الرمز</button><button type="submit">تأكيد</button></form></main>' % sub, 'otp-form'),
    }
    for name, (body, want) in cases.items():
        page = os.path.join(tmp, 'p.html')
        open(page, 'w', encoding='utf-8').write(
            '<!DOCTYPE html><html><head><meta charset="utf-8"></head><body>' + head + body +
            '<script>window.Fx={state:function(){}};var L=[];function log(x){L.push(x);document.body.setAttribute("data-log",L.join(","))}</script>'
            '<script src="fx.js"></script><script>setTimeout(function(){fxOtpSubmit("12345");'
            'var e=document.querySelector("[name=otp]")||document.getElementById("otp");document.body.setAttribute("data-val",e.value)},100)</script></body></html>')
        r = subprocess.run([chrome, '--headless=new', '--no-sandbox', '--disable-gpu', '--allow-file-access-from-files',
                            '--virtual-time-budget=1500', '--dump-dom', 'file://' + page], capture_output=True, text=True, timeout=60)
        body_tag = (re.search(r'<body[^>]*>', r.stdout) or [''])[0]
        log = (re.search(r'data-log="([^"]*)"', body_tag) or [None, ''])[1]
        val = (re.search(r'data-val="([^"]*)"', body_tag) or [None, ''])[1]
        ok('fx.js ' + name, log == want and val == '12345', 'log=%r val=%r' % (log, val))


# ------------------------------------------------------------ الموارد
def resource_tests():
    bad = []
    for p in glob.glob(RES + '/**/*.xml', recursive=True):
        try:
            xml.dom.minidom.parse(p)
        except Exception as e:
            bad.append('%s: %s' % (os.path.relpath(p, ROOT), e))
    ok('resources: all XML well-formed', not bad, '; '.join(bad[:5]))

    def names(p):
        return set(re.findall(r'<string name="([^"]+)"', read(p)))
    ar, en = names(RES + '/values/strings.xml'), names(RES + '/values-en/strings.xml')
    ok('strings: every Arabic text has an English twin', not (ar - en), ', '.join(sorted(ar - en)))
    java = ''.join(read(p) for p in glob.glob(SRC + '/*.java'))
    java = re.sub(r'android\.R\.\w+\.\w+', '', java)  # موارد أندرويد نفسه مش من التطبيق
    used = set(re.findall(r'R\.string\.(\w+)', java))
    ok('strings: every R.string used exists', not (used - ar), ', '.join(sorted(used - ar)))
    raws = {os.path.splitext(os.path.basename(p))[0] for p in glob.glob(RES + '/raw/*')}
    used = set(re.findall(r'R\.raw\.(\w+)', java))
    ok('sounds: every R.raw used exists', not (used - raws), ', '.join(sorted(used - raws)))
    ids = set()
    for p in glob.glob(RES + '/**/*.xml', recursive=True):
        ids |= set(re.findall(r'@\+id/(\w+)', read(p)))
        ids |= set(re.findall(r'<item[^>]*name="(\w+)"[^>]*type="id"|<item[^>]*type="id"[^>]*name="(\w+)"', read(p)) and
                   [x for t in re.findall(r'<item[^>]*name="(\w+)"[^>]*type="id"|<item[^>]*type="id"[^>]*name="(\w+)"', read(p)) for x in t if x])
    used = set(re.findall(r'R\.id\.(\w+)', java))
    ok('views: every R.id used exists in a layout', not (used - ids), ', '.join(sorted(used - ids)))
    draw = {os.path.splitext(os.path.basename(p))[0] for p in glob.glob(RES + '/drawable*/*')}
    used = set(re.findall(r'R\.drawable\.(\w+)', java))
    ok('images: every R.drawable used exists', not (used - draw), ', '.join(sorted(used - draw)))
    lay = read(RES + '/layout/activity_main.xml')
    for cls in set(re.findall(r'<ly\.emad\.cards\.(\w+)', lay)):
        ok('custom view exists: ' + cls, os.path.exists(os.path.join(SRC, cls + '.java')))


java_tests()
js_tests()
resource_tests()
fails = [r for r in results if not r[1]]
for name, good, detail in results:
    print(('PASS ' if good else 'FAIL ') + name + ('' if good or not detail else '  ->  ' + detail))
print('\n%d checks, %d failed' % (len(results), len(fails)))
sys.exit(1 if fails else 0)
