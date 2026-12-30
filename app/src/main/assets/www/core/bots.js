// Invented drivers and riders for the trial, so one person can try either side alone. They carry no money and never count in the accounts.
import { Engine, T, meters } from './engine.js';
const CARS = [['ناجي', 'تويوتا كورولا', 'بيضاء', '5-00123', 32.1921, 20.6003, 48, 10, 2015], ['فرج', 'هوندا سيفيك', 'زرقاء', '5-00456', 32.1838, 20.5925, 49, 10, 2018], ['صالح', 'كيا سيراتو', 'رمادية', '5-00789', 32.1990, 20.6005, 43, 10, 2012], ['سالم', 'هيونداي إلنترا', 'سوداء', '5-00321', 32.1779, 20.5861, 0, 0, 2010]];
const RIDERS = ['طارق', 'يونس'];
const TRIPS = [[['مستشفى الأبيار', 32.19297, 20.59529], ['السوق', 32.18453, 20.59394]], [['المسجد الكبير', 32.18471, 20.59746], ['مدخل الأبيار الشمالي', 32.2030, 20.6020]], [['خلف المخبز القديم', null, null], ['بومريم', null, null]], [['صندوق الضمان الاجتماعي', 32.17896, 20.58888], ['مسجد جبل عرفات', 32.19754, 20.60137]]];
export class City extends Engine {
  yearOf(v) { return v.bot ? (CARS.find(c => c[0] === v.name) || [])[8] || null : super.yearOf(v); }
  botsOn() { return this.cfg.bots; }
  setBots(on) {
    const c = this.cfg; if (c.bots === on) return; c.bots = on; this.s.put('cfg', c); const x0 = this.s.get('bots');
    if (on) { let ids = x0; if (!ids) { ids = { d: [], r: [] }; for (const [n, car, color, plate, lat, lng, rs, rn] of CARS) { const u = this.newU(n, '', { bot: true, rs, rn }); u.d = { st: 'ok', car, color, plate, bal: 0, docs: [1, 1, 1, 1, 1], zones: this.cfg.zones.filter(z => !z.inter).map(z => z.id).concat('marj', 'benghazi'), back: true, inter: true, online: false, trips: rn * 2, freeUntil: 8e15, home: { lat, lng }, loc: null }; this.saveU(u); ids.d.push(u.id); } for (const n of RIDERS) ids.r.push(this.newU(n, '', { bot: true }).id); this.s.put('bots', ids); }
      for (const id of ids.d) { const u = this.u(id); u.cur = u.cur || null; u.d.online = true; u.d.loc = { ...u.d.home, t: this.now() }; this.saveU(u); this.ixAdd('online', id); } this.s.put('botr', this.now() + 6e3); }
    else if (x0) for (const id of x0.d) { const u = this.u(id); if (!u.cur) this.off(u); }
    this.mg();
  }
  dueFree() { const x = this.ix; return x.online.map(i => this.u(i)).filter(u => !u.bot && !u.cur && this.isUp(u.id)); }
  botWant() { const ids = this.s.get('bots'); if (!ids || !this.dueFree().length) return false; return !this.ix.open.some(i => ids.r.includes(this.t(i).rider)) && ids.r.some(r => !this.u(r).cur); }
  // two of every three «now» requests are taken by an invented driver; the third is left alone, so the turn into offers can be seen too
  botAsk(x) { if (x.way !== 'now' || this.u(x.rider).bot) return; const ids = this.s.get('bots'); if (!ids) return; ids.w = (ids.w || 0) + 1; this.s.put('bots', ids); x.none = ids.w % 3 === 0; this.saveT(x); }
  botSee(x, v) { if (this.u(x.rider).bot) return; const k = this.s.get('bots').d.indexOf(v.id); this.botq(900 + k * 800, v.id, x.id, 'eye'); if (x.way === 'now' && !x.none) this.botq(6e3 + k * 2e3, v.id, x.id, 'take', k); else this.botq(2500 + k * 2200, v.id, x.id, 'offer', k); }
  botTurn(x, had) { if (this.u(x.rider).bot) { if (had.length) this.botSaw(x, had[0]); return; } const d = this.s.get('bots')?.d || []; for (const id of x.seen) if (d.includes(id) && !x.off[id]) this.botq(1500, id, x.id, 'offer', d.indexOf(id)); }
  botSaw(x, d) { this.botq(4e3, x.rider, x.id, 'choose', d); }
  botGo(x, v) { const inter = x.inter ? 1.5 : 1; this.botq(2e3, v.id, x.id, 'mv', { leg: 'to', k: 1, n: Math.round(9 * inter) }); }
  botTick(t) {
    const q = this.ix, due = q.botq.filter(b => b.at <= t); if (due.length) { q.botq = q.botq.filter(b => b.at > t); this.s.put('ix', q); for (const b of due) { try { this.botDo(b); } catch (e) { if (!e.code) throw e; } } }
    if (this.botsOn() && this.botWant() && (this.s.get('botr') || 0) <= t) { const ids = this.s.get('bots'), r = ids.r.map(i => this.u(i)).find(u => !u.cur), n = (ids.k || 0); ids.k = n + 1; this.s.put('bots', ids); const [f, g] = TRIPS[n % TRIPS.length], P = ([t, lat, lng]) => ({ t, lat, lng }); this.s.put('botr', t + 25e3);
      if (r.blocked) { r.blocked = null; this.saveU(r); } try { this.on_ask(this.u(r.id), { from: P(f), to: P(g), note: n % 2 ? '' : 'أنا أمام البوابة الرئيسية', z: 'abyar', way: n % 2 ? 'cmp' : 'now', pay: this.cfg.wallet && (!this.cfg.cash || n % 4 < 2) ? 'wallet' : 'cash' }); } catch (e) { if (!e.code) throw e; } }
  }
  botDo(b) {
    const x = this.t(b.trip), v = this.u(b.id); if (!x || !v) return;
    if (b.act === 'offer' && x.st === 'open' && !v.cur) { const p = Math.max(x.lo, Math.min(x.hi, x.us + (x.way === 'now' ? [1, 1, 0, 2] : [0, 1, -1, 2])[b.x])); if (x.way !== 'now' || p > x.us) this.on_offer(v, { id: x.id, p, eta: [4, 6, 12, 9][b.x] }); }
    else if (b.act === 'take' && x.st === 'open' && !v.cur) this.on_offer(v, { id: x.id, p: x.us, eta: [4, 6, 12, 9][b.x] });
    else if (b.act === 'eye' && x.st === 'open' && !v.cur) this.on_see(v, { id: x.id });
    else if (b.act === 'again' && x.st === 'open' && !v.cur && x.off[v.id]?.st === 'no' && x.off[v.id].p > x.lo) this.on_offer(v, { id: x.id, p: x.off[v.id].p - 1, eta: x.off[v.id].eta });
    else if (b.act === 'ctr' && x.st === 'open') this.on_answer(v, { id: x.id, yes: this.s.get('bots').d.indexOf(v.id) % 2 === 0 });
    else if (b.act === 'choose' && x.st === 'open') { const o = x.off[b.x]; if (!o || o.held) return; if (o.st === 'kept' || o.p <= x.us + 1 || o.p - 1 < x.lo) this.on_pick(v, { d: b.x }); else if (o.st === 'on' && o.c == null) this.on_counter(v, { d: b.x, p: Math.max(x.lo, Math.min(x.us, o.p - 1)) }); }
    else if (b.act === 'msg' && v.cur === x.id) this.on_msg(v, { text: v.d ? 'وصلتني رسالتك، أنا قريب' : 'حسنًا، أنا بانتظارك' });
    else if (b.act === 'mv' && v.cur === x.id && ((b.x.leg === 'to' && x.st === 'go') || (b.x.leg === 'ride' && x.st === 'ride'))) {
      const f = b.x.k / b.x.n; if (b.x.leg === 'to' && !x.cok && x.from.lat != null && meters(v.d.loc, x.from) * (1 - f) <= this.cfg.callM) { x.cok = this.now(); this.saveT(x); } this.locs.push({ uid: x.rider, trip: x.id, leg: b.x.leg, f, eta: Math.max(1, Math.ceil((b.x.leg === 'to' ? x.eta : 7) * (1 - f))) });
      if (b.x.k < b.x.n) this.botq(3e3, v.id, x.id, 'mv', { ...b.x, k: b.x.k + 1 }); else if (b.x.leg === 'to') { if (x.from.lat != null) { v.d.loc = { lat: x.from.lat, lng: x.from.lng, t: this.now() }; this.saveU(v); } this.on_arrive(v, {}); this.botq(9e3, v.id, x.id, 'start'); } else { if (x.to.lat != null) { v.d.loc = { lat: x.to.lat, lng: x.to.lng, t: this.now() }; this.saveU(v); } this.on_end(v, {}); this.botq(12e3, v.id, x.id, 'paid'); } }
    else if (b.act === 'callyes') { if (x.cl?.id === b.x) this.on_callyes(v, { id: b.x }); }
    else if (b.act === 'callend') { if (x.cl?.id === b.x) this.on_callend(v, { id: b.x }); }
    else if (b.act === 'callme') { if (x.cok && !x.cl && ['go', 'arrived'].includes(x.st)) this.on_call(v); }
    else if (b.act === 'start' && x.cl) this.botq(5e3, v.id, x.id, 'start');   // the ride does not start in the middle of a call
    else if (b.act === 'start' && x.st === 'arrived') { this.on_start(v, {}); this.botq(3e3, v.id, x.id, 'mv', { leg: 'ride', k: 1, n: x.inter ? 14 : 10 }); }
    else if (b.act === 'paid' && x.st === 'pay') { this.on_paid(v); const w = this.u(v.id); if (this.botsOn()) { w.d.loc = { ...w.d.home, t: this.now() }; this.saveU(w); } else this.off(w); }
  }
}
