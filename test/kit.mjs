import { City } from '../server/src/bots.js'; import { MemStore } from '../server/src/store.js'; import { V } from '../server/src/terms.js';
export function seedRnd(s = 7) { return n => { const a = new Uint8Array(n); for (let i = 0; i < n; i++) { s = (s * 1103515245 + 12345) & 0x7fffffff; a[i] = s >> 16; } return a; }; }
export function world({ t = Date.UTC(2027, 0, 5, 14), seed } = {}) {
  const w = { t, up: new Set(), all: true }; w.s = new MemStore(); w.e = new City(w.s, { now: () => w.t, rnd: seedRnd(seed), isUp: id => w.all || w.up.has(id) });
  w.do = (u, op, a, cid) => w.e.handle(u, op, a, cid); w.err = (u, op, a) => { try { w.e.handle(u, op, a); return null; } catch (x) { if (!x.code) throw x; return x.code; } };
  w.go = ms => { const end = w.t + ms; for (let i = 0; i < 5000; i++) { const n = w.e.nextAt(); if (n == null || n > end) break; w.t = Math.max(w.t, n); w.e.tick(); } w.t = end; w.e.tick(); };
  w.v = u => w.e.view(u); w.notes = u => w.e.notes.filter(n => n.uid === u); w.take = () => w.e.take();
  w.mgr = w.do(null, 'claim', { phone: '0915550100', name: 'المدير', pin: '246810' }).uid; w.do(w.mgr, 'm_cfg', { wallet: false }); let k = 200;
  w.join = (name, role = 'r') => { const phone = '0925550' + k++; w.do(null, 'login', { phone, name, role }); const c = w.v(w.mgr).m.codes.find(q => q.phone === phone); const u = w.do(null, 'verify', { phone, code: c.code }).uid; if (w.yes !== false) for (const r of ['r', 'd']) w.do(u, 'agree', { r, v: V }); return u; };
  const IMG = 'data:image/jpeg;base64,/9j/4AAQ';
  w.driver = (name, o = {}) => { const u = w.join(name, 'd'); w.do(u, 'dcar', { car: o.car || 'تويوتا كورولا', color: 'بيضاء', plate: o.plate || '5-00' + k, yr: o.yr === undefined ? 2015 : o.yr }); for (let i = 0; i < 5; i++) w.do(u, 'doc', { i, img: IMG }); w.do(u, 'dsend'); w.do(w.mgr, 'm_driver', { id: u, do: 'ok' }); if (o.free === undefined) { const x = w.e.u(u); x.d.freeUntil = 0; w.e.saveU(x); } if (o.top !== 0) w.do(w.mgr, 'm_top', { id: u, v: o.top || 20 }); if (o.on !== false) w.do(u, 'on', { lat: o.lat || 32.189, lng: o.lng || 20.597 }); return u; };
  w.A = { t: 'المستشفى', lat: 32.18657, lng: 20.60064 }; w.B = { t: 'السوق', lat: 32.18453, lng: 20.59394 };
  w.ride = (r, d, p = 10, end = 'paid') => { const { id } = w.do(r, 'ask', { from: w.A, to: w.B }); w.do(d, 'offer', { id, p, eta: 4 }); w.do(r, 'pick', { d }); w.do(d, 'arrive', { lat: w.A.lat, lng: w.A.lng }); w.do(d, 'start'); w.do(d, 'end'); w.do(d, end); return id; };
  return w;
}
