// The voice call between the two sides of one ride. It opens only when the driver is close, by where the service sees him, and shuts when the ride starts. No phone number, no recording: the ride keeps only that a call was made and how long it was.
import { Err, meters } from './engine.js';
export const RING = 40e3, LOST = 25e3, NEARS = [200, 300, 500, 1000], ST = ['go', 'arrived'];
const bad = (c, code, data) => { if (c) throw new Err(code, data); };
export const CALLS = {
  /** the place is trusted only when the phone is sure of it and says it is not a pretend one */
  callNear(x, v) {
    if (x.cok || !ST.includes(x.st)) return false; const l = v.d.loc, sure = l && !l.fk && !(l.ac > 150), m = sure && x.from.lat != null ? meters(l, x.from) : null;
    if (x.st !== 'arrived' && !(m != null && m <= this.cfg.callM)) return false; this.callOn(x); return true;
  },
  callOn(x) { x.cok = this.now(); this.note(x.rider, 'near', 'اقترب السائق', 'يمكنك الاتصال به الآن', { trip: x.id }); this.note(x.driver, 'near', 'اقتربت من الراكب', 'يمكنك الاتصال به الآن', { trip: x.id }); },
  callOpen(x, v) { if (!this.callNear(x, v)) return; this.saveT(x); this.dirty.add(x.rider); this.dirty.add(x.driver); },
  /** a pretend place is told to the manager once a day; nothing happens to the driver by itself */
  faked(u) { const t = this.now(); if (u.d.fkt && t - u.d.fkt < 864e5) return; u.d.fkt = t; if (!this.ix.flags.includes(u.id)) this.ixAdd('flags', u.id); this.noteM('flag', 'إشارة للمراجعة', `${u.name}: هاتفه يرسل موقعًا غير حقيقي`); },
  on_call(u) {
    const x = this.mine(u, ST), s = x.driver === u.id ? 'd' : 'r', o = s === 'd' ? x.rider : x.driver, t = this.now(); bad(!x.cok, 'call_shut'); const c = x.cl;
    if (c) { if (c.by !== s && c.st === 'ring') return this.on_callyes(u, { id: c.id }); return { id: c.id, by: c.by }; }   // both called at the same moment: one call, already answered
    const mine = (x.clog || []).filter(k => k.by === s && !k.s); bad(mine.length >= 6, 'call_many'); bad(mine.length && mine.at(-1).e === 'no' && t - mine.at(-1).z < 20e3, 'call_no');
    x.cl = { id: this.seq(), by: s, t, st: 'ring' }; this.saveT(x); this.ring(x, o, u); if (this.u(o).bot) this.botq(3200, o, x.id, 'callyes', x.cl.id); return { id: x.cl.id, by: s };
  },
  ring(x, o, u) { this.notes.push({ uid: o, kind: 'call', title: u.name, text: 'مكالمة داخل دَرب', side: o === x.driver ? 'd' : 'r', trip: x.id, call: x.cl.id, t: this.now() }); },
  inCall(u, a) { const x = this.mine(u, ST), s = x.driver === u.id ? 'd' : 'r'; bad(!x.cl || x.cl.id !== a.id, 'gone'); return { x, s, c: x.cl, o: s === 'd' ? x.rider : x.driver }; },
  on_callyes(u, a) { const { x, s, c } = this.inCall(u, a); bad(c.by === s, 'gone'); if (c.st === 'ring') { c.st = 'on'; c.ton = this.now(); this.saveT(x); this.hush(x, u.id); if (this.u(c.by === 'd' ? x.driver : x.rider).bot) this.botq(15e3, c.by === 'd' ? x.driver : x.rider, x.id, 'callend', c.id); } return { id: c.id, by: c.by }; },
  on_callno(u, a) { const { x, s, c } = this.inCall(u, a); bad(c.by === s, 'gone'); this.callEnd(x, a.why === 'busy' ? 'busy' : 'no'); },
  on_callend(u, a) { const { x, c } = this.inCall(u, a); this.callEnd(x, c.st === 'on' ? (['lost', 'gsm'].includes(a.why) ? a.why : 'end') : c.by === (x.driver === u.id ? 'd' : 'r') ? 'off' : 'no'); },
  /** on one phone, with an invented person on the other side: he calls in a few seconds, so ringing can be seen and heard */
  on_calltry(u) { const x = this.mine(u, ST), o = this.u(x.driver === u.id ? x.rider : x.driver); bad(!o.bot || !x.cok || x.cl, 'gone'); this.botq(5e3, o.id, x.id, 'callme'); },
  /** what the two phones say to each other to carry the voice; it passes through and is not kept */
  on_sig(u, a) { const { c, o } = this.inCall(u, a); bad(c.st !== 'on' || typeof a.d !== 'string' || a.d.length > 24e3, 'gone'); this.sigs.push({ uid: o, id: c.id, d: a.d }); },
  hush(x, uid) { this.notes.push({ uid, kind: 'callend', title: '', text: '', trip: x.id, call: x.cl.id, t: this.now() }); },
  callEnd(x, e, quiet) {
    const c = x.cl; if (!c) return; const t = this.now(), s = c.ton ? Math.max(1, Math.round((t - c.ton) / 1000)) : 0; for (const id of [x.rider, x.driver]) this.hush(x, id); (x.clog ||= []).push({ by: c.by, t: c.t, z: t, s, e }); delete x.cl; if (!quiet) this.saveT(x); this.dirty.add(x.rider); this.dirty.add(x.driver);
    if (['late', 'off', 'busy'].includes(e)) { const o = c.by === 'd' ? x.rider : x.driver, w = this.u(c.by === 'd' ? x.driver : x.rider); this.note(o, 'info', 'مكالمة فائتة', `من ${w.name}، يمكنك أن تعاود الاتصال من شاشة المشوار`, { trip: x.id, side: c.by === 'd' ? 'r' : 'd' }); }
  },
  callSoon() { return this.ix.botq.some(b => /^call/.test(b.act)) || this.ix.live.some(i => this.t(i).cl); },
  callNext() { const a = []; for (const i of this.ix.live) { const c = this.t(i).cl; if (c) { if (c.st === 'ring') a.push(c.t + RING); if (c.off) a.push(c.off + LOST); } } return a; },
  callTick(t) { for (const i of [...this.ix.live]) { const x = this.t(i), c = x.cl; if (!c) continue; if (c.st === 'ring' && c.t + RING <= t) this.callEnd(x, 'late'); else if (c.off && c.off + LOST <= t) this.callEnd(x, 'lost'); } },
  /** one of the two lost the service, or came back to it */
  callHere(uid, here) { const u = this.u(uid), x = u && u.cur && this.t(u.cur); if (!x || !x.cl) return; if (here) { if (!x.cl.off || x.cl.who !== uid) { if (x.cl.st === 'ring' && x.cl.by !== (x.driver === uid ? 'd' : 'r')) this.ring(x, uid, this.u(x.cl.by === 'd' ? x.driver : x.rider)); return; } delete x.cl.off; delete x.cl.who; } else { if (x.cl.st === 'ring' && x.cl.by !== (x.driver === uid ? 'd' : 'r')) return; x.cl.off = this.now(); x.cl.who = uid; } this.saveT(x); }
};
