#!/usr/bin/env python3
"""Builds the app's own map from OpenStreetMap data (ODbL, (c) OpenStreetMap contributors).
  map.py libya.osm.pbf out/   ->  map.json (roads, areas, names), places.json (settled places near Al Abyar), report.txt"""
import sys, json, math, heapq, collections, re
import osmium
src, out = sys.argv[1], sys.argv[2]
HOME = (32.18889, 20.59667)
NEAR = (32.00, 20.25, 32.40, 20.86)      # every street
MARJ = (32.43, 20.76, 32.56, 20.96)      # every street
WIDE = (31.95, 19.95, 32.62, 21.02)      # main roads
CLS = {'motorway':0,'trunk':0,'primary':1,'secondary':2,'tertiary':3,'unclassified':4,'residential':5,'living_street':5,'service':6,'track':7,
       'motorway_link':0,'trunk_link':0,'primary_link':1,'secondary_link':2,'tertiary_link':3,'road':4}
def inb(b, la, lo): return b[0] <= la <= b[2] and b[1] <= lo <= b[3]
def dist(a, b):
    x = math.radians(b[1]-a[1])*math.cos(math.radians((a[0]+b[0])/2)); y = math.radians(b[0]-a[0]); return 6371008*math.hypot(x, y)
def nm(t): return t.get('name:ar') or t.get('name') or ''
ways, areas, places, pois, odd, blds = [], [], [], [], [], []
PL = {'city','town','village','hamlet','suburb','neighbourhood','quarter','locality','isolated_dwelling','farm'}
SQ = re.compile(r'سقف|asq|isq|sqaf|sgaf|sakf|askaf|eskaf|iskaf|اصقف|صقف|سكف', re.I)
class H(osmium.SimpleHandler):
    def node(s, n):
        t = n.tags
        if not t: return
        la, lo = n.location.lat, n.location.lon
        alln = ' | '.join(v for k, v in t if 'name' in k)
        if alln and SQ.search(alln) and inb((30.5,19.5,33.2,23.5), la, lo): odd.append(('node', n.id, la, lo, dict((k,v) for k,v in t)))
        if not inb(WIDE, la, lo): return
        if t.get('place') in PL and nm(t): places.append((t['place'], nm(t), t.get('name:en') or '', la, lo, alln))
        elif nm(t) and any(k in t for k in ('amenity','shop','office','tourism','leisure','healthcare','building','landmark','man_made')): pois.append((kind(t), nm(t), la, lo))
    def way(s, w):
        t = w.tags
        try: pts = [(n.ref, n.location.lat, n.location.lon) for n in w.nodes]
        except osmium.InvalidLocationError: return
        if len(pts) < 2: return
        la = sum(p[1] for p in pts)/len(pts); lo = sum(p[2] for p in pts)/len(pts)
        alln = ' | '.join(v for k, v in t if 'name' in k)
        if alln and SQ.search(alln) and inb((30.5,19.5,33.2,23.5), la, lo): odd.append(('way', w.id, la, lo, dict((k,v) for k,v in t)))
        if not inb(WIDE, la, lo) and not any(inb(WIDE, p[1], p[2]) for p in pts): return
        h = t.get('highway')
        if h in CLS:
            near = any(inb(NEAR, p[1], p[2]) or inb(MARJ, p[1], p[2]) for p in pts)
            c = CLS[h]
            if c <= 3 or (near and c <= 7): ways.append((c, nm(t), 1 if t.get('oneway') in ('yes','1') else 0, pts))
        elif inb(NEAR, la, lo) or inb(MARJ, la, lo):
            if 'building' in t: blds.append((la, lo))
            k = {'residential':'r','industrial':'i','forest':'f','grass':'g','commercial':'i','cemetery':'g'}.get(t.get('landuse')) or {'water':'w','wood':'f','wetland':None}.get(t.get('natural')) or {'park':'g','pitch':'g','stadium':'g'}.get(t.get('leisure')) or {'school':'s','hospital':'h','university':'s','college':'s'}.get(t.get('amenity'))
            if k and pts[0][0] == pts[-1][0]: areas.append((k, nm(t), pts))
        if nm(t) and h is None and any(k in t for k in ('amenity','shop','office','tourism','leisure','healthcare','building','man_made')): pois.append((kind(t), nm(t), la, lo))
        if t.get('place') in PL and nm(t): places.append((t['place'], nm(t), t.get('name:en') or '', la, lo, alln))
def kind(t):
    a = t.get('amenity') or ''
    if a in ('hospital','clinic','doctors','pharmacy') or 'healthcare' in t: return 'health'
    if a in ('school','university','college','kindergarten'): return 'school'
    if a == 'place_of_worship': return 'mosque'
    if a in ('bank','atm'): return 'bank'
    if a == 'fuel': return 'fuel'
    if a in ('restaurant','cafe','fast_food'): return 'food'
    if 'shop' in t or a == 'marketplace': return 'shop'
    if t.get('leisure'): return 'sport'
    return 'pin'
H().apply_file(src, locations=True)
# ---- graph
use = collections.Counter()
for w in ways:
    for p in w[3]: use[p[0]] += 1
    use[w[3][0][0]] += 1; use[w[3][-1][0]] += 1
def simplify(p, eps=3.0):
    if len(p) < 3: return p
    a, b = p[0], p[-1]; kx = math.cos(math.radians(a[1]))*111320; ky = 110574
    ax, ay = 0, 0; bx, by = (b[2]-a[2])*kx, (b[1]-a[1])*ky; L = math.hypot(bx, by); m, mi = -1, 0
    for i in range(1, len(p)-1):
        x, y = (p[i][2]-a[2])*kx, (p[i][1]-a[1])*ky
        d = math.hypot(x, y) if L == 0 else (abs(by*x-bx*y)/L)
        if d > m: m, mi = d, i
    return simplify(p[:mi+1], eps)[:-1]+simplify(p[mi:], eps) if m > eps else [a, b]
sw = []
for c, n, o, pts in ways:
    seg, cur = [], [pts[0]]
    for p in pts[1:]:
        cur.append(p)
        if use[p[0]] > 1: s = simplify(cur); seg += s if not seg else s[1:]; cur = [p]
    if len(cur) > 1: s = simplify(cur); seg += s if not seg else s[1:]
    sw.append((c, n, o, seg))
adj = collections.defaultdict(list); pos = {}
for c, n, o, pts in sw:
    for p in pts: pos[p[0]] = (p[1], p[2])
    for a, b in zip(pts, pts[1:]):
        d = dist((a[1], a[2]), (b[1], b[2])); adj[a[0]].append((b[0], d, c, n)); adj[b[0]].append((a[0], d, c, n))
start = min((k for k in pos), key=lambda k: dist(pos[k], HOME) + (0 if any(e[2] <= 5 for e in adj[k]) else 500))
D = {start: 0.0}; q = [(0.0, start)]
while q:
    d, u = heapq.heappop(q)
    if d > D.get(u, 1e18): continue
    for v, l, c, n in adj[u]:
        if d+l < D.get(v, 1e18): D[v] = d+l; heapq.heappush(q, (d+l, v))
def road_km(la, lo):
    k = min((k for k in D), key=lambda k: dist(pos[k], (la, lo))); return D[k]/1000, dist(pos[k], (la, lo))
mainpts = [(p[1], p[2], n, c) for c, n, o, pts in sw if c <= 3 for p in pts]
def main_road(la, lo):
    m = min(mainpts, key=lambda p: dist((p[0], p[1]), (la, lo))); return m[2] or f'(no name, class {m[3]})', round(dist((m[0], m[1]), (la, lo)))
# ---- built-up clusters: street length and buildings per 200 m cell
CE = 200.0; ky = 110574/CE; kx = 111320*math.cos(math.radians(HOME[0]))/CE
cell = lambda la, lo: (math.floor(la*ky), math.floor(lo*kx))
sl, bc = collections.Counter(), collections.Counter()
for c, n, o, pts in sw:
    if c not in (4, 5): continue
    for a, b in zip(pts, pts[1:]):
        d = dist((a[1], a[2]), (b[1], b[2])); k = max(1, int(d/50))
        for i in range(k): f = (i+.5)/k; sl[cell(a[1]+(b[1]-a[1])*f, a[2]+(b[2]-a[2])*f)] += d/k
for la, lo in blds: bc[cell(la, lo)] += 1
hot = {k for k in set(sl)|set(bc) if sl[k] >= 330 or bc[k] >= 12}
seen, cl = set(), []
for k in hot:
    if k in seen: continue
    st, comp = [k], []; seen.add(k)
    while st:
        u = st.pop(); comp.append(u)
        for dx in (-2,-1,0,1,2):
            for dy in (-2,-1,0,1,2):
                v = (u[0]+dx, u[1]+dy)
                if v in hot and v not in seen: seen.add(v); st.append(v)
    L = sum(sl[u] for u in comp); B = sum(bc[u] for u in comp)
    if L >= 1200 or B >= 40:
        la = sum((u[0]+.5)*(sl[u]+bc[u]*20) for u in comp)/sum(sl[u]+bc[u]*20 for u in comp)/ky; lo = sum((u[1]+.5)*(sl[u]+bc[u]*20) for u in comp)/sum(sl[u]+bc[u]*20 for u in comp)/kx
        r = max(dist((la, lo), ((u[0]+.5)/ky, (u[1]+.5)/kx)) for u in comp)+140
        cl.append(dict(lat=round(la, 5), lng=round(lo, 5), r=round(r), streets_km=round(L/1000, 1), buildings=B, cells=len(comp)))
rep = []
for c in cl:
    if not inb(NEAR, c['lat'], c['lng']): continue
    near = sorted((round(dist((c['lat'], c['lng']), (p[3], p[4]))), p[0], p[1], p[2]) for p in places)[:3]
    c['names'] = [n for n in near if n[0] <= c['r']+700]; c['road_km'], c['gap'] = [round(x, 1) for x in road_km(c['lat'], c['lng'])]
    c['road'], c['road_m'] = main_road(c['lat'], c['lng']); c['km'] = round(dist(HOME, (c['lat'], c['lng']))/1000, 1); rep.append(c)
rep.sort(key=lambda c: c['road_km'])
pl = []
for p in places:
    if inb(NEAR, p[3], p[4]):
        k, g = road_km(p[3], p[4]); r, m = main_road(p[3], p[4]); pl.append(dict(type=p[0], name=p[1], en=p[2], lat=round(p[3], 5), lng=round(p[4], 5), road_km=round(k, 1), gap_m=round(g), km=round(dist(HOME, (p[3], p[4]))/1000, 1), road=r, road_m=m, all=p[5]))
pl.sort(key=lambda p: p['road_km'])
json.dump(dict(clusters=rep, places=pl, spelled=odd), open(out+'/places.json', 'w'), ensure_ascii=False, indent=1)
# ---- the app's file
ids, N = {}, []
def nid(p):
    if p[0] not in ids: ids[p[0]] = len(N); N.append((round(p[1]*1e5), round(p[2]*1e5)))
    return ids[p[0]]
names, ni = [''], {'': 0}
def nn(s):
    if s not in ni: ni[s] = len(names); names.append(s)
    return ni[s]
W = [[c, nn(n), o]+[nid(p) for p in pts] for c, n, o, pts in sorted(sw, key=lambda w: w[0])]
def deltas(v): o, l = [], 0
la = lo = 0; A, B = [], []
for a, b in N: A.append(a-la); B.append(b-lo); la, lo = a, b
AR = []
for k, n, pts in areas:
    s = simplify(pts[:-1]+[pts[0]] if len(pts) > 3 else pts, 6)
    if len(pts) > 8: h = len(pts)//2; s = simplify(pts[:h+1], 6)[:-1]+simplify(pts[h:], 6)
    f = []; a0 = b0 = 0
    for p in s: a, b = round(p[1]*1e5), round(p[2]*1e5); f += [a-a0, b-b0]; a0, b0 = a, b
    AR.append([k, n, f])
m = dict(v=1, src='(c) OpenStreetMap contributors, ODbL', la=A, lo=B, names=names, ways=W, areas=AR,
         places=[[p[0], p[1], round(p[3], 5), round(p[4], 5)] for p in places], pois=[[k, n, round(a, 5), round(b, 5)] for k, n, a, b in pois if inb(NEAR, a, b) or inb(MARJ, a, b)])
json.dump(m, open(out+'/map.json', 'w'), ensure_ascii=False, separators=(',', ':'))
with open(out+'/report.txt', 'w') as f:
    P = lambda *a: print(*a, file=f)
    c = collections.Counter(w[0] for w in ways); nmd = collections.Counter(w[0] for w in ways if w[1])
    P('ways by class', dict(c), 'named', dict(nmd)); P('nodes', len(N), 'areas', len(AR), 'pois', len(m['pois']), 'buildings', len(blds))
    P('POIS near'); [P(' ', *p) for p in m['pois']]
    P('CLUSTERS'); [P(' ', json.dumps(c, ensure_ascii=False)) for c in rep]
    P('PLACES'); [P(' ', json.dumps(c, ensure_ascii=False)) for c in pl]
    P('SPELLED'); [P(' ', json.dumps(c, ensure_ascii=False)) for c in odd]
