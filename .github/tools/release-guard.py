#!/usr/bin/env python3
"""قبل نشر أي نسخة: لازم تنزل فوق النسخة اللي قبلها — نفس مفتاح التوقيع ورقم إصدار (versionCode) أعلى.
الاستعمال: release-guard.py <بادئة الوسم مثل muawid-v> <ملف APK الجديد>"""
import sys, struct, hashlib, zipfile, zlib, json, subprocess, os, tempfile

def cert(path):
    d = open(path, 'rb').read()
    e = d.rfind(b'PK\x05\x06'); cd = struct.unpack('<I', d[e+16:e+20])[0]
    assert d[cd-16:cd] == b'APK Sig Block 42', 'ما فيش توقيع v2/v3'
    size = struct.unpack('<Q', d[cd-24:cd-16])[0]; p = cd-size-8+8
    while p < cd-24:
        ln = struct.unpack('<Q', d[p:p+8])[0]; i = struct.unpack('<I', d[p+8:p+12])[0]; v = d[p+12:p+8+ln]
        if i in (0x7109871a, 0xf05368c0):
            def lp(b, o): l = struct.unpack('<I', b[o:o+4])[0]; return b[o+4:o+4+l], o+4+l
            signers, _ = lp(v, 0); s, _ = lp(signers, 0); sd, _ = lp(s, 0); dig, o = lp(sd, 0); cs, o = lp(sd, o); c, _ = lp(cs, 0)
            return hashlib.sha256(c).hexdigest()
        p += 8+ln
    raise SystemExit('ما لقيتش الشهادة')

def axml(d):
    pos = 8; strings=[]; resmap=[]; out={}
    while pos < len(d):
        ty, hs, sz = struct.unpack('<HHI', d[pos:pos+8])
        if sz == 0: break
        if ty == 0x0001:
            n, ns, flags, so, sso = struct.unpack('<IIIII', d[pos+8:pos+28])
            utf8 = flags & 0x100
            offs = struct.unpack('<%dI'%n, d[pos+28:pos+28+4*n])
            base = pos+so
            for o in offs:
                p = base+o
                if utf8:
                    l = d[p]; p+=1
                    if l & 0x80: p+=1
                    l2 = d[p]; p+=1
                    if l2 & 0x80: l2 = ((l2&0x7f)<<8)|d[p]; p+=1
                    strings.append(d[p:p+l2].decode('utf8','replace'))
                else:
                    l = struct.unpack('<H', d[p:p+2])[0]; p+=2
                    if l & 0x8000: l = ((l&0x7fff)<<16)|struct.unpack('<H', d[p:p+2])[0]; p+=2
                    strings.append(d[p:p+2*l].decode('utf16','replace'))
        elif ty == 0x0180:
            resmap = list(struct.unpack('<%dI'%((sz-8)//4), d[pos+8:pos+sz]))
        elif ty == 0x0102:
            name_i = struct.unpack('<I', d[pos+20:pos+24])[0]
            astart, asize, acount = struct.unpack('<HHH', d[pos+24:pos+30])
            tag = strings[name_i] if name_i < len(strings) else ''
            for k in range(acount):
                a = pos+16+astart+k*asize
                ns, nm, raw, vsize, _, vtype, vdata = struct.unpack('<IIIHBBI', d[a:a+20])
                rid = resmap[nm] if nm < len(resmap) else None
                aname = strings[nm] if nm < len(strings) else ''
                val = strings[raw] if raw != 0xffffffff and raw < len(strings) else (vdata if vtype in (0x10,0x11) else (strings[vdata] if vtype==3 and vdata<len(strings) else vdata))
                if tag == 'manifest':
                    if rid == 0x0101021b: out['vc'] = val
                    elif rid == 0x0101021c: out['vn'] = val
                    elif aname == 'package': out['pkg'] = val
                if tag == 'uses-sdk' and rid == 0x0101020c: out['min'] = val
            if tag not in ('manifest','uses-sdk') and 'pkg' in out and 'min' in out: break
        pos += sz
    return out


def manifest(path):
    return axml(zipfile.ZipFile(path).read('AndroidManifest.xml'))

def main():
    prefix, new = sys.argv[1], sys.argv[2]
    repo = os.environ['GITHUB_REPOSITORY']
    m = manifest(new); c = cert(new)
    # كل صفحة (100 نسخة) تطلع مصفوفة في سطر وحدها: نقروهن سطر سطر ونجمعوهن
    out = subprocess.run(['gh', 'api', f'repos/{repo}/releases?per_page=100', '--paginate', '--jq',
        '[.[] | {tag: .tag_name, at: .created_at, apk: ([.assets[] | select(.name|endswith(".apk")) | .name][0]), id: ([.assets[] | select(.name|endswith(".apk")) | .id][0])}]'],
        capture_output=True, text=True, check=True).stdout
    tags = [t for line in out.splitlines() if line.strip() for t in json.loads(line)]
    mine = f"{prefix}{m['vn']}"
    prev = sorted([t for t in tags if t['tag'].startswith(prefix) and t['tag'] != mine and t['apk']], key=lambda t: t['at'])
    print(f"الجديدة: {m.get('pkg')} {m['vn']} (versionCode {m['vc']}) المفتاح {c[:16]}")
    if not prev:
        print('أول نسخة، ما فيش قبلها.'); return
    last = prev[-1]
    with tempfile.TemporaryDirectory() as d:
        old = os.path.join(d, last['apk'])
        with open(old, 'wb') as f:
            subprocess.run(['gh', 'api', '-H', 'Accept: application/octet-stream', f"repos/{repo}/releases/assets/{last['id']}"],
                           stdout=f, check=True)
        om = manifest(old); oc = cert(old)
    print(f"اللي قبلها: {last['tag']} (versionCode {om['vc']}) المفتاح {oc[:16]}")
    bad = []
    if om.get('pkg') != m.get('pkg'): bad.append('اسم الحزمة تغيّر')
    if oc != c: bad.append('مفتاح التوقيع تغيّر: ما تنزلش فوق القديمة، لازم حذف')
    if int(m['vc']) <= int(om['vc']): bad.append('رقم الإصدار مش أعلى من اللي قبلها')
    if bad:
        print('::error::' + ' / '.join(bad)); sys.exit(1)
    print('تمام: نفس المفتاح ورقم أعلى، تنزل فوق القديمة.')

main()
