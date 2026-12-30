// The reports: one small line is written when a ride closes or money moves, and every report is a reading of those lines.
// Nothing here is ever changed later except the stars a rider gives, so the totals are always the sum of the lines.
import { dayKey, Err } from './engine.js';
const bad = (x, c) => { if (x) throw new Err(c); }, PAGE = 200, MOST = 60000, D = 1000;

// ---- writing: one line for the manager, and a copy under each real person it belongs to
function put(e, key, row, who) { e.s.put('e:' + key, row); for (const id of new Set(who)) if (id) e.s.put(`y:${id}:${key}`, row); }
export function rideLine(e, x) {
  const t = x.tend, r = e.u(x.rider), d = x.driver && e.u(x.driver), key = `${dayKey(t)}:${t}:${x.id}`; x.ek = key;
  put(e, key, { k: 'r', t, id: x.id, st: x.st, by: x.by, r: x.rider, d: x.driver || null, a: x.from.z || null, b: x.to.z || null, f: x.from.t.slice(0, 50), g: x.to.t.slice(0, 50), p: x.price || 0, c: x.fee || 0, l: x.tar ? 1 : 0, i: x.inter ? 1 : 0, v: d && d.bot ? 1 : 0, w: x.pay === 'wallet' ? 1 : 0 }, [!r.bot && r.id, d && !d.bot && d.id]);
}
export function rateLine(e, x) { if (!x.ek) return; for (const k of ['e:' + x.ek, `y:${x.rider}:${x.ek}`, `y:${x.driver}:${x.ek}`]) { const l = e.s.get(k); if (l) { l.n = x.rr; e.s.put(k, l); } } }
export function moneyLine(e, w, v, u, s = '', x) { const t = e.now(), key = `${dayKey(t)}:${t}:m${w}${u || ''}${s}`; put(e, key, { k: 'm', t, w, v, u: u || null, s, ...x }, [u]); }
// a deleted person: his own copies go, and the places he wrote become the names of their zones
export function forget(e, uid) { for (const [k, l] of e.s.span(`y:${uid}:`, `y:${uid};`)) { e.s.del(k); if (l.k !== 'r' || l.r !== uid) continue; const n = z => e.cfg.zones.find(q => q.id === z)?.name || 'مكان', key = k.slice(uid.length + 3); for (const q of ['e:' + key, l.d && `y:${l.d}:${key}`]) { const m = q && e.s.get(q); if (m) { m.f = n(m.a); m.g = n(m.b); e.s.put(q, m); } } } }

// ---- reading
export function history(e, u, side, at, size = 20) {
  for (let lim = 120; ; lim *= 4) { const raw = e.s.range(`y:${u.id}:`, { rev: true, limit: lim }), l = raw.map(q => q[1]).filter(l => l.k === 'r' && l[side] === u.id); if (l.length <= at + size && raw.length === lim && lim < 40000) continue;
    return { rows: l.slice(at, at + size).map(x => { const o = e.u(side === 'r' ? x.d : x.r); return { id: x.id, t: x.t, st: x.st, by: x.by, f: x.f, g: x.g, p: x.p, i: x.i, who: o ? String(o.name).split(' ')[0] : '' }; }), more: l.length > at + size }; }
}
const DAY = /^20\d\d-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/;
const add = (m, k, f) => { let g = m.get(k); if (!g) m.set(k, g = f()); return g; }, big = (a, k) => a.sort((x, y) => y[k] - x[k] || y.n - x.n);
export function report(e, a, me) {
  const from = String(a.from), to = String(a.to); bad(!DAY.test(from) || !DAY.test(to) || from > to || (Date.parse(to) - Date.parse(from)) / 864e5 > 366, 'dates');
  const kind = me ? me.kind : String(a.kind), uid = me ? me.id : a.u ? String(a.u) : null, one = kind === 'd' || kind === 'r'; bad(one && !uid, 'gone'); const zs = e.cfg.zones, zn = z => zs.find(q => q.id === z)?.name || (z ? 'منطقة أُزيلت' : 'خارج المناطق'), who = new Map(), U = id => id ? add(who, id, () => e.u(id) || { name: 'حساب محذوف' }) : null, nm = id => U(id)?.name || '';
  const L = kind === 'cmp' ? [] : e.s.span(one ? `y:${uid}:${from}` : 'e:' + from, one ? `y:${uid}:${to}~` : `e:${to}~`, MOST).map(q => q[1]); bad(L.length >= MOST, 'long'); L.reverse();
  const rides = L.filter(l => l.k === 'r'), done = rides.filter(l => l.st === 'done'), cash = L.filter(l => l.k === 'm'), sum = (l, f) => l.reduce((s, x) => s + f(x), 0), P = l => l.p * D;
  const ride = l => ({ id: l.id, t: l.t, st: l.st, by: l.by, f: l.f, g: l.g, z: zn(l.a), r: nm(l.r), d: nm(l.d), p: P(l), c: l.c, n: l.n || null, i: l.i, v: l.v, w: l.w || 0 }), fee = l => ({ t: l.t, w: 'fee', u: nm(l.d), v: -l.c, s: `${l.f} إلى ${l.g}` }), mv = l => ({ t: l.t, w: l.w, u: nm(l.u), v: l.v, s: l.s, r: l.r || 0 }), wl = l => { const q = l.filter(x => x.w && x.st === 'done'); return { wn: q.length, wp: sum(q, P), wc: sum(q, x => x.c) }; };
  const M = w => sum(cash.filter(l => l.w === w), l => l.v), money = () => { const m = { cash: M('cash'), bank: M('bank'), sale: M('sale'), back: M('back'), void: M('void'), card: M('card'), pay: M('out') + M('outb'), draw: 0, fee: sum(done, l => l.c) }; m.in = m.cash + m.bank + m.sale; m.out = m.back + m.void + m.pay; m.net = m.in + m.out; return m; };
  const areas = l => { const m = new Map(); for (const x of l) { const g = add(m, x.a, () => ({ name: zn(x.a), n: 0, done: 0, p: 0, c: 0 })); g.n++; if (x.st === 'done') { g.done++; g.p += P(x); g.c += x.c; } } return big([...m.values()], 'done'); };
  const mine = l => ({ n: l.length, done: l.filter(x => x.st === 'done').length, cx: l.filter(x => x.st === 'cancelled').length, exp: l.filter(x => x.st === 'expired').length, unpaid: l.filter(x => x.st === 'unpaid').length, p: sum(l.filter(x => x.st === 'done'), P), c: sum(l, x => x.c), ...wl(l) });
  const stars = l => { const r = l.filter(x => x.n); return { rated: r.length, rate: r.length ? Math.round(sum(r, x => x.n) / r.length * 10) / 10 : null }; };
  let s, rows;
  if (kind === 'rides') { s = { ...mine(rides), areas: areas(rides) }; rows = rides.map(ride); }
  else if (kind === 'rev') { const m = new Map(); for (const x of done) { const g = add(m, x.d, () => ({ u: x.d, name: nm(x.d), n: 0, p: 0, c: 0 })); g.n++; g.p += P(x); g.c += x.c; } s = { c: sum(done, l => l.c), n: done.length, free: done.filter(l => !l.c).length, p: sum(done, P), top: M('cash') + M('bank') + M('card'), ...wl(done), areas: big(areas(done), 'c'), drivers: big([...m.values()], 'c') }; rows = done.map(ride); }
  else if (kind === 'money') { s = money(); rows = [...cash.map(mv), ...done.filter(l => l.c).map(fee)].sort((x, y) => y.t - x.t); }
  else if (kind === 'drivers' || kind === 'riders') {
    const dr = kind === 'drivers', m = new Map(), all = e.s.range('u:').map(q => q[1]).filter(u => !u.bot && !u.gone && (dr ? u.d && u.d.st !== 'new' : true)); for (const u of all) m.set(u.id, []); for (const x of rides) { const id = dr ? x.d : x.r; if (id) add(m, id, () => []).push(x); }
    rows = [...m].map(([id, l]) => { const u = U(id), o = { u: id, name: u.name, bot: u.bot ? 1 : 0, ...mine(l) }; if (dr) { const T = cash.filter(q => q.u === id && !q.r); Object.assign(o, stars(l), { late: l.filter(x => x.st === 'cancelled' && x.by === 'driver' && x.l).length, mine: l.filter(x => x.st === 'cancelled' && x.by === 'driver').length, top: sum(T.filter(q => ['cash', 'bank', 'card'].includes(q.w)), q => q.v), bal: u.d ? u.d.bal : 0, car: u.d ? u.d.car : '', st: u.d ? u.d.st : 'gone' }); } else o.neu = u.at && dayKey(u.at) >= from && dayKey(u.at) <= to ? 1 : 0; return o; });
    big(rows, 'done'); s = { all: all.length, act: rows.filter(r => r.done).length, done: sum(rows, r => r.done), p: sum(rows, r => r.p), cx: sum(rows, r => r.cx), exp: sum(rows, r => r.exp), unpaid: sum(rows, r => r.unpaid) }; if (dr) Object.assign(s, { c: sum(rows, r => r.c), top: sum(rows, r => r.top), mine: sum(rows, r => r.mine), late: sum(rows, r => r.late) }); else s.neu = sum(rows, r => r.neu);
  } else if (kind === 'acc') { bad(!!me, 'auth'); const all = e.s.span(`lm:${from}`, `lm:${to}~`, MOST).map(q => q[1]).reverse(), w = String(a.w || ''), S = f => sum(all.filter(f), l => l.amt); bad(all.length >= MOST, 'long');
    s = { bal: e.money().acc, owed: e.money().owed, fee: S(l => l.kind === 'fee'), wal: S(l => l.kind === 'fee' && l.w), cash: S(l => l.kind === 'fee' && !l.w), draw: S(l => l.kind === 'draw'), disc: S(l => l.kind === 'disc'), n: all.filter(l => l.kind === 'fee').length }; s.net = s.fee + s.draw + s.disc;
    rows = all.filter(l => !w || (w === 'wal' ? l.kind === 'fee' && l.w : w === 'cash' ? l.kind === 'fee' && !l.w : l.kind !== 'fee')).map(l => ({ t: l.t, w: l.kind, m: l.w ? 1 : 0, u: l.d ? nm(l.d) : '', r: l.r ? nm(l.r) : '', s: l.text, v: l.amt, bal: l.bal, id: l.ref || null })); }
  else if (kind === 'cmp') { rows = cmps(e, from, to, nm); s = { n: rows.length, open: rows.filter(r => r.st === 'open').length, back: sum(rows, r => r.v || 0) * D, kinds: ['cmp', 'unpaid', 'lost', 'wrong', 'sos'].map(k => ({ k, n: rows.filter(r => r.kind === k).length })) }; }
  else if (kind === 'all') { const c = cmps(e, from, to, nm); return { from, to, kind, sum: { rides: rides.length, done: done.length, c: sum(done, l => l.c), net: money().net, drivers: new Set(done.map(l => l.d)).size, riders: new Set(done.map(l => l.r)).size, cmp: c.length }, rows: [], total: 0 }; }
  else if (kind === 'd') { const l = rides.filter(x => x.d === uid), T = cash.filter(q => q.u === uid), W = (...w) => sum(T.filter(q => w.includes(q.w)), q => q.v); s = { ...mine(l), ...stars(l), top: sum(T.filter(q => ['cash', 'bank', 'card'].includes(q.w) && !q.r), q => q.v), back: sum(T.filter(q => q.w === 'back' && !q.r), q => q.v), pay: W('out', 'outb'), mine: l.filter(x => x.st === 'cancelled' && x.by === 'driver').length, areas: areas(l) }; rows = [...l.map(ride), ...T.filter(q => !q.r).map(q => ({ ...mv(q), m: 1 }))].sort((x, y) => y.t - x.t); }
  else if (kind === 'r') { const l = rides.filter(x => x.r === uid); s = { ...mine(l) }; delete s.c; rows = l.map(x => { const q = ride(x); delete q.c; return q; }); }
  else bad(true, 'op'); if (me) for (const r of rows) if (kind === 'd') delete r.n;   // which rider gave how many stars is not his to see, only his average
  const size = Math.min(2500, Math.max(1, +a.size || PAGE)), at = Math.max(0, +a.at || 0); return { from, to, kind, name: one ? nm(uid) : null, sum: s, rows: rows.slice(at, at + size), total: rows.length };
}
/** the wallet's own statement: every movement between two dates, with what each ride added, what was taken from it and at which rate, and the balance after it */
export function statement(e, a, u, side) {
  const from = String(a.from), to = String(a.to); bad(!DAY.test(from) || !DAY.test(to) || from > to, 'dates'); const all = e.s.range(`${side === 'd' ? 'l' : 'lw'}:${u.id}:`).map(([k, l]) => ({ ...l, i: k.split(':')[2] })), L = all.filter(l => dayKey(l.t) >= from && dayKey(l.t) <= to), S = (f, g) => L.filter(f).reduce((s, l) => s + g(l), 0), amt = l => l.amt, ride = l => ['ride', 'fee'].includes(l.kind), before = all.filter(l => dayKey(l.t) < from).at(-1);
  const s = { n: L.filter(ride).length, f: S(ride, l => l.f || 0), c: S(l => l.kind === 'fee' || l.c, l => l.c ?? -l.amt), cash: S(l => l.kind === 'fee', l => l.f || 0), top: S(l => ['card', 'top'].includes(l.kind), amt), out: S(l => ['out', 'outb', 'back'].includes(l.kind), amt), ref: S(l => l.kind === 'ref', amt), paid: side === 'r' ? -S(l => l.kind === 'ride', amt) : 0, b0: before ? before.bal : 0, b1: L.length ? L.at(-1).bal : before ? before.bal : 0 }; s.net = s.f - s.c;
  const size = Math.min(2500, Math.max(1, +a.size || PAGE)), at = Math.max(0, +a.at || 0), rows = L.reverse(); return { from, to, kind: 'st', side, sum: s, rows: rows.slice(at, at + size), total: rows.length };
}
const cmps = (e, from, to, nm) => e.s.range('x:', { rev: true }).map(q => q[1]).filter(c => dayKey(c.t) >= from && dayKey(c.t) <= to).map(c => { const x = e.t(c.trip); return { id: c.id, t: c.t, kind: c.kind, by: nm(c.by), text: c.text, st: c.st, how: c.how || null, v: c.v || 0, f: x.from.t, g: x.to.t, r: nm(x.rider), d: nm(x.driver) }; });
