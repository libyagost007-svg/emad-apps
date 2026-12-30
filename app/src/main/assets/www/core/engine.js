// «دَرب» — the whole service in one place: requests, drivers' own prices, trips, commission, cards. Pure logic: no network, no clock of its own.
// The same file runs on the server (worker.js) and inside the phone for the one-phone trial, so both behave the same.
// Money is kept in thousandths of a dinar (whole numbers only).
import { sha } from './sha.js';
export const MIN = 60e3, HOUR = 60 * MIN, DAY = 24 * HOUR, TZ = 2 * HOUR;
export const T = { most: 10 * 60e3, wave2: 30e3, fast: 45e3, fwave: 15e3, offer: 60e3, open: 2 * MIN, noshow: 5 * MIN, away: 2.5 * MIN, autopay: 15 * MIN, notin: 2 * MIN, code: 10 * MIN, before: 30 * MIN, cardLock: HOUR, docs: 30 * DAY };
import { V as TERMS } from './terms.js'; import { outside, pieces } from './talk.js'; import { CALLS, NEARS } from './call.js';
import { history, rideLine, rateLine, moneyLine, forget, report, statement } from './reports.js'; import { WALLET, WCFG, VALS, trialCfg, sumLots, lyd } from './wallet.js';
export class Err extends Error { constructor(code, data) { super(code); this.code = code; this.data = data; } }
export const bad = (c, code, data) => { if (c) throw new Err(code, data); };
const ON = ['on', 'kept', 'ctr'];
// what an offer costs the rider all in all: its price, a quarter of a dinar for each minute of waiting, two dinars for each star missing (a new driver counts as 4.5)
const yearOk = (y, t) => Number.isInteger(y) && y >= 1980 && y <= new Date(t).getUTCFullYear() + 1;
const cost = o => o.p + o.eta / 4 + (5 - (o.rate ?? 4.5)) * 2;
const D = 1000; export const dinar = m => m / D;
/** دَرب's share of a fare, in whole dinars: the percent, rounded to the nearest dinar (half goes up), never less than one. No fractions (his word). */
export const share = (p, pct) => pct > 0 ? Math.max(1, Math.floor((p * pct + 50) / 100)) : 0;
export function meters(a, b) { const r = Math.PI / 180, x = (b.lng - a.lng) * r * Math.cos((a.lat + b.lat) / 2 * r), y = (b.lat - a.lat) * r; return 6371008 * Math.hypot(x, y); }
export const CFG0 = { callM: 500,
  // names as the map writes them (his word: «خلي اسامي زي ماهم»); `aka` = other spellings the search and typed names also find
  zones: [
    { id: 'abyar', name: 'الأبيار', aka: ['غوط الحصان', 'غوط الحسان'], lat: 32.1889, lng: 20.5967, r: 4700, open: true },
    { id: 'qabw', name: 'مزرعة البو قبو', aka: ['البو قبو', 'بوقبو'], lat: 32.1500, lng: 20.5667, r: 1500, open: false },
    { id: 'bumaryam', name: 'بومريم', aka: ['بو مريم', 'ابومريم'], lat: 32.1447, lng: 20.5065, r: 3000, open: false },
    { id: 'malitaniyah', name: 'المليطانية', aka: ['مليطانية'], lat: 32.2728, lng: 20.6475, r: 3500, open: false },
    { id: 'asqafah', name: 'اسقفة', aka: ['سقفة'], lat: null, lng: null, r: 0, open: false },
    { id: 'sultan', name: 'مزارع غوط السلطان', aka: ['غوط السلطان'], lat: 32.1178, lng: 20.5539, r: 2800, open: false },
    { id: 'mahyus', name: 'سيدي مهيوس', aka: ['سي مهيوس', 'مهيوس'], lat: 32.2468, lng: 20.7379, r: 3000, open: false },
    { id: 'jirah', name: 'قبر جيرة', aka: ['جيرة', 'قبرجيرة'], lat: 32.1331, lng: 20.4301, r: 3500, open: false },
    { id: 'marj', name: 'المرج', lat: 32.4922, lng: 20.8330, r: 9000, open: true, inter: true },
    { id: 'benghazi', name: 'بنغازي', lat: 32.1167, lng: 20.0667, r: 22000, open: true, inter: true } ],
  prices: { 'abyar|qabw': 10, 'abyar|bumaryam': 15, 'abyar|malitaniyah': 15, 'abyar|asqafah': 15, 'abyar|sultan': 15, 'abyar|mahyus': 20, 'abyar|jirah': 20, 'abyar|marj': 35, 'abyar|benghazi': 50 },
  inside: 10, outer: 25, minPct: 80, maxPct: 150, fee: 10, freeDays: 0, low: 5, inter: true, bots: false, phone: '', stage: 1 };
export const norm = s => String(s || '').normalize('NFKC').replace(/[\u064B-\u0652\u0640]/g, '').replace(/[أإآٱ]/g, 'ا').replace(/ى/g, 'ي').replace(/ة/g, 'ه').replace(/ؤ/g, 'و').replace(/ئ/g, 'ي').replace(/\s+/g, ' ').trim().toLowerCase();
export const digits = s => String(s || '').replace(/[٠-٩]/g, c => c.charCodeAt(0) - 1632).replace(/[۰-۹]/g, c => c.charCodeAt(0) - 1776);
export function phoneOf(s) { let p = digits(s).replace(/\D/g, ''); p = p.replace(/^(00)?218/, ''); if (p.length === 9 && p[0] === '9') p = '0' + p; return /^09[1-6]\d{7}$/.test(p) ? p : null; }
export const clean = (s, n = 80) => String(s ?? '').replace(/[\u0000-\u001f\u200e\u200f\u202a-\u202e\u2066-\u2069<>]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, n);
export const num = (x, a, b) => { x = Number(x); return Number.isFinite(x) && x >= a && x <= b ? x : null; };
export const dayKey = t => new Date(t + TZ).toISOString().slice(0, 10);
export const weekKey = t => { const d = Math.floor((t + TZ) / DAY); return String(Math.floor((d + 5) / 7)); };   // Saturday starts the week
const LOOK = ['sig', 'loc', 'notes', 'rides', 'ride', 'rep', 'm_rep', 'm_docs', 'm_batchview', 'lots', 'bankv', 'outv', 'outl', 'rcv', 'talk', 'moves', 'helps', 'm_outv', 'm_outl', 'm_rcv', 'm_talk'];   // answers that are only a look are not kept
const LIVE = ['go', 'arrived', 'ride', 'pay'];

export class Engine {
  constructor(store, { now, rnd, isUp, trial, key } = {}) {
    this.s = store; this.now = now || (() => Date.now()); this.isUp = isUp || (() => true);
    this.rnd = rnd || (n => crypto.getRandomValues(new Uint8Array(n))); this.dirty = new Set(); this.notes = []; this.locs = []; this.sigs = []; this.kick = [];
    this.key = key || null; const c0 = this.s.get('cfg'), c1 = { ...CFG0, ...WCFG }; if (!c0 || Object.keys(c1).some(k => !(k in c0))) this.s.put('cfg', { ...(trial && !(c0 && 'shops' in c0) ? trialCfg(c1) : c1), ...c0 }); if (c0 && 'cap' in c0) { const c = this.s.get('cfg'); delete c.cap; c.freeDays = 0; this.s.put('cfg', c); for (const [k, u] of this.s.range('u:')) if (u.d && u.d.freeUntil && !u.bot) { u.d.freeUntil = 0; this.s.put(k, u); } }
    if (!this.s.get('ix')) this.s.put('ix', { n: 1, open: [], live: [], booked: [], online: [], review: [], cmp: [], codes: [], asks: [], flags: [], botq: [], mgr: null, outs: [], talks: [] }); else if (!this.s.get('ix').outs) this.s.put('ix', { ...this.s.get('ix'), outs: [], talks: [] });
  }
  // ---- small helpers
  get cfg() { return this.s.get('cfg'); } get ix() { return this.s.get('ix'); }
  seq() { const x = this.ix; x.n++; this.s.put('ix', x); return x.n.toString(36).padStart(6, '0'); }
  ixAdd(k, v) { const x = this.ix; if (!x[k].includes(v)) { x[k].push(v); this.s.put('ix', x); } }
  ixDel(k, v) { const x = this.ix, i = x[k].indexOf(v); if (i >= 0) { x[k].splice(i, 1); this.s.put('ix', x); } }
  u(id) { return this.s.get('u:' + id); } t(id) { return this.s.get('t:' + id); }
  saveU(u) { this.s.put('u:' + u.id, u); this.dirty.add(u.id); } saveT(t) { this.s.put('t:' + t.id, t); this.dirty.add(t.rider); if (t.driver) this.dirty.add(t.driver); this.mg(); }
  mg() { const m = this.ix.mgr; if (m) this.dirty.add(m); }
  // every note says which side it belongs to (rider, driver, manager), so it opens on that side; the ones worth reading later stay in a short list
  note(uid, kind, title, text = '', x = {}) {
    if (!uid) return; const q = !x.side && x.trip && this.t(x.trip), side = x.side || (q ? (q.rider === uid ? 'r' : 'd') : 'd'); this.notes.push({ uid, kind, title, text, ...x, side });
    if (x.no || side === 'm' || !['cancel', 'okd', 'low', 'coin', 'info'].includes(kind) || this.u(uid)?.bot) return; const l = this.s.get('n:' + uid) || []; l.unshift({ t: this.now(), k: kind, a: title, b: text, s: side }); this.s.put('n:' + uid, l.slice(0, 40)); this.dirty.add(uid);
  }
  on_notes(u, a) { const s = a.r === 'd' ? 'd' : 'r', l = (this.s.get('n:' + u.id) || []).filter(n => n.s === s), was = u.ns?.[s] || 0; if (l[0] && l[0].t > was) { u.ns = { ...(u.ns || {}), [s]: this.now() }; this.saveU(u); } return { rows: l.map(n => ({ ...n, nw: n.t > was })) }; }
  noteM(kind, title, text, x) { this.note(this.ix.mgr, kind, title, text, { ...x, side: 'm' }); this.mg(); }
  hex(n) { return [...this.rnd(n)].map(b => b.toString(16).padStart(2, '0')).join(''); }
  dig(n) { let s = ''; while (s.length < n) for (const b of this.rnd(n)) if (b < 250 && s.length < n) s += b % 10; return s; }
  day(f, v = 1, t = this.now()) { const k = 'd:' + dayKey(t), d = this.s.get(k) || {}; d[f] = (d[f] || 0) + v; this.s.put(k, d); }
  led(u, kind, amt, text, ref, x) { u.led = (u.led || 0) + 1; const e = { t: this.now(), kind, amt, bal: u.d.bal, text, ref: ref || null, ...x }; this.s.put(`l:${u.id}:${String(u.led).padStart(7, '0')}`, e); return e; }
  book(kind, amt) { const m = this.s.get('money') || { cash: 0, income: 0, discount: 0 }; m[kind] = (m[kind] || 0) + amt; this.s.put('money', m); }

  // ---- zones and usual price. A place written by name only, with no pin, belongs to the zone the rider is asking in.
  zoneAt(p, c = this.cfg) { let best = null, bd = 1e9; for (const z of c.zones) { if (z.lat == null) continue; const d = meters(p, z) / z.r; if (d <= 1 && d < bd) { best = z; bd = d; } } return best; }
zoneNamed(txt, c = this.cfg) { const n = ' ' + norm(txt).replace(/[^\p{L}\p{N}]+/gu, ' ') + ' '; let best = null, bl = 0; for (const z of c.zones) for (const k of [z.name, ...(z.aka || [])]) { const q = norm(k); if (q.length > bl && n.includes(' ' + q + ' ')) { best = z; bl = q.length; } } return best; }
  place(p, fallback, c) {
    bad(!p, 'place'); const lat = num(p.lat, 30, 34), lng = num(p.lng, 19, 24), txt = clean(p.t, 90), pin = lat != null && lng != null;
    bad(!txt && !pin, 'place'); let z = pin ? this.zoneAt({ lat, lng }, c) : (c.zones.find(q => q.id === p.z) || this.zoneNamed(txt, c) || c.zones.find(q => q.id === fallback));
    return { t: txt || 'موقع على الخريطة', lat: pin ? lat : null, lng: pin ? lng : null, z: z ? z.id : null, ap: !!p.ap && pin };
  }
  usual(a, b, c = this.cfg) { if (!a || !b) return null; if (a === b) return c.inside; return c.prices[a + '|' + b] ?? c.prices[b + '|' + a] ?? c.outer; }
  bounds(us, c = this.cfg) { return [Math.ceil(us * c.minPct / 100), Math.floor(us * c.maxPct / 100)]; }
  fee(price, u, c = this.cfg, t = this.now()) { return t < (u.d.freeUntil || 0) ? 0 : share(price, c.fee) * D; }   // always the same share: no cap (his word)

  // ---- signing in: a code the manager reads to the person (the trial sends no text messages)
  login({ phone, name, role }) {
    const p = phoneOf(phone); bad(!p, 'phone'); const c = this.s.get('c:' + p), t = this.now(); bad(c && c.n >= 6 && c.first > t - HOUR, 'slow');
    const code = this.dig(4), id = this.s.get('p:' + p); bad(!id && !clean(name, 40), 'name'); bad(outside(clean(name, 200)), 'talk_name');
    this.s.put('c:' + p, { h: sha('code' + p + code), code, name: clean(name, 40), role: role === 'd' ? 'd' : 'r', t, tries: 0, n: c && c.first > t - HOUR ? c.n + 1 : 1, first: c && c.first > t - HOUR ? c.first : t });
    this.ixAdd('codes', p); this.noteM('code', 'طلب دخول', `${clean(name, 40) || (id && this.u(id).name) || p}`); return { wait: true };
  }
  verify({ phone, code }) {
    const p = phoneOf(phone); bad(!p, 'phone'); const c = this.s.get('c:' + p); bad(!c || this.now() - c.t > T.code, 'code_old'); bad(c.tries >= 5, 'code_lock');
    if (sha('code' + p + digits(code).trim()) !== c.h) { c.tries++; this.s.put('c:' + p, c); return { err: 'code' }; }
    this.s.del('c:' + p); this.ixDel('codes', p); this.mg(); return this.enter(p, c.name);
  }
  enter(p, name) {
    let id = this.s.get('p:' + p), u = id && this.u(id); if (!u) { u = this.newU(name, p); id = u.id; this.s.put('p:' + p, id); }
    bad(u.gone, 'gone'); if (u.tok) { this.s.del('k:' + u.tok); this.kick.push(u.id); } const tok = this.hex(32); u.tok = sha(tok); this.s.put('k:' + u.tok, id); this.saveU(u); return { token: tok, uid: id };   // one phone at a time: the old one is signed out
  }
  newU(name, phone, x = {}) { const u = { id: this.seq(), name: clean(name, 40), phone, at: this.now(), cur: null, places: [], sos: '', blocked: null, rs: 0, rn: 0, ...x }; this.saveU(u); return u; }
  claim({ phone, name, pin }) { // the first one on an empty server becomes its manager
    const p = phoneOf(phone); bad(!p, 'phone'); bad(!/^\d{6}$/.test(digits(pin)), 'pin'); const m = this.ix.mgr;
    if (m) { const u = this.u(m), l = this.s.get('mlock') || { n: 0, t: 0 }; bad(l.n >= 5 && this.now() - l.t < 15 * MIN, 'code_lock');
      if (u.phone !== p || u.pin !== sha('pin' + u.id + digits(pin))) { this.s.put('mlock', { n: (this.now() - l.t < 15 * MIN ? l.n : 0) + 1, t: this.now() }); return { err: 'pin' }; }
      this.s.del('mlock'); return this.enter(p, name); }
    bad(!clean(name, 40), 'name'); bad(outside(clean(name, 200)), 'talk_name'); const r = this.enter(p, name), u = this.u(r.uid); u.pin = sha('pin' + u.id + digits(pin)); this.saveU(u); const x = this.ix; x.mgr = u.id; this.s.put('ix', x); return r;
  }
  auth(token) { const id = token && this.s.get('k:' + sha(String(token))); const u = id && this.u(id); return u && !u.gone ? id : null; }

  // ---- one entry for every action. The same action sent twice (network came back) gives the first answer and changes nothing.
  handle(uid, op, a = {}, cid) {
    if (!uid) { bad(!['login', 'verify', 'claim', 'hello'].includes(op), 'auth'); return op === 'hello' ? { fresh: !this.ix.mgr } : this[op](a); }
    const key = 'q:' + uid; if (cid) { const q = this.s.get(key) || []; const f = q.find(x => x[0] === cid); if (f) { this.dirty.add(uid); return f[1]; } }
    const f = this['on_' + op]; bad(!f, 'op'); const u = this.u(uid); bad(!u || u.gone, 'auth'); bad(op[0] === 'm' && op[1] === '_' && this.ix.mgr !== uid, 'auth');
    const r = f.call(this, u, a || {}) || {}; if (cid && !LOOK.includes(op)) { const q = this.s.get(key) || []; q.push([cid, r]); this.s.put(key, q.slice(-12)); } return r;
  }

  /** what one of the two writes to the other never carries a way to meet outside the app. The try is counted, its words are not kept; three in a week put a mark for the manager to look at, and nothing more happens by itself. */
  talk(u, texts, places = [], was) {
    if (u.bot) return null; const k = texts.map(t => outside(clean(t, 200), { was })).find(Boolean) || places.map(t => outside(clean(t, 90), { place: true })).find(Boolean); if (!k) return null;
    const t = this.now(); u.tk = (u.tk || []).filter(q => q.t > t - 7 * DAY).slice(-19); u.tk.push({ t, k }); if (u.tk.length === 3) { if (u.d && u.d.st === 'ok' && !this.ix.flags.includes(u.id)) this.ixAdd('flags', u.id); this.noteM('flag', 'إشارة للمراجعة', `${u.name}: ثلاث محاولات تواصل خارج التطبيق هذا الأسبوع`); } this.saveU(u); this.mg(); return { err: 'talk', k };
  }
  tries(u) { return (u.tk || []).filter(q => q.t > this.now() - 7 * DAY).length; }

  // ---- rider
  // the yes to the terms: which text, which version, when. Without it nothing can be requested and no work can start.
  on_agree(u, a) { bad(!['r', 'd'].includes(a.r) || a.v !== TERMS, 'terms'); u.agr = { ...(u.agr || {}), [a.r]: { v: TERMS, t: this.now() } }; this.saveU(u); this.mg(); }
  yes(u, r) { bad(!u.bot && u.agr?.[r]?.v !== TERMS, 'terms', { r }); }
  on_ask(u, a) {
    this.yes(u, 'r'); bad(u.blocked, 'blocked'); bad(u.cur, 'busy'); bad(u.d && u.d.online, 'online'); bad(this.ix.open.filter(i => this.t(i).rider === u.id).length, 'busy');
    const k = this.talk(u, [a.note, a.other?.name], [a.from?.t, a.to?.t]); if (k) return k; const x = this.make(u, a); this.day('asks'); this.put(u, x); return { id: x.id, seen: x.seen.length };
  }
  put(u, x) { u.cur = x.id; this.s.put('t:' + x.id, x); this.ixAdd('open', x.id); this.saveU(u); this.botAsk(x); this.wave(x); }
  /** One request, two ways. «now»: the usual price is known and fixed, and the first driver who takes it has the ride. «cmp»: drivers send prices and the rider picks. */
  make(u, a) {
    const c = this.cfg, t = this.now();
    let from = this.place(a.from, a.z || 'abyar', c), to = this.place(a.to, from.z || 'abyar', c); const inter = [from.z, to.z].some(z => c.zones.find(q => q.id === z)?.inter);
    // a ride starts in an open zone; it may end in any zone we have a price for
    const zf = c.zones.find(z => z.id === from.z), zt = c.zones.find(z => z.id === to.z);
    if (!zf || !zt || !zf.open) { const z = zf && !zf.open ? zf : null; if (z) { this.s.put('ask:' + z.id, (this.s.get('ask:' + z.id) || 0) + 1); this.mg(); } throw new Err('zone', { z: z ? z.name : null, id: z ? z.id : null }); }
    bad(inter && !c.inter, 'inter'); if (from.lat != null && to.lat != null) bad(meters(from, to) < 60, 'same');
    const us = this.usual(from.z, to.z, c) * (inter && a.back ? 2 : 1), [lo, hi] = this.bounds(us, c); const way = a.way === 'now' && !inter ? 'now' : 'cmp';
    let when = null; if (a.when) { when = num(a.when, t + 20 * MIN, t + 7 * DAY); bad(!when || !inter, 'when'); }
    const other = a.other && clean(a.other.name, 40) ? { name: clean(a.other.name, 40), phone: phoneOf(a.other.phone) } : null; if (a.other) bad(!other || !other.phone, 'other');
    const x = { id: this.seq(), rider: u.id, st: 'open', from, to, us, lo, hi, ask: way, way, fast: way === 'now' ? t + T.fast : null, note: clean(a.note, 120), inter, when, pax: inter ? num(a.pax, 1, 8) || 1 : null, back: !!(inter && a.back), other, off: {}, seen: [], skip: [], wave: 0, t0: t, exp: t + T.open, driver: null, price: null, msgs: [], pay: a.old ? a.pay : !c.cash ? 'wallet' : a.pay === 'wallet' ? 'wallet' : 'cash' };
    if (x.pay === 'wallet') { bad(!c.wallet && !a.old, 'wal_off'); this.canPay(u, way === 'now' ? us : lo); } return x;
  }
  /** a wrong place is corrected without cancelling: the new place has its own price, so prices already sent for the old one are gone */
  on_move(u, a) {
    const x = this.mine(u, ['open']); bad(x.rider !== u.id, 'gone'); const k = this.talk(u, [], [a.from?.t, a.to?.t]); if (k) return k; const y = this.make(u, { from: a.from || x.from, to: a.to || x.to, note: x.note, other: x.other, way: x.ask, back: x.back, pax: x.pax, when: x.when, pay: x.pay, old: 1 });
    const had = Object.keys(x.off).filter(k => ON.includes(x.off[k].st)); this.ixDel('open', x.id); this.s.del('t:' + x.id); for (const id of x.seen) this.dirty.add(id); y.moved = this.now(); this.put(u, y);
    for (const id of had) if (!this.u(id).bot && y.seen.includes(id)) this.note(id, 'info', 'عدّل الراكب المكان', 'أرسل سعرك للمكان الجديد', { side: 'd', trip: y.id }); return { id: y.id };
  }
  /** the driver who had it gave it up: the search goes on by itself, the same way, without him */
  again(x, v) {
    const u = this.u(x.rider), t = this.now(); if (x.inter || x.when || u.cur || u.blocked) return false;
    const way = x.ask || 'cmp', y = { ...x, id: this.seq(), st: 'open', way, fast: way === 'now' ? t + T.fast : null, off: {}, seen: [], skip: [], eye: [], not: [...(x.not || []), v.id], wave: 0, t0: t, exp: t + T.open, driver: null, price: null, msgs: [], re: v.name };
    for (const k of ['by', 'why', 'tend', 'tfix', 'tar', 'turn', 'eta', 'next', 'hold', 'ek']) delete y[k]; this.put(u, y); return true;
  }
  /** nobody took it at the usual price: the same request goes on as offers, with the prices drivers had already sent */
  turn(x) {
    const t = this.now(); x.way = 'cmp'; x.turn = t; x.fast = null; this.longer(x, t + T.offer); const l = Object.entries(x.off).filter(([, o]) => o.st === 'on'); for (const [, o] of l) { delete o.held; o.exp = this.longer(x, t + T.offer); }
    this.saveT(x); for (const id of x.seen) this.dirty.add(id); if (l.length) this.note(x.rider, 'offer', 'وصلت أسعار السائقين', 'لم يقبل أحد بالسعر المعتاد، والاختيار لك', { trip: x.id }); this.botTurn(x, l.map(e => e[0]));
  }
  // everyone it reached has answered, and no one else is about to get it
  done(x) { return !x.next && x.seen.length > 0 && x.seen.every(id => x.skip.includes(id) || x.off[id]); }
  // the five nearest free drivers whose balance covers the commission; one seat is kept for a newcomer. Without a pin, the zone's centre is used.
  wave(x) {
    const c = this.cfg, t = this.now(), z = c.zones.find(q => q.id === x.from.z), o = x.from.lat != null ? x.from : { lat: z.lat ?? c.zones[0].lat, lng: z.lng ?? c.zones[0].lng }, list = [];
    for (const id of this.ix.online) { const v = this.u(id); if (id === x.rider || x.seen.includes(id) || x.not?.includes(id) || !this.free(v, x, c, t)) continue; list.push({ id, m: meters(v.d.loc, o), nw: (v.d.trips || 0) < 20 }); }
    list.sort((p, q) => p.m - q.m); let five = list.slice(0, 5); const nw = list.find(p => p.nw); if (list.length > 5 && nw && !five.some(p => p.nw)) five[4] = nw;
    x.wave++; x.next = x.wave === 1 ? t + (x.way === 'now' ? T.fwave : T.wave2) : null;
    for (const p of five) { x.seen.push(p.id); this.dirty.add(p.id); const v = this.u(p.id); if (v.bot) this.botSee(x, v); else this.note(p.id, 'req', 'طلب قريب منك', `من ${x.from.t} إلى ${x.to.t}، المعتاد ${x.us} د.ل`, { trip: x.id }); }
    this.saveT(x); return five.length;
  }
  free(v, x, c, t) {
    const d = v.d; if (!d || d.st !== 'ok' || !d.online || !d.loc || v.cur || (d.until && d.until > t)) return false; if (!v.bot && !this.isUp(v.id)) return false;
    if (x.pay !== 'wallet' && d.bal < this.fee(x.us, v, c, t)) return false; if (x.inter && !d.inter) return false; if (d.zones.includes(x.from.z)) return true;
    const here = this.zoneAt(d.loc, c); return !!d.back && !!here && here.id === x.from.z && d.zones.includes(x.to.z);
  }
  mine(u, st, code = 'gone') { const x = u.cur && this.t(u.cur); bad(!x || !st.includes(x.st), code); return x; }
  on_pick(u, a) { const x = this.mine(u, ['open']); const o = x.off[a.d]; bad(x.rider === u.id && o && !o.held && a.p != null && Number(a.p) !== o.p && ['on', 'kept'].includes(o.st), 'changed', { p: o && o.p }); bad(x.rider !== u.id || !o || o.held || !['on', 'kept'].includes(o.st) || o.exp < this.now(), 'offer_gone'); this.fix(x, a.d, o.p); return {}; }
  /** every offer gives the request a little more time, but never past ten minutes from its start */
  longer(x, t) { const end = x.t0 + T.most; x.exp = Math.min(end, Math.max(x.exp, t)); return Math.min(end, t); }
  on_refuse(u, a) { const x = this.mine(u, ['open']), o = x.off[a.d]; if (x.rider !== u.id || !o || o.held || !['on', 'ctr', 'kept'].includes(o.st)) return; o.st = 'no'; this.saveT(x); this.dirty.add(a.d); const v = this.u(a.d), more = x.hi > x.lo; if (v.bot) { if (more) this.botq(4e3, v.id, x.id, 'again'); } else this.note(a.d, 'info', 'لم يُقبل سعرك', more ? 'عدّل السعر وأرسله إن أردت' : `${x.from.t} إلى ${x.to.t}`, { side: 'd', no: 1, trip: x.id }); }
  on_counter(u, a) {
    const x = this.mine(u, ['open']), o = x.off[a.d], p = Number(a.p); bad(x.rider !== u.id || !o || o.held || o.st !== 'on' || o.exp < this.now(), 'offer_gone'); bad(o.c != null || o.cu, 'once'); bad(!Number.isInteger(p) || p < x.lo || p >= o.p, 'price', { lo: x.lo, hi: o.p - 1 }); if (x.pay === 'wallet') this.canPay(u, p);
    o.c = p; o.st = 'ctr'; o.exp = this.longer(x, this.now() + T.offer); this.saveT(x); this.dirty.add(a.d); const v = this.u(a.d); if (v.bot) this.botq(5e3, a.d, x.id, 'ctr'); else this.note(a.d, 'ctr', `الراكب يعرض ${p} د.ل`, `طلبت أنت ${o.p} د.ل`, { trip: x.id });
  }
  on_cancel(u, a) {
    const x = u.cur && this.t(u.cur); if (!x) return; const t = this.now(), why = outside(clean(a.why, 60)) ? '' : clean(a.why, 60);
    if (x.st === 'open') { bad(x.rider !== u.id, 'gone'); this.close(x, 'cancelled', 'rider'); return; }
    bad(!['go', 'arrived'].includes(x.st), 'started'); const by = x.driver === u.id ? 'driver' : 'rider';
    x.why = why; if (by === 'driver') { const v = u; v.d.cx = (v.d.cx || []).filter(k => k.t > t - 7 * DAY); v.d.cx.push({ t, late: x.st === 'arrived', r: x.rider }); this.saveU(v); this.flag(v); }
    this.close(x, 'cancelled', by); const o = by === 'driver' ? x.rider : x.driver, on = by === 'driver' && this.again(x, u); this.note(o, 'cancel', by === 'driver' ? 'ألغى السائق المشوار' : 'ألغى الراكب المشوار', on ? (why ? why + '، ' : '') + 'ونبحث لك عن سائق آخر' : [why, by === 'driver' && this.wb(x)].filter(Boolean).join('، ') || (by === 'driver' ? 'أعد الطلب، ولا شيء عليك' : 'لا عمولة عليك'), { trip: x.id });
  }
  flag(v) { const late = v.d.cx.filter(k => k.late), twice = late.some((k, i) => late.findIndex(q => q.r === k.r) !== i); if (late.length >= 3 || twice) { if (!this.ix.flags.includes(v.id)) { this.ixAdd('flags', v.id); this.noteM('flag', 'إشارة للمراجعة', `${v.name}: ${late.length} إلغاءات بعد الوصول`); } } }
  close(x, st, by) {
    delete x.nd; delete x.nr; this.callEnd(x, 'over', 1);
    if (st !== 'done') this.free$(x); x.st = st; x.by = by; x.tend = this.now(); this.ixDel('open', x.id); this.ixDel('live', x.id); this.ixDel('booked', x.id);
    for (const id of [x.rider, x.driver]) { const v = id && this.u(id); if (v && v.cur === x.id) { v.cur = null; if (id === x.rider && st === 'done') v.last = x.id; this.saveU(v); } } for (const id of x.seen) this.dirty.add(id);
    if (st !== 'open') rideLine(this, x); this.saveT(x); if (st !== 'open') { this.hist(x.rider, x.id); if (x.driver) this.hist(x.driver, x.id); }
  }
  hist(uid, id) { const k = 'h:' + uid, h = this.s.get(k) || []; if (!h.includes(id)) { h.unshift(id); this.s.put(k, h.slice(0, 30)); } }
  // the price is fixed here, once, for both sides
  fix(x, id, p, auto) {
    const c = this.cfg, v = this.u(id), t = this.now(); bad(v.cur || !v.d.online || v.d.st !== 'ok', 'driver_busy'); bad(x.pay !== 'wallet' && v.d.bal < this.fee(p, v, c, t), 'driver_busy'); const r = this.u(x.rider); this.hold(x, r, p);
    x.driver = id; x.price = p; x.eta = x.off[id].eta; x.tfix = t; this.ixDel('open', x.id); const later = x.when && x.when - t > T.before; const others = Object.keys(x.off).filter(k => k !== id && ['on', 'ctr', 'kept'].includes(x.off[k].st));
    for (const k of x.seen) this.dirty.add(k); for (const k of others) { x.off[k].st = 'lost'; this.note(k, 'info', 'ذهب الطلب إلى غيرك', `${x.from.t} إلى ${x.to.t}`, { side: 'd', no: 1 }); }
    x.off[id].st = 'won';
    if (later) { x.st = 'booked'; this.ixAdd('booked', x.id); r.cur = null; this.saveU(r); } else { if (x.hold) this.saveU(r); x.st = 'go'; this.ixAdd('live', x.id); v.cur = x.id; this.saveU(v); if (v.bot) this.botGo(x, v); this.callNear(x, v); }
    this.saveT(x); this.note(id, 'won', auto ? 'المشوار لك' : 'اختارك الراكب', `${x.from.t} إلى ${x.to.t}، ${p} د.ل ${x.pay === 'wallet' ? 'من رصيده' : 'نقدًا'}`, { trip: x.id }); if (auto) this.note(x.rider, 'won', `${v.name} في الطريق إليك`, `${p} د.ل، ${v.d.car} ${v.d.color}`, { trip: x.id });
  }
  on_notin(u) { const x = this.mine(u, ['ride']); bad(x.rider !== u.id || this.now() - x.tst > T.notin, 'late'); this.close(x, 'cancelled', 'notin'); if (this.wb(x)) this.note(x.rider, 'info', 'أُوقف المشوار', this.wb(x), { trip: x.id }); this.note(x.driver, 'cancel', 'أوقف الراكب المشوار', 'قال إنه لم يركب، ولا عمولة عليك', { trip: x.id }); this.noteM('flag', 'راكب لم يركب', `${this.u(x.driver).name} بدأ مشوارًا دون راكبه`); }
  // only the rider rates, once, and only a ride that was finished
  on_rate(u, a) { const x = this.t(a.id); bad(!x || x.st !== 'done' || x.rider !== u.id, 'gone'); const n = num(a.n, 1, 5); bad(!n || !Number.isInteger(n), 'rate'); if (u.last === x.id) { u.last = null; this.saveU(u); } if (x.rr) return; x.rr = n; x.thx = outside(clean(a.thx, 40)) ? '' : clean(a.thx, 40); const v = this.u(x.driver); v.rs += n; v.rn++; this.saveU(v); this.saveT(x); rateLine(this, x); }
  on_seen(u) { u.last = null; this.saveU(u); }
  on_complain(u, a) { const x = this.t(a.id); bad(!x || ![x.rider, x.driver].includes(u.id), 'gone'); const txt = clean(a.text, 300); bad(!txt, 'text'); this.complaint(u, x, a.kind === 'lost' ? 'lost' : 'cmp', txt); }
  complaint(u, x, kind, text) { const id = this.seq(); this.s.put('x:' + id, { id, t: this.now(), by: u.id, trip: x.id, kind, text, st: 'open' }); this.ixAdd('cmp', id); this.noteM('cmp', { lost: 'غرض منسي', unpaid: 'راكب لم يدفع', sos: 'طوارئ', wrong: 'السيارة ليست كما في التطبيق' }[kind] || 'شكوى جديدة', `${u.name}: ${text}`); if (kind === 'lost') this.note(u.id === x.rider ? x.driver : x.rider, 'info', 'غرض منسي', text, { trip: x.id }); }
  on_sos(u) { const x = this.mine(u, LIVE); this.complaint(u, x, 'sos', `${x.from.t} إلى ${x.to.t}`); return { sos: u.sos || null }; }
  on_wrongcar(u) { const x = this.mine(u, ['go', 'arrived']); bad(x.rider !== u.id, 'gone'); const v = this.u(x.driver); this.complaint(u, x, 'wrong', `${v.d.car} ${v.d.plate}`); this.close(x, 'cancelled', 'wrong'); const w = this.u(v.id); w.d.st = 'stop'; w.d.stop = 'بلاغ: السيارة ليست كما في التطبيق'; this.off(w); this.note(v.id, 'cancel', 'أُوقف حسابك للمراجعة', w.d.stop); }
  on_profile(u, a) { const k = this.talk(u, a.name != null ? [a.name] : [], (Array.isArray(a.places) ? a.places : []).slice(0, 8).flatMap(p => [p?.n, p?.t])); if (k) return k; if (a.name != null) { const n = clean(a.name, 40); bad(!n, 'name'); u.name = n; } if (a.sos != null) { const p = a.sos === '' ? '' : phoneOf(a.sos); bad(p === null, 'phone'); u.sos = p; } if (a.places) u.places = a.places.slice(0, 8).map(p => ({ n: clean(p.n, 24), t: clean(p.t, 90), lat: num(p.lat, 30, 34), lng: num(p.lng, 19, 24) })).filter(p => p.n && (p.t || p.lat != null)); this.saveU(u); }
  on_tellme(u, a) { u.tell = [...new Set([...(u.tell || []), String(a.z)])].filter(z => this.cfg.zones.some(q => q.id === z)); this.saveU(u); }
  on_logout(u) { bad(u.cur, 'busy'); if (u.d && u.d.online) this.off(u); this.s.del('k:' + u.tok); u.tok = null; this.saveU(u); this.kick.push(u.id); return { out: true }; }
  on_delete(u) {
    bad(this.ix.mgr === u.id, 'manager'); bad(u.cur || this.ix.booked.some(i => { const x = this.t(i); return x.rider === u.id || x.driver === u.id; }), 'busy'); bad(u.d && u.d.bal > 0 || u.w && u.w.bal > 0, 'balance'); bad(this.outs(u).some(o => ['ask', 'ok'].includes(o.st)), 'out_open'); bad(this.ix.cmp.some(i => { const c = this.s.get('x:' + i), x = this.t(c.trip); return x.rider === u.id || x.driver === u.id; }), 'open_cmp');
    if (u.d) { this.off(u); this.ixDel('review', u.id); this.ixDel('flags', u.id); for (let i = 0; i < 5; i++) this.s.del(`f:${u.id}:${i}`); } this.s.del('p:' + u.phone); this.s.del('k:' + u.tok); this.s.del('q:' + u.id); this.s.del('n:' + u.id); forget(this, u.id); this.scrub(u.id); this.forgetW(u.id);
    this.s.put('u:' + u.id, { id: u.id, name: 'حساب محذوف', gone: this.now(), rs: u.rs, rn: u.rn, d: u.d ? { bal: 0, car: '', color: '', plate: '', st: 'gone', zones: [], online: false } : undefined }); this.kick.push(u.id); return { out: true };
  }

  // a deleted person leaves no words, places or messages behind in the kept rides, only the amounts
  scrub(uid) {
    const n = p => ({ t: this.cfg.zones.find(q => q.id === p.z)?.name || 'مكان', lat: null, lng: null, z: p.z });
    for (const [k, q] of this.s.range('t:')) if (q.rider === uid || q.driver === uid) { q.msgs = []; q.note = ''; delete q.nd; delete q.nr; if (q.rider === uid) { q.from = n(q.from); q.to = n(q.to); delete q.other; if (q.driver) { for (const [i, l] of this.s.range(`l:${q.driver}:`)) if (l.ref === q.id) { l.text = `${q.from.t} إلى ${q.to.t}`; this.s.put(i, l); } } this.scrubAcc(q); } this.s.put(k, q); }
    for (const [k, c] of this.s.range('x:')) if (c.by === uid) { c.text = ''; this.s.put(k, c); } this.s.del('h:' + uid); for (const [k] of this.s.range(`lw:${uid}:`)) this.s.del(k);
  }
  scrubAcc(q) { if (!q.tend) return; for (const [i, l] of this.s.range(`lm:${dayKey(q.tend)}:`)) if (l.ref === q.id) { l.text = `${q.from.t} إلى ${q.to.t}`; this.s.put(i, l); } }

  // ---- driver
  on_dcar(u, a) { bad(u.d && u.d.st === 'stop', 'stopped'); const car = clean(a.car, 30), color = clean(a.color, 14), plate = clean(digits(a.plate), 12), yr = Number(digits(String(a.yr ?? ''))) || null; bad(outside(clean(a.car, 200)) || outside(clean(a.color, 200)) || phoneOf(plate), 'talk_name'); bad(!car || !color || !/^[\d\-\s]{4,12}$/.test(plate), 'car'); bad(!yearOk(yr, this.now()), 'year', { hi: new Date(this.now()).getUTCFullYear() + 1 }); const d = u.d || { st: 'new', bal: 0, docs: [0, 0, 0, 0, 0], zones: ['abyar'], back: true, inter: true, online: false, trips: 0, loc: null }; if (d.st === 'ok' && (d.car !== car || d.color !== color || d.plate !== plate || (d.yr && d.yr !== yr))) { this.offline(u, d); d.st = 'review'; this.ixAdd('review', u.id); this.noteM('driver', 'بيانات سيارة تغيّرت', u.name); } else if (d.st === 'ok' && !d.yr) this.noteM('driver', 'أضاف سنة سيارته', `${u.name}، ${car} ${yr}`);   // registered before the year was asked for: adding it does not stop his work
    Object.assign(d, { car, color, plate, yr }); u.d = d; this.saveU(u); }
  on_doc(u, a) { bad(!u.d, 'car'); const i = num(a.i, 0, 4); bad(i == null || !Number.isInteger(i), 'doc'); const s = String(a.img || ''); bad(!/^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(s) || s.length > 400e3, 'doc'); this.s.put(`f:${u.id}:${i}`, s); u.d.docs[i] = 1; this.saveU(u); }
  on_dsend(u) { this.yes(u, 'd'); bad(!u.d || u.d.docs.some(x => !x), 'docs'); bad(!['new', 'fix'].includes(u.d.st), 'state'); u.d.st = 'review'; u.d.sent = this.now(); this.saveU(u); this.ixAdd('review', u.id); this.noteM('driver', 'سائق جديد', `${u.name}، ${u.d.car}`); }
  on_dset(u, a) { bad(!u.d, 'state'); const c = this.cfg; if (a.zones) { u.d.zones = c.zones.filter(z => !z.inter && a.zones.includes(z.id)).map(z => z.id); bad(!u.d.zones.length, 'zones'); } if (a.back != null) u.d.back = !!a.back; if (a.inter != null) u.d.inter = !!a.inter; this.saveU(u); }
  on_on(u, a) { const d = u.d; bad(!d || d.st !== 'ok', 'state'); bad(!u.bot && !d.yr, 'year1'); this.yes(u, 'd'); bad(d.until > this.now(), 'paused', { until: d.until }); bad(u.cur && this.t(u.cur).rider === u.id, 'busy'); const c = this.cfg; bad(!c.wallet && this.fee(c.inside, u, c) > d.bal, 'balance'); this.setLoc(u, a); bad(!d.loc, 'loc'); d.online = true; u.seen = this.now(); this.ixAdd('online', u.id); this.saveU(u);
    this.seeOpen(u); }
  /** a driver who has just come on, or can take cash rides again, also sees requests that still have room */
  seeOpen(u) { for (const i of this.ix.open) { const x = this.t(i); if (x.rider !== u.id && !x.seen.includes(u.id) && !x.not?.includes(u.id) && x.seen.length < 10 && this.free(u, x, this.cfg, this.now())) { x.seen.push(u.id); this.saveT(x); this.dirty.add(u.id); } } }
  on_off(u) { bad(u.cur, 'busy'); this.off(u); }
  off(u) { this.offline(u, u.d); this.saveU(u); }
  offline(u, d) { d.online = false; d.loc = null; this.ixDel('online', u.id); for (const i of this.ix.open) { const x = this.t(i); if (x.off[u.id] && x.off[u.id].st !== 'no') { x.off[u.id].st = 'lost'; this.saveT(x); } } }   // off duty = no location kept
  setLoc(u, a) { const lat = num(a.lat, 25, 38), lng = num(a.lng, 9, 26); if (lat == null || lng == null) return false; const fk = !!a.fk; u.d.loc = { lat, lng, t: this.now(), h: num(a.h, 0, 360), ...(fk ? { fk } : {}), ...(num(a.ac, 0, 1e5) != null ? { ac: Math.round(a.ac) } : {}) }; if (fk) this.faked(u); return true; }
  on_loc(u, a) { if (!u.d || !u.d.online || !this.setLoc(u, a)) return; u.seen = this.now(); if (u.seen - (u.sv || 0) < 30e3) this.s.soft('u:' + u.id, u); else { u.sv = u.seen; this.s.put('u:' + u.id, u); } const x = u.cur && this.t(u.cur); if (x && x.driver === u.id) this.locs.push({ uid: x.rider, trip: x.id, lat: u.d.loc.lat, lng: u.d.loc.lng, h: u.d.loc.h, eta: num(a.eta, 0, 600) }); if (x && x.driver === u.id && !x.cok) this.callOpen(x, u); }
  // who really has the request open in front of him now: apart from «seen», the ones it was sent to. One request at a time; he drops out when he skips, leaves, closes the app or loses the network.
  unsee(id, but) { for (const i of this.ix.open) { const x = this.t(i); if (i !== but && x.eye?.includes(id)) { x.eye = x.eye.filter(k => k !== id); this.saveT(x); this.dirty.add(x.rider); } } }
  on_see(u, a) { const x = a.id && this.t(a.id), ok = x && x.st === 'open' && x.seen.includes(u.id) && !x.skip.includes(u.id); this.unsee(u.id, ok ? x.id : null); if (ok && !x.eye?.includes(u.id)) { x.eye = [...(x.eye || []), u.id]; this.saveT(x); this.dirty.add(x.rider); } }
  eyes(x) { return (x.eye || []).filter(id => { const v = this.u(id); return v && v.d && v.d.online && !v.cur && !x.skip.includes(id) && (v.bot || this.isUp(id)); }).length; }
  on_skip(u, a) { const x = this.t(a.id); if (!x || x.st !== 'open') return; if (!x.skip.includes(u.id)) { x.skip.push(u.id); if (x.eye?.includes(u.id)) { x.eye = x.eye.filter(k => k !== u.id); this.dirty.add(x.rider); } const o = x.off[u.id]; if (o && ['on', 'ctr', 'kept'].includes(o.st)) { o.st = 'lost'; this.dirty.add(x.rider); } this.saveT(x); this.dirty.add(u.id); if (x.way === 'now' && this.done(x)) this.turn(x); } }
  on_offer(u, a) {
    const c = this.cfg, x = this.t(a.id), t = this.now(), p = Number(a.p); bad(x && x.seen.includes(u.id) && x.driver && x.driver !== u.id, 'taken'); bad(!x || x.st !== 'open' || x.exp < t, 'req_gone'); bad(!x.seen.includes(u.id) || x.skip.includes(u.id), 'req_gone'); bad(!u.d || !u.d.online || u.cur, 'busy'); bad(!Number.isInteger(p) || p < x.lo || p > x.hi, 'price', { lo: x.lo, hi: x.hi }); bad(x.pay !== 'wallet' && u.d.bal < this.fee(p, u, c, t), 'balance');
    const o = x.off[u.id]; bad(o && !['on', 'no', 'late'].includes(o.st), 'req_gone'); bad(o && o.st === 'no' && p === o.p, 'same');   // refused: another price, lower or higher. Run out unanswered: the same one will do
    x.off[u.id] = { ...(o && o.c != null || o && o.cu ? { cu: 1 } : {}), ...(o && o.st === 'no' ? { was: o.p } : o && o.was ? { was: o.was } : {}), p, eta: Math.round(num(a.eta, 1, 180) || 5), t, exp: this.longer(x, t + T.offer), st: 'on' }; this.dirty.add(u.id);
    if (x.way === 'now') { if (p <= x.us) return this.fix(x, u.id, p, true); Object.assign(x.off[u.id], { held: 1, exp: x.fast + T.offer }); this.saveT(x); if (this.done(x)) this.turn(x); return; }   // «now»: the usual price takes the ride at once; another price waits, unseen, for the turn
    this.saveT(x); this.note(x.rider, 'offer', `${u.name} أرسل سعره: ${p} د.ل`, `يصل خلال ${x.off[u.id].eta} دقائق، ${u.d.car} ${u.d.color}`, { trip: x.id }); if (this.u(x.rider).bot) this.botSaw(x, u.id);
  }
  on_answer(u, a) { const x = this.t(a.id), o = x && x.off[u.id]; bad(!x || x.st !== 'open' || !o || o.st !== 'ctr' || o.exp < this.now(), 'req_gone'); if (a.yes) { o.p = o.c; return this.fix(x, u.id, o.c); } o.st = 'kept'; o.exp = this.longer(x, this.now() + T.offer); this.saveT(x); this.dirty.add(u.id); this.note(x.rider, 'offer', `${u.name} أبقى سعره: ${o.p} د.ل`, 'القرار لك', { trip: x.id }); if (this.u(x.rider).bot) this.botSaw(x, u.id); }
  drv(u, st) { const x = this.mine(u, st); bad(x.driver !== u.id, 'gone'); return x; }
  near(u, x) { if (x.from.lat == null || !u.d.loc) return true; return meters(u.d.loc, x.from) <= (x.from.ap ? 1500 : 400); }   // no pin, no distance to check: the name is all we have
  on_arrive(u, a) { const x = this.drv(u, ['go']); this.setLoc(u, a); bad(!this.near(u, x), 'far', { m: Math.round(meters(u.d.loc, x.from)) }); this.s.put('u:' + u.id, u); x.st = 'arrived'; x.tar = this.now(); this.callNear(x, u); this.saveT(x); this.note(x.rider, 'arrive', 'وصل السائق', `${u.d.car} ${u.d.color}، ${u.d.plate}`, { trip: x.id }); if (this.u(x.rider).bot) this.dirty.add(u.id); }
  on_start(u, a) { const x = this.drv(u, ['arrived']); this.setLoc(u, a); bad(!this.near(u, x), 'far'); x.st = 'ride'; x.tst = this.now(); this.callEnd(x, 'ride', 1); this.saveT(x); this.note(x.rider, 'start', 'بدأ المشوار الآن', 'إن لم تركب، أوقفه من التطبيق', { trip: x.id }); }
  on_noshow(u) { const x = this.drv(u, ['arrived']); bad(this.now() - x.tar < T.noshow, 'wait', { left: T.noshow - (this.now() - x.tar) }); this.close(x, 'cancelled', 'noshow'); this.note(x.rider, 'cancel', 'لم يجدك السائق', ['انتظرك 5 دقائق ثم أنهى المشوار', this.wb(x)].filter(Boolean).join('، '), { trip: x.id }); }
  on_end(u, a) { const x = this.drv(u, ['ride']); if (a.at) x.tend0 = num(a.at, x.tst, this.now()) || undefined; x.st = 'pay'; x.tpay = this.now(); if (x.pay === 'wallet') { this.settle(x, u); return { fee: x.fee, net: x.price * D - x.fee }; } this.saveT(x); this.note(x.rider, 'end', 'وصلت بالسلامة', `ادفع للسائق ${x.price} د.ل نقدًا`, { trip: x.id }); }
  on_paid(u) { const x = this.drv(u, ['pay']); this.settle(x, u); return { fee: x.fee }; }
  /** the end of a paid ride. Cash: he holds the fare, and the commission comes off his balance. Wallet: the fare leaves the rider, the net reaches the driver and the commission the management, in this one step. */
  settle(x, u) {
    const t = this.now(), c = this.cfg, wl = x.pay === 'wallet', P = x.price * D, f = wl ? (u.bot ? share(x.price, c.fee) * D : this.fee(x.price, u, c, t)) : Math.min(this.fee(x.price, u, c, t), u.d.bal), w = weekKey(t), way = `${x.from.t} إلى ${x.to.t}`; if (u.d.wk !== w) { u.d.wk = w; u.d.wfee = 0; }
    x.fee = f; x.pct = f ? c.fee : 0; u.d.wfee += f; u.d.trips++; u.d.day = u.d.dk === dayKey(t) ? { n: u.d.day.n + 1, s: u.d.day.s + P } : { n: 1, s: P }; u.d.dk = dayKey(t);
    if (wl) {
      const r = this.u(x.rider); if (r.bot) this.book('trial', P); else { const k = this.wal(r); k.hold -= x.hold; k.bal -= P; x.hold = 0; this.ledR(r, 'ride', -P, way, x.id); this.saveU(r); this.note(r.id, 'coin', `خُصم ${x.price} د.ل من رصيدك`, `الباقي ${k.bal / D} د.ل، ${way}`, { trip: x.id, side: 'r' }); }
      if (u.bot) this.book('trial', f - P); else { this.putLots(u, [...this.lots(u), { k: 'r', id: x.id, t, p: P - f, c: f, f: P }]); u.d.bal += P - f; this.reach(u, P - f); this.cashNote(u, u.d.bal - P + f); this.led(u, 'ride', P - f, way, x.id, { f: P, c: f, q: x.pct }); this.note(u.id, 'coin', `تمت إضافة ${(P - f) / D} د.ل إلى رصيدك`, `الأجرة ${x.price} د.ل، ${f ? `وتم خصم عمولة دَرب ${f / D} د.ل` : 'دون عمولة'}. رصيدك الآن ${u.d.bal / D} د.ل`, { trip: x.id }); }
    } else { const ct = f && !u.bot ? sumLots(this.take$(u, f, 'fee')).t : 0; u.d.bal -= f; if (f || !u.bot) this.led(u, 'fee', -f, way, x.id, { f: P, c: f, q: x.pct, ct }); if (f && !u.bot) this.note(u.id, 'coin', `تم خصم عمولة دَرب ${f / D} د.ل من ${ct === f ? 'رصيدك المشحون' : ct ? 'رصيدك' : 'مستحقاتك'}`, `الأجرة ${x.price} د.ل استلمتها نقدًا. ${ct && ct < f ? `منها ${lyd(ct)} من رصيدك المشحون و${lyd(f - ct)} من مستحقاتك. ` : ''}بقي لك ${lyd(u.d.bal)} د.ل`, { trip: x.id }); this.cashNote(u, u.d.bal + f); }
    this.day('trips'); if (wl) this.day('wtrips'); this.feeIn(f, x, u); u.cur = null; this.saveU(u); this.close(x, 'done', 'driver'); if (f && !wl && u.d.bal <= c.low * D && !this.noCash(u)) this.note(u.id, 'low', 'رصيدك منخفض', `بقي ${u.d.bal / D} د.ل`);
  }
  on_unpaid(u) { const x = this.drv(u, ['pay']), r = this.u(x.rider); this.complaint(u, x, 'unpaid', `${x.price} د.ل، ${r.name}`); this.close(x, 'unpaid', 'driver'); const w = this.u(r.id); w.blocked = { t: this.now(), trip: x.id, amt: x.price }; this.saveU(w); this.note(r.id, 'cancel', 'توقفت طلباتك مؤقتًا', `أبلغ السائق أن أجرة ${x.price} د.ل لم تُدفع`, { side: 'r' }); }
  on_gonow(u, a) { const x = this.t(a.id); bad(!x || x.st !== 'booked' || x.driver !== u.id, 'gone'); bad(u.cur || !u.d.online, 'busy'); bad(x.when - this.now() > 3 * HOUR, 'early'); const r = this.u(x.rider); bad(r.cur, 'busy'); this.ixDel('booked', x.id); this.ixAdd('live', x.id); x.st = 'go'; u.cur = x.id; r.cur = x.id; this.saveU(r); this.saveU(u); this.saveT(x); this.note(r.id, 'won', 'السائق في الطريق إليك', `${u.name}، ${u.d.car} ${u.d.color}`, { trip: x.id }); }
  on_unbook(u, a) { const x = this.t(a.id); bad(!x || x.st !== 'booked' || ![x.rider, x.driver].includes(u.id), 'gone'); this.close(x, 'cancelled', x.driver === u.id ? 'driver' : 'rider'); this.note(x.driver === u.id ? x.rider : x.driver, 'cancel', 'أُلغي الحجز', `${x.from.t} إلى ${x.to.t}`, { trip: x.id }); }
  on_msg(u, a) { const x = this.mine(u, ['go', 'arrived', 'ride', 'pay']); const txt = clean(a.text, 200), side = u.id === x.driver ? 'd' : 'r', mine = 'n' + side, was = (x[mine] || []).filter(q => q.t > this.now() - 20 * MIN); bad(!txt, 'text'); const k = this.talk(u, [txt], [], was.map(q => q.s)); if (k) return k; x[mine] = [...was, ...pieces(txt).map(s => ({ t: this.now(), s: s.slice(0, 7) }))].slice(-14); x.msgs.push({ by: side, t: this.now(), x: txt }); x.msgs = x.msgs.slice(-40); this.saveT(x); const o = u.id === x.driver ? x.rider : x.driver; this.note(o, 'msg', u.name, txt, { trip: x.id }); const b = this.u(o); if (b.bot) this.botq(3e3, o, x.id, 'msg'); }
  // a card gives its value once. The same person sending it again after a lost answer is told it already went in.
  on_card(u, a) {
    const c = this.cfg, rd = a.r === 'r'; bad(rd ? !c.wallet : !u.d || u.d.st === 'new', rd ? 'wal_off' : 'stage'); const t = this.now(), l = u.cl || { n: 0, t: 0 }; bad(l.n >= 5 && t - l.t < T.cardLock, 'card_lock', { left: T.cardLock - (t - l.t) }); const n = digits(a.num).replace(/\D/g, ''), h = sha('card' + n), k = this.s.get('g:' + h);
    if (n.length !== 16 || !k) { u.cl = { n: (t - l.t < T.cardLock ? l.n : 0) + 1, t }; this.saveU(u); if (u.cl.n === 5) this.noteM('flag', 'محاولات بطاقات خاطئة', u.name); return { err: 'card', left: 5 - u.cl.n }; }
    if (k.by === u.id) return { val: k.val, again: true, side: k.r ? 'r' : 'd' }; bad(k.by, 'card_used', { t: k.t }); const b = this.s.get('b:' + k.b); bad(b.st !== 'on' || k.void, b.st === 'on' ? 'card_void' : 'card_off');
    k.by = u.id; k.t = t; if (rd) k.r = 1; this.s.put('g:' + h, k); b.used++; this.s.put('b:' + b.id, b); u.cl = null; const v = k.val * D; if (rd) { this.wal(u).bal += v; this.ledR(u, 'card', v, `البطاقة ${k.sn}`); } else { this.addTop(u, v); u.d.bal += v; this.cashNote(u, u.d.bal - v); this.led(u, 'card', v, `البطاقة ${k.sn}`); } moneyLine(this, 'card', v, u.id, k.sn, rd ? { r: 1 } : null); this.saveU(u); this.mg(); return { val: k.val };
  }
  on_topask(u, a) { bad(!u.d, 'state'); const v = num(a.v, 5, 1000); bad(!v, 'amount'); const x = this.ix; x.asks = x.asks.filter(q => q.u !== u.id); x.asks.push({ u: u.id, v: Math.round(v), how: a.how === 'bank' ? 'bank' : 'cash', t: this.now() }); this.s.put('ix', x); this.noteM('top', 'طلب شحن رصيد', `${u.name}، ${Math.round(v)} د.ل`); this.dirty.add(u.id); }

  // ---- manager
  on_m_docs(u, a) { return { docs: [0, 1, 2, 3, 4].map(i => this.s.get(`f:${a.id}:${i}`)) }; }
  on_m_driver(u, a) {
    const v = this.u(a.id), t = this.now(); bad(!v || !v.d, 'gone'); const d = v.d;
    if (a.do === 'ok') { bad(!['review', 'stop'].includes(d.st) || d.docs.some(x => !x), 'state'); d.st = 'ok'; d.stop = null; d.until = null; if (!d.ok) { d.ok = t; d.freeUntil = this.cfg.freeDays ? t + this.cfg.freeDays * DAY : 0; } this.note(v.id, 'okd', 'وافقت الإدارة على حسابك', 'افتح «متاح» لتستقبل الطلبات'); }
    else if (a.do === 'fix') { d.st = 'fix'; d.why = clean(a.why, 120); this.note(v.id, 'info', 'أوراقك تحتاج تعديلًا', d.why); }
    else if (a.do === 'no') { d.st = 'no'; d.why = clean(a.why, 120); this.note(v.id, 'cancel', 'لم تقبل الإدارة طلبك', d.why); }
    else if (a.do === 'warn') this.note(v.id, 'info', 'تنبيه من الإدارة', clean(a.why, 160) || 'كثرت الإلغاءات بعد الوصول');
    else if (a.do === 'pause') { bad(v.cur, 'busy'); d.until = t + 3 * DAY; if (d.online) this.offline(v, d); this.note(v.id, 'cancel', 'أوقفت الإدارة حسابك 3 أيام', clean(a.why, 160)); }
    else if (a.do === 'stop') { bad(v.cur, 'busy'); d.st = 'stop'; d.stop = clean(a.why, 160) || 'قرار الإدارة'; if (d.online) this.offline(v, d); this.note(v.id, 'cancel', 'أوقفت الإدارة حسابك', d.stop); }
    else if (a.do === 'clear') { d.cx = []; v.tk = []; delete d.fkt; } else throw new Err('op');
    this.ixDel('review', v.id); if (a.do !== 'ok' && a.do !== 'fix' && a.do !== 'no') this.ixDel('flags', v.id); this.saveU(v); this.mg();
  }
  on_m_top(u, a) { const v = this.u(a.id), x = Number(a.v), rd = a.r === 'r'; bad(!v || v.gone || !rd && !v.d, 'gone'); bad(!Number.isInteger(x) || x < 1 || x > 2000, 'amount'); const how = a.how === 'bank' ? 'شحن بتحويل مصرفي' : 'شحن نقدي'; if (rd) this.topR(v, x * D, how); else { this.addTop(v, x * D); v.d.bal += x * D; this.cashNote(v, v.d.bal - x * D); this.led(v, 'top', x * D, how); this.saveU(v); } this.book('cash', x * D); moneyLine(this, a.how === 'bank' ? 'bank' : 'cash', x * D, v.id, '', rd ? { r: 1 } : null); if (!rd) { const q = this.ix; q.asks = q.asks.filter(k => k.u !== v.id); this.s.put('ix', q); } this.note(v.id, 'coin', `أُضيف ${x} د.ل إلى رصيدك`, 'سجّله المدير', { side: rd ? 'r' : 'd' }); this.mg(); }
  on_m_back(u, a) {
    const v = this.u(a.id), x = Math.round(Number(a.v) * D), rd = a.r === 'r'; bad(!v || !rd && !v.d, 'gone'); bad(!(x > 0) || x > (rd ? this.avail(v) : v.d.bal), 'amount'); if (rd) bad(v.cur && this.t(v.cur).rider === v.id && this.t(v.cur).pay === 'wallet' && this.t(v.cur).st === 'open', 'busy');
    if (rd) { v.w.bal -= x; this.ledR(v, 'back', -x, 'أعادته الإدارة نقدًا'); } else { this.take$(v, x, 'fee'); v.d.bal -= x; this.led(v, 'back', -x, 'أعادته الإدارة نقدًا'); } this.saveU(v); this.book('cash', -x); moneyLine(this, 'back', -x, v.id, '', rd ? { r: 1 } : null); this.note(v.id, 'info', `أُعيد إليك ${x / D} د.ل نقدًا`, '', { side: rd ? 'r' : 'd' }); this.mg(); }
  on_m_cards(u, a) {
    const val = Number(a.val), n = Number(a.n), pct = num(a.pct, 0, 20) || 0; bad(!VALS.includes(val) || !Number.isInteger(n) || n < 1 || n > 100, 'amount'); const id = this.seq(), nums = []; let sn = this.s.get('sn') || 0;
    for (let i = 0; i < n; i++) { let c, h; do { c = this.dig(16); h = sha('card' + c); } while (this.s.get('g:' + h)); sn++; const s = String(sn).padStart(4, '0'); this.s.put('g:' + h, { b: id, val, sn: s }); nums.push([s, c]); } this.s.put('sn', sn);
    this.s.put('b:' + id, { id, no: this.s.range('b:').length + 1, val, n, pct, shop: clean(a.shop, 40), st: 'new', used: 0, void: 0, t: this.now(), nums, hs: nums.map(x => sha('card' + x[1])) }); this.mg(); return { id };
  }
  due(b) { return Math.round(b.val * b.n * D * (100 - b.pct) / 100); }
  on_m_batch(u, a) {
    const b = this.s.get('b:' + a.id); bad(!b, 'gone'); if (a.do === 'on') { bad(b.st !== 'new', 'state'); b.st = 'on'; b.ton = this.now(); this.book('cash', this.due(b)); this.book('discount', b.val * b.n * D - this.due(b)); this.acc('disc', this.due(b) - b.val * b.n * D, `ربح المحل، الدفعة ${b.no}`); moneyLine(this, 'sale', this.due(b), null, `الدفعة ${b.no}${b.shop ? '، ' + b.shop : ''}`); }
    else if (a.do === 'print') { bad(!b.nums, 'state'); return { nums: b.nums }; } else if (a.do === 'wipe') { bad(b.st !== 'on', 'state'); b.nums = null; }
    else if (a.do === 'void') { // what was not used yet is cancelled; money for it goes back to the shop
      bad(b.st === 'void', 'state'); if (b.st === 'on') { const left = b.n - b.used - b.void; this.book('cash', -Math.round(left * b.val * D * (100 - b.pct) / 100)); if (left) moneyLine(this, 'void', -Math.round(left * b.val * D * (100 - b.pct) / 100), null, `الدفعة ${b.no}`); const ds = left * b.val * D - Math.round(left * b.val * D * (100 - b.pct) / 100); this.book('discount', -ds); this.acc('disc', ds, `أُلغيت بطاقات الدفعة ${b.no}`); } b.st = 'void'; b.nums = null; }
    else if (a.do === 'one') { bad(b.st !== 'on', 'state'); const h = b.hs.find(x => { const g = this.s.get('g:' + x); return g.sn === String(a.sn).padStart(4, '0'); }); const g = h && this.s.get('g:' + h); bad(!g || g.by || g.void, 'card_used'); g.void = true; this.s.put('g:' + h, g); b.void++; const back = Math.round(b.val * D * (100 - b.pct) / 100); this.book('cash', -back); this.book('discount', -(b.val * D - back)); this.acc('disc', b.val * D - back, `أُلغيت البطاقة ${g.sn}`); moneyLine(this, 'void', -back, null, `الكرت ${g.sn}`); }
    else throw new Err('op'); this.s.put('b:' + b.id, b); this.mg();
  }
  unread(u) { const c = { r: 0, d: 0 }; for (const n of this.s.get('n:' + u.id) || []) if (n.t > (u.ns?.[n.s] || 0)) c[n.s]++; return c; }
  // the ride history: rides taken as a rider and rides driven stay two lists, newest first, and one ride opens in full for its own two people only
  on_rides(u, a) { return history(this, u, a.r === 'd' ? 'd' : 'r', Math.max(0, +a.at || 0)); }
  on_ride(u, a) {
    const x = this.t(String(a.id)), me = x && (a.r === 'd' ? x.driver === u.id && 'd' : x.rider === u.id && 'r'); bad(!me || ['open', 'booked', ...LIVE].includes(x.st), 'gone'); const v = x.driver && this.u(x.driver), r = this.u(x.rider), one = s => String(s || '').split(' ')[0];
    const o = { id: x.id, me, st: x.st, by: x.by, pay: x.pay || 'cash', why: x.why || '', from: x.from.t, to: x.to.t, inter: !!x.inter, back: !!x.back, pax: x.pax, when: x.when || null, note: x.note || '', other: me === 'r' && x.other ? x.other.name : null, us: x.us, p: x.price || 0, t0: x.t0, tfix: x.tfix || null, tar: x.tar || null, tst: x.tst || null, tpay: x.tpay || null, tend: x.tend, who: me === 'r' ? (v ? one(v.name) : null) : one(r.name), calls: (l => l.length ? { n: l.length, s: l.reduce((a, c) => a + c.s, 0) } : null)((x.clog || []).filter(c => c.s)) };
    if (me === 'r') { o.car = v && v.d ? [[v.d.car, this.yearOf(v)].filter(Boolean).join(' '), v.d.color, v.d.plate].filter(Boolean) : null; o.n = x.rr || null; } else { o.fee = x.fee || 0; o.pct = x.pct ?? null; } return o;
  }
  // each person reads only his own lines; the manager reads all
  on_rep(u, a) { bad(a.u && a.u !== u.id, 'auth'); const kind = a.role === 'd' && u.d ? 'd' : 'r'; return a.kind === 'st' ? statement(this, a, u, kind) : report(this, a, { id: u.id, kind }); }
  on_m_rep(u, a) { return report(this, a); }
  on_m_batchview(u, a) { const b = this.s.get('b:' + a.id); bad(!b, 'gone'); return { cards: b.hs.map(h => { const g = this.s.get('g:' + h); return { sn: g.sn, by: g.by ? this.u(g.by).name : null, t: g.t || null, void: !!g.void }; }) }; }
  on_m_cfg(u, a) {
    const c = this.cfg; if (a.prices) for (const [k, v] of Object.entries(a.prices)) { bad(!(k in c.prices) || !Number.isInteger(v) || v < 1 || v > 500, 'price'); c.prices[k] = v; } if (a.inside != null) { bad(!Number.isInteger(a.inside) || a.inside < 1 || a.inside > 100, 'price'); c.inside = a.inside; } if (a.outer != null) { bad(!Number.isInteger(a.outer) || a.outer < 1 || a.outer > 200, 'price'); c.outer = a.outer; }
    if (a.callM != null) { bad(!NEARS.includes(a.callM), 'price'); c.callM = a.callM; } if (a.fee != null) { const f = num(a.fee, 0, 30); bad(f == null, 'price'); c.fee = f; } if (a.inter != null) c.inter = !!a.inter; if (a.freeDays != null) { const f = num(a.freeDays, 0, 120); bad(f == null, 'price'); c.freeDays = Math.round(f); } if (a.phone != null) { const p = a.phone === '' ? '' : phoneOf(a.phone); bad(p === null, 'phone'); c.phone = p; }
    if (a.open) for (const [k, v] of Object.entries(a.open)) { const z = c.zones.find(q => q.id === k); bad(!z, 'zone'); const was = z.open; z.open = !!v; if (z.open && !was) for (const [, q] of this.s.range('u:')) if ((q.tell || []).includes(k)) { q.tell = q.tell.filter(y => y !== k); this.saveU(q); this.note(q.id, 'info', `افتتحنا ${z.name}`, 'يمكنك الطلب الآن', { side: 'r' }); } }
    if (a.pin) { const z = c.zones.find(q => q.id === a.pin.id), lat = num(a.pin.lat, 30, 34), lng = num(a.pin.lng, 19, 24); bad(!z || lat == null || lng == null, 'zone'); z.lat = lat; z.lng = lng; z.r = num(a.pin.r, 500, 30000) || z.r || 3000; }
    if (a.name) { const z = c.zones.find(q => q.id === a.name.id), n = clean(a.name.name, 24); bad(!z || !n || c.zones.some(q => q !== z && norm(q.name) === norm(n)), 'zone'); if (norm(z.name) !== norm(n)) z.aka = [...new Set([z.name, ...(z.aka || [])])].slice(0, 6); z.name = n; }
    if (a.zone) { const n = clean(a.zone.name, 24); bad(!n || c.zones.length > 24 || c.zones.some(z => norm(z.name) === norm(n)), 'zone'); const id = 'z' + this.seq(); c.zones.splice(c.zones.findIndex(z => z.inter), 0, { id, name: n, lat: num(a.zone.lat, 30, 34), lng: num(a.zone.lng, 19, 24), r: num(a.zone.r, 500, 30000) || 3000, open: false }); c.prices['abyar|' + id] = num(a.zone.price, 1, 500) || 15; }
    for (const k of ['wallet', 'cash']) if (a[k] != null) c[k] = !!a[k]; bad(!c.wallet && !c.cash, 'pay_one'); if (a.wa != null) { const p = a.wa === '' ? '' : phoneOf(a.wa); bad(p === null, 'phone'); c.wa = p; } if (a.outMin != null) { const f = num(a.outMin, 0, 500); bad(f == null, 'price'); c.outMin = Math.round(f); } if (a.feeNote != null) { bad(!['off', 'each', 'day'].includes(a.feeNote), 'op'); c.feeNote = a.feeNote; }
    this.s.put('cfg', c); if (a.bots != null) this.setBots(!!a.bots); for (const id of this.ix.online) this.dirty.add(id); this.cfgV = (this.cfgV || 0) + 1; this.dirty.add('*');
  }
  on_m_cmp(u, a) {
    const c = this.s.get('x:' + a.id); bad(!c || c.st !== 'open', 'gone'); const x = this.t(c.trip), t = this.now(); c.st = 'done'; c.how = a.do; c.tdone = t;
    if (a.do === 'refund') { const v = Number(a.v), d = this.u(x.driver); bad(!Number.isInteger(v) || v < 1 || v > x.price, 'amount'); c.v = v;
      if (x.pay === 'wallet' && x.st === 'done') { // paid from the wallet: it goes back the same way, at once
        const r = this.u(x.rider), V = v * D; bad(!d.bot && d.d.bal < V, 'drv_bal', { have: d.d.bal }); bad(r.gone, 'gone'); if (d.bot) this.book('trial', V); else { this.take$(d, V, 'fee'); d.d.bal -= V; this.led(d, 'ref', -V, `أُعيدت إلى الراكب، ${x.from.t} إلى ${x.to.t}`, x.id); this.saveU(d); this.note(d.id, 'info', `أُعيد ${v} د.ل من رصيدك إلى الراكب`, 'قرار الإدارة في الشكوى', { side: 'd' }); } if (!r.bot) { this.wal(r).bal += V; this.ledR(r, 'ref', V, `أعاده السائق، ${x.from.t} إلى ${x.to.t}`, x.id); this.saveU(r); this.note(r.id, 'coin', `عاد ${v} د.ل إلى رصيدك`, 'قرار الإدارة في شكواك', { side: 'r' }); } }
      else { this.note(d.id, 'info', `أعد ${v} د.ل إلى الراكب`, 'قرار الإدارة في الشكوى'); this.note(x.rider, 'info', `سيعيد السائق ${v} د.ل`, 'قرار الإدارة في شكواك', { side: 'r' }); } }
    else if (a.do === 'settled') { const r = this.u(x.rider); r.blocked = null; this.saveU(r); this.note(r.id, 'info', 'عادت طلباتك', 'أُغلق بلاغ الأجرة', { side: 'r' }); } else this.note(c.by, 'info', 'أغلقت الإدارة البلاغ', clean(a.why, 120), { trip: c.trip }); this.s.put('x:' + a.id, c); this.ixDel('cmp', a.id); this.mg();
  }

  // ---- time: everything that happens by itself
  nextAt() { const x = this.ix, a = []; for (const i of x.open) { const t = this.t(i); a.push(t.exp); if (t.next) a.push(t.next); if (t.way === 'now') a.push(t.fast); for (const o of Object.values(t.off)) if (['on', 'ctr', 'kept'].includes(o.st)) a.push(o.exp); } for (const i of x.live) { const t = this.t(i); if (t.st === 'pay') a.push(t.tpay + T.autopay); } for (const i of x.booked) { const t = this.t(i); a.push(t.warned ? t.when + HOUR : t.when - T.before); } for (const b of x.botq) a.push(b.at); if (this.botsOn() && this.botWant()) a.push((this.s.get('botr') || 0)); a.push(...this.outNext(), ...this.callNext()); return a.length ? Math.min(...a) : null; }
  tick() {
    const t = this.now(); for (const i of [...this.ix.open]) {
      let x = this.t(i); if (x.st !== 'open') continue; let ch = false; for (const [id, o] of Object.entries(x.off)) if (['on', 'ctr', 'kept'].includes(o.st) && o.exp <= t) { if (o.st === 'ctr') { o.st = 'kept'; o.exp = this.longer(x, t + T.offer); } else o.st = 'late'; ch = true; this.dirty.add(id); } if (ch) this.saveT(x);
      if (x.next && x.next <= t) { this.wave(x); x = this.t(i); } if (x.way === 'now' && (x.fast <= t || this.done(x))) { this.turn(x); x = this.t(i); } if (x.exp <= t) { this.close(x, 'expired', 'time'); this.note(x.rider, 'info', 'لم يكتمل الطلب', Object.keys(x.off).length ? 'انتهت الأسعار دون اختيار' : 'لا سائق متاح الآن، حاول بعد قليل', { trip: x.id, no: 1 }); } }
    for (const i of [...this.ix.live]) { const x = this.t(i); if (x.st === 'pay' && x.tpay + T.autopay <= t) this.settle(x, this.u(x.driver)); }
    for (const i of [...this.ix.booked]) { const x = this.t(i); if (!x.warned && x.when - T.before <= t) { x.warned = true; this.saveT(x); for (const id of [x.rider, x.driver]) this.note(id, 'won', 'موعد مشوارك بعد نصف ساعة', `${x.from.t} إلى ${x.to.t}`, { trip: x.id }); } else if (x.warned && x.when + HOUR <= t) { this.close(x, 'cancelled', 'time'); this.note(x.rider, 'cancel', 'أُلغي الحجز', 'لم يبدأ في موعده'); this.note(x.driver, 'cancel', 'أُلغي الحجز', 'لم يبدأ في موعده'); } }
    this.outTick(t); this.callTick(t); if (this.botTick) this.botTick(t); return this.nextAt();
  }
  botsOn() { return false; } botWant() { return false; } setBots() {} botAsk() {} botTurn() {} botSee() {} botSaw() {} botGo() {}
  botq(ms, id, trip, act, x) { const q = this.ix; q.botq.push({ at: this.now() + ms, id, trip, act, x }); this.s.put('ix', q); }

  // ---- what each person may see. A rider never gets a phone number, nor a driver the rider's.
  yearOf(v) { return v.d && v.d.yr || null; }
  pub(v) { return { id: v.id, name: v.name, rate: v.rn ? Math.round(v.rs / v.rn * 10) / 10 : null, trips: v.d ? v.d.trips : null, car: v.d && v.d.car, yr: this.yearOf(v) || undefined, color: v.d && v.d.color, plate: v.d && v.d.plate, bot: !!v.bot || undefined }; }
  tripFor(x, uid) {
    const me = uid === x.rider ? 'r' : 'd', o = { id: x.id, st: x.st, me, from: x.from, to: x.to, us: x.us, lo: x.lo, hi: x.hi, way: x.way, ask: x.ask, fast: x.fast, turn: x.turn, moved: x.moved, re: x.re, note: x.note, inter: x.inter, when: x.when, pax: x.pax, back: x.back, other: x.other && { name: x.other.name }, pay: x.pay, price: x.price, eta: x.eta, t0: x.t0, exp: x.exp, tfix: x.tfix, tar: x.tar, tst: x.tst, tend: x.tend, by: x.by, why: x.why, msgs: x.msgs, rated: x.rr || null, cok: !!x.cok, cl: x.cl ? { id: x.cl.id, by: x.cl.by, st: x.cl.st, t: x.cl.t, ton: x.cl.ton } : null, clog: (x.clog || []).map(c => ({ by: c.by, t: c.t, s: c.s, e: c.e })) };
    if (me === 'r') { o.seen = x.seen.length; o.eye = x.st === 'open' ? this.eyes(x) : 0; o.off = Object.entries(x.off).filter(([, f]) => ON.includes(f.st) && !f.held).map(([id, f]) => ({ ...this.pub(this.u(id)), p: f.p, eta: f.eta, st: f.st, c: f.c, cu: f.cu, was: f.was, exp: f.exp })).sort((a, b) => cost(a) - cost(b) || a.p - b.p); if (x.driver) { const v = this.u(x.driver); o.drv = this.pub(v); if (LIVE.includes(x.st) && v.d.loc) o.loc = { lat: v.d.loc.lat, lng: v.d.loc.lng, h: v.d.loc.h, t: v.d.loc.t }; } }
    else { const r = this.u(x.rider); o.rdr = { name: r.name, bot: !!r.bot || undefined }; o.fee = x.fee; } return o;
  }
  reqFor(x, v) { const o = x.off[v.id]; return { id: x.id, from: x.from, to: x.to, us: x.us, lo: x.lo, hi: x.hi, way: x.way, fast: x.fast, moved: x.moved, note: x.note, inter: x.inter, when: x.when, pax: x.pax, back: x.back, other: !!x.other, pay: x.pay, t0: x.t0, exp: x.exp, n: x.seen.length, m: x.from.lat != null && v.d.loc ? Math.round(meters(v.d.loc, x.from)) : null, off: o ? { p: o.p, c: o.c, st: o.st, exp: o.exp, held: o.held } : null }; }
  cfgFor() { const c = this.cfg; return { zones: c.zones, prices: c.prices, inside: c.inside, outer: c.outer, minPct: c.minPct, maxPct: c.maxPct, fee: c.fee, callM: c.callM, low: c.low, inter: c.inter, bots: c.bots, phone: c.phone, freeDays: c.freeDays, wallet: c.wallet, cash: c.cash, wa: c.wa, shops: c.shops.filter(s => !s.hide), banks: c.banks.filter(b => !b.hide), outMin: c.outMin }; }
  view(uid) {
    const u = this.u(uid); if (!u || u.gone) return { out: true }; const x = this.ix, t = this.now(), v = { now: t, me: { id: u.id, name: u.name, phone: u.phone, sos: u.sos, places: u.places, blocked: u.blocked, rate: u.rn ? Math.round(u.rs / u.rn * 10) / 10 : null, mgr: x.mgr === uid, tell: u.tell || [], agr: u.agr || {}, nn: this.unread(u), hn: this.helpN(u.id) }, cfg: this.cfgFor(), trip: null, reqs: [] };
    if (u.cur) { const c = this.t(u.cur); v.trip = this.tripFor(c, uid); } else if (u.last) v.last = this.tripFor(this.t(u.last), uid);
    v.booked = x.booked.map(i => this.t(i)).filter(q => q.rider === uid || q.driver === uid).map(q => this.tripFor(q, uid)); v.hist = (this.s.get('h:' + uid) || []).slice(0, 8).map(i => { const q = this.t(i); return q && { id: q.id, me: q.rider === uid ? 'r' : 'd', from: q.from, to: q.to, st: q.st, price: q.price, t: q.tend, inter: q.inter, pay: q.pay, who: q.rider === uid ? (q.driver ? this.u(q.driver).name : null) : this.u(q.rider).name, by: q.by }; }).filter(Boolean);
    if (u.d) { const d = u.d, c = this.cfg; v.d = { st: d.st, why: d.why, stop: d.stop, until: d.until > t ? d.until : null, car: d.car, yr: d.yr || null, color: d.color, plate: d.plate, docs: d.docs, online: d.online, bal: d.bal, ern: this.ern(u), zones: d.zones, back: d.back, inter: d.inter, trips: d.trips, freeUntil: d.freeUntil, wfee: d.wk === weekKey(t) ? d.wfee : 0, day: d.dk === dayKey(t) ? d.day : { n: 0, s: 0 }, ask: x.asks.find(q => q.u === uid) || null, lock: u.cl && u.cl.n >= 5 && t - u.cl.t < T.cardLock ? u.cl.t + T.cardLock : null, sent: d.sent, poor: this.noCash(u), bank: u.bank ? { l4: u.bank.l4, bk: u.bank.bk, keep: u.bank.keep } : null, out: (o => o ? this.outFor(o) : null)(this.outs(u).find(o => ['ask', 'ok', 'paid'].includes(o.st))), outs: (this.s.get('os:' + uid) || []).length, loc: d.loc && { lat: d.loc.lat, lng: d.loc.lng } }; v.led = this.moves(uid, 'd', 0, 8).rows;
      if (d.online && !u.cur) v.reqs = x.open.map(i => this.t(i)).filter(q => q.seen.includes(uid) && !q.skip.includes(uid) && q.off[uid]?.st !== 'lost' && !(q.off[uid]?.st === 'no' && q.lo === q.hi) && (c.inter || !q.inter)).map(q => this.reqFor(q, u)); }
    if (u.w || this.cfg.wallet) { v.w = { bal: u.w ? u.w.bal : 0, hold: u.w ? u.w.hold : 0, lock: u.cl && u.cl.n >= 5 && t - u.cl.t < T.cardLock ? u.cl.t + T.cardLock : null }; v.wled = this.moves(uid, 'r', 0, 6).rows; }
    if (x.mgr === uid) v.m = this.mview(x, t); return v;
  }
  /** whose money it all is. `acc` is the management's own; `owed` is everyone else's: wallets, cards not used yet, and requests not paid out yet. cash + trial = owed + acc, always. */
  money() {
    const m = this.s.get('money') || { cash: 0, income: 0, discount: 0 }; let drivers = 0, riders = 0, cards = 0, outs = 0; for (const [, u] of this.s.range('u:')) if (!u.bot) { if (u.d) drivers += u.d.bal; if (u.w) riders += u.w.bal; } for (const [, b] of this.s.range('b:')) if (b.st === 'on') cards += (b.n - b.used - b.void) * b.val * D; for (const i of this.ix.outs) { const o = this.o(i); if (['ask', 'ok'].includes(o.st)) outs += o.v; }
    return { trial: 0, ...m, acc: m.acc ?? m.income - m.discount, drivers, riders, cards, outs, owed: drivers + riders + cards + outs };
  }
  mview(x, t) {
    const us = this.s.range('u:').map(e => e[1]).filter(u => u.d && !u.gone), days = []; for (let i = 6; i >= 0; i--) { const k = dayKey(t - i * DAY); days.push({ k, ...(this.s.get('d:' + k) || {}) }); }
    return { today: days[6], days, money: this.money(), drivers: us.map(u => ({ ...this.pub(u), phone: u.phone, agr: u.agr?.d, st: u.d.st, stop: u.d.stop, until: u.d.until > t ? u.d.until : null, online: u.d.online, busy: !!u.cur, bal: u.d.bal, docs: u.d.docs, zones: u.d.zones, cx: (u.d.cx || []).filter(k => k.late && k.t > t - 7 * DAY).length, tk: this.tries(u), fk: !!u.d.fkt && t - u.d.fkt < 7 * DAY, loc: u.d.online && u.d.loc ? { lat: u.d.loc.lat, lng: u.d.loc.lng } : null })),
      live: x.live.map(i => { const q = this.t(i); return { id: q.id, st: q.st, from: q.from, to: q.to, price: q.price, d: this.u(q.driver).name, r: this.u(q.rider).name, t: q.tst || q.tfix }; }), open: x.open.length, booked: x.booked.length, review: x.review, asks: x.asks.map(a => ({ ...a, name: this.u(a.u).name, bal: this.u(a.u).d.bal })), flags: x.flags,
      codes: x.codes.map(p => ({ p, c: this.s.get('c:' + p) })).filter(q => q.c && t - q.c.t < T.code && q.c.tries < 5).map(q => ({ phone: q.p, name: q.c.name || (this.s.get('p:' + q.p) && this.u(this.s.get('p:' + q.p)).name), code: q.c.code, role: q.c.role, exp: q.c.t + T.code })),
      cmp: x.cmp.map(i => { const c = this.s.get('x:' + i), q = this.t(c.trip); return { ...c, by: this.u(c.by).name, from: q.from.t, to: q.to.t, price: q.price, pay: q.pay, d: q.driver && this.u(q.driver).name, did: q.driver, r: this.u(q.rider).name, mins: q.tst && q.tpay ? Math.round((q.tpay - q.tst) / MIN) : null }; }),
      batches: this.s.range('b:', { rev: true, limit: 12 }).map(([, b]) => ({ id: b.id, no: b.no, val: b.val, n: b.n, pct: b.pct, shop: b.shop, st: b.st, used: b.used, void: b.void, t: b.t, due: this.due(b), nums: !!b.nums })), set: { cash: this.cfg.cash, wallet: this.cfg.wallet, wa: this.cfg.wa, shops: this.cfg.shops, banks: this.cfg.banks, outMin: this.cfg.outMin, feeNote: this.cfg.feeNote },
      outs: x.outs.map(i => this.forM(this.o(i))).sort((a, b) => a.t - b.t), talks: x.talks.map(k => { const h = this.s.get(k), sd = h.r || (h.k === 'w' ? 'r' : 'd'), v = this.u(h.u); return { key: k, name: v.name, side: sd, bal: sd === 'd' ? v.d?.bal || 0 : v.w?.bal || 0, sub: h.sub || null, k: h.k, bad: h.k === 'o' && !!this.o(h.i)?.bad, t: h.t, x: h.msgs.at(-1).x, by: h.msgs.at(-1).by }; }), riders: this.s.range('u:').map(e => e[1]).filter(u => !u.bot && !u.gone).map(u => ({ id: u.id, name: u.name, phone: u.phone, bal: u.w ? u.w.bal : 0, hold: u.w ? u.w.hold : 0, tk: this.tries(u) })).sort((a, b) => b.bal - a.bal || (a.id < b.id ? 1 : -1)).slice(0, 150), asked: Object.fromEntries(this.cfg.zones.map(z => [z.id, this.s.get('ask:' + z.id) || 0])) };
  }
  take() { const r = { dirty: [...this.dirty], notes: this.notes, locs: this.locs, sigs: this.sigs, kick: this.kick }; this.kick = []; this.sigs = []; this.dirty = new Set(); this.notes = []; this.locs = []; return r; }
}
Object.assign(Engine.prototype, WALLET, CALLS);
