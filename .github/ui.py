# ui.py <dump.xml> <text-or-id-regex>  -> prints "x y" of first matching clickable node
import re, sys, xml.etree.ElementTree as ET
t = ET.parse(sys.argv[1]); pat = re.compile(sys.argv[2])
for n in t.iter('node'):
    key = (n.get('text') or '') + '|' + (n.get('resource-id') or '') + '|' + (n.get('content-desc') or '')
    if pat.search(key):
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
