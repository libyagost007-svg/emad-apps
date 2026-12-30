// The wallets: what a rider keeps to pay with, what a driver earned or charged, and the management's own account. Every movement is whole or not at all,
// because each action runs inside one transaction. Money is in thousandths of a dinar.
import { Err, T, DAY, clean, bad, num, digits, phoneOf, dayKey, HOUR, TZ, MIN } from './engine.js';
import { sha } from './sha.js'; import { ibanOf } from './iban.js'; import { moneyLine } from './reports.js';
const D = 1000, IMG = /^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/;
export const VALS = [20, 40, 60, 80, 100, 150, 200, 300, 400, 500];   // his ten
export const BANKS = [['wahda', 'مصرف الوحدة'], ['nab', 'مصرف شمال أفريقيا'], ['ncb', 'المصرف التجاري الوطني'], ['bcd', 'مصرف التجارة والتنمية'], ['jbank', 'مصرف الجمهورية'], ['sahara', 'مصرف الصحاري']].map(([id, name]) => ({ id, name }));
// both ways of paying are open from the start (his word); the manager can close either one, never both
export const WCFG = { wallet: true, cash: true, wa: '', shops: [], banks: BANKS, outMin: 100, outDays: 3, feeNote: 'off' };
const SHOPS = [['محل تجريبي 1', 'وسط الأبيار', 32.1855, 20.5952], ['محل تجريبي 2', 'قرب المستشفى', 32.1924, 20.5966], ['محل تجريبي 3', 'مدخل الأبيار الشمالي', null, null]].map(([name, area, lat, lng], i) => ({ id: 'w' + i, name, area, phone: '', wa: '', lat, lng, fake: true }));
export const trialCfg = c => ({ ...c, shops: SHOPS });
export const SUBS = { top: 'شحن الرصيد', fee: 'عمولة دَرب', out: 'المستحقات', trip: 'مشوار', else: 'أمر آخر' };
export const lyd = m => String(+(m / D).toFixed(3));

/** Which rides an amount belongs to. A lot is one ride's net money still in the wallet (f fare, c commission already taken, p what is left of it) or charged money (k 't').
 *  A claim takes the oldest rides first, then charged money; a cash ride's commission takes charged money first. Part of a ride keeps its own share of the commission. */
export function cutLots(lots, v, by) {
  const l = lots.map(x => ({ ...x })), a = l.filter(x => x.k === 'r'), b = l.filter(x => x.k !== 'r'), got = []; let left = v;
  for (const x of by === 'claim' ? [...a, ...b] : [...b, ...a]) { if (left <= 0) break; const p = Math.min(left, x.p); if (p <= 0) continue; left -= p; if (x.k !== 'r') { x.p -= p; got.push({ k: 't', p }); continue; } const w = [x.c, x.p, p].every(n => n % D === 0) ? D : 1, c = p === x.p ? x.c : Math.min(x.c, Math.round(x.c * p / x.p / w) * w); got.push({ ...x, p, c, f: p + c }); x.p -= p; x.c -= c; x.f -= p + c; }
  return { got, rest: l.filter(x => x.p > 0), left };
}
export const sumLots = g => { const r = g.filter(x => x.k === 'r'); return { n: r.reduce((s, x) => s + (x.n || 1), 0), f: r.reduce((s, x) => s + x.f, 0), c: r.reduce((s, x) => s + x.c, 0), r: r.reduce((s, x) => s + x.p, 0), t: g.filter(x => x.k !== 'r').reduce((s, x) => s + x.p, 0) }; };

const OPEN = ['ask', 'ok'], hexOf = b => [...b].map(x => x.toString(16).padStart(2, '0')).join('');
export const WALLET = {
  // ---- a rider's wallet: `bal` is all of it, `hold` the part kept for rides already agreed on
  wal(u) { return u.w || (u.w = { bal: 0, hold: 0 }); }, avail(u) { const w = u.w; return w ? w.bal - w.hold : 0; },
  ledR(u, kind, amt, text, ref) { u.ledw = (u.ledw || 0) + 1; this.s.put(`lw:${u.id}:${String(u.ledw).padStart(7, '0')}`, { t: this.now(), kind, amt, bal: u.w.bal, text, ref: ref || null }); },
  /** can this rider pay p dinars from the wallet? */
  canPay(u, p) { if (u.bot) return; const have = this.avail(u); bad(have < p * D, 'wal_low', { need: p, have, miss: p * D - have }); },
  hold(x, r, p) { if (x.pay !== 'wallet' || r.bot) return; this.canPay(r, p); this.wal(r).hold += p * D; x.hold = p * D; },
  free$(x) { if (!x.hold) return; const r = this.u(x.rider); if (r && r.w) { r.w.hold -= x.hold; this.saveU(r); } x.hold = 0; },
  wb(x) { return x.pay === 'wallet' && x.tfix ? 'عاد المبلغ المحجوز كاملًا إلى رصيدك' : ''; },
  on_pay(u, a) {   // the way of paying is changed while the request is still open, nothing else in it moves
    const x = this.mine(u, ['open']); bad(x.rider !== u.id, 'gone'); const w = a.pay === 'wallet' ? 'wallet' : 'cash'; if (w === x.pay) return; bad(w === 'cash' && !this.cfg.cash, 'cash_off'); if (w === 'wallet') { bad(!this.cfg.wallet, 'wal_off'); this.canPay(u, x.way === 'now' ? x.us : x.lo); } x.pay = w;
    if (w === 'cash') for (const id of x.seen) { const v = this.u(id), o = x.off[id]; if (v.bot || v.d.bal >= this.fee(o ? o.p : x.us, v)) continue; if (!x.skip.includes(id)) x.skip.push(id); if (o && ['on', 'ctr', 'kept'].includes(o.st)) o.st = 'lost'; } this.saveT(x); for (const id of x.seen) this.dirty.add(id);
  },

  // ---- what the driver's balance is made of
  /** told once, at the moment his wallet reaches the amount he can ask for */
  // his balance is two things: what he earned from rides paid by wallet, which he may ask for, and what he charged, which only covers commissions. So a card never turns into a bank transfer.
  ern(u) { return u.bot ? 0 : this.lots(u).reduce((s, x) => s + (x.k === 'r' ? x.p : 0), 0); },
  // a cash ride needs its commission on hand; without it only rides paid from the wallet come to him. Told once when they stop, once when they are back
  noCash(u, b = u.d.bal) { return !!this.cfg.cash && this.fee(this.cfg.inside, u) > b; },
  cashNote(u, was) { if (u.bot || u.d.st === 'stop') return; const a = this.noCash(u, was), b = this.noCash(u); if (a === b) return; if (b) this.note(u.id, 'low', 'توقفت عنك الطلبات النقدية', this.cfg.wallet ? 'رصيدك لا يكفي لعمولتها. تصلك الطلبات المدفوعة من الرصيد، وتعود النقدية عندما تشحن.' : 'رصيدك لا يكفي لعمولتها. اشحنه لتعود.', { side: 'd' }); else { this.note(u.id, 'info', 'تصلك الطلبات النقدية الآن', 'رصيدك يكفي لعمولتها.', { side: 'd' }); if (u.d.online) this.seeOpen(u); } },
  outMax(u, leave) { const e = this.ern(u), k = this.kept$(u); return leave ? u.d.bal - k : e - Math.max(0, k - (u.d.bal - e)); },
  reach(u, add) { const m = this.cfg.outMin * D, e = u.bot ? 0 : this.ern(u); if (m && e >= m && e - add < m) this.note(u.id, 'info', 'يمكنك طلب مستحقاتك الآن', `وصلت مستحقاتك إلى ${lyd(e)} د.ل`, { side: 'd' }); },
  lots(u) { const l = this.s.get('w:' + u.id); return l || (u.d && u.d.bal > 0 ? [{ k: 't', p: u.d.bal }] : []); },
  putLots(u, l) { const t = l.filter(x => x.k !== 'r').reduce((s, x) => s + x.p, 0), r = l.filter(x => x.k === 'r').sort((a, b) => a.t - b.t || (a.id < b.id ? -1 : 1)); while (r.length > 300) { const [a, b] = r.splice(0, 2); r.unshift({ k: 'r', id: null, t: a.t, n: (a.n || 1) + (b.n || 1), p: a.p + b.p, c: a.c + b.c, f: a.f + b.f }); } this.s.put('w:' + u.id, [...r, ...(t ? [{ k: 't', p: t }] : [])]); },
  addTop(u, v) { if (!u.bot) this.putLots(u, [...this.lots(u), { k: 't', p: v }]); },   // before the balance itself changes
  take$(u, v, by) { if (u.bot) return []; const r = cutLots(this.lots(u), v, by); this.putLots(u, r.rest); return r.got; },
  giveBack(u, parts) { const l = this.lots(u); for (const p of parts) { const o = p.k === 'r' && p.id && l.find(x => x.id === p.id); if (o) { o.p += p.p; o.c += p.c; o.f += p.f; } else l.push({ ...p }); } this.putLots(u, l); },
  /** commission of cash rides he is in the middle of, or has booked: it stays until they end */
  kept$(u) { const l = this.ix.booked.map(i => this.t(i)).filter(x => x.driver === u.id); const c = u.cur && this.t(u.cur); if (c && c.driver === u.id) l.push(c); return l.filter(x => x.pay !== 'wallet').reduce((s, x) => s + this.fee(x.price, u), 0); },

  // ---- the management's own account: commissions in, what he took out, and what the shops keep on cards. Nobody else's money is ever in it.
  acc(kind, amt, text, x = {}) { if (!amt) return; const m = this.s.get('money') || { cash: 0, income: 0, discount: 0 }; if (m.acc == null) m.acc = m.income - m.discount - (kind === 'fee' ? amt : 0) + (kind === 'disc' ? -amt : 0); m.acc += amt; m.an = (m.an || 0) + 1; this.s.put('money', m); const t = this.now(); this.s.put(`lm:${dayKey(t)}:${t}:${String(m.an).padStart(7, '0')}`, { t, kind, amt, bal: m.acc, text, ...x }); },
  feeIn(f, x, u) { if (!f) return; this.book('income', f); this.day('fee', f); this.acc('fee', f, `${x.from.t} إلى ${x.to.t}`, { ref: x.id, d: u.id, r: x.rider, w: x.pay === 'wallet' ? 1 : 0, z: x.from.z }); if (this.cfg.feeNote === 'each') this.noteM('coin', `أُضيفت عمولة ${lyd(f)} د.ل`, `${u.name}، من مشوار ${x.pay === 'wallet' ? 'بـالرصيد' : 'نقدي'}`); },
  on_m_draw(u, a) { const m = this.money(), v = Math.round(Number(a.v) * D); bad(!(v > 0) || v > m.acc, 'draw', { have: m.acc }); this.book('cash', -v); this.acc('draw', -v, clean(a.text, 80) || 'سحبت من حسابي'); this.mg(); },
  dayNote(t) { const c = this.cfg; if (c.feeNote !== 'day') return; const k = dayKey(t), l = this.s.get('daynote'); if (l === k || t < this.eve(t)) return; this.s.put('daynote', k); const f = (this.s.get('d:' + k) || {}).fee || 0; if (f) this.noteM('coin', `عمولة اليوم ${lyd(f)} د.ل`, 'أُضيفت إلى حسابك'); },
  eve(t) { return Math.floor((t + TZ) / DAY) * DAY - TZ + 21 * HOUR; },   // nine in the evening here
  nextEve() { if (this.cfg.feeNote !== 'day') return null; const t = this.now(), e = this.eve(t); return this.s.get('daynote') === dayKey(t) || t > e + 2 * HOUR ? e + DAY : Math.max(e, t); },

  // ---- bank details: written once, checked for form, kept closed (encrypted), opened only for him and the management
  key$() { if (this.key) return this.key; let k = this.s.get('bk'); if (!k) { k = this.hex(32); this.s.put('bk', k); } return this.key = k; },
  stream(n, len) { const o = new Uint8Array(len), k = sha('enc' + this.key$()); for (let i = 0; i * 32 < len; i++) { const h = sha(k + n + ':' + i); for (let j = 0; j < 32 && i * 32 + j < len; j++) o[i * 32 + j] = parseInt(h.substr(j * 2, 2), 16); } return o; },
  mac(s) { const k = sha('mac' + this.key$()); return sha(k + sha(k + s)); },
  seal(v) { const b = new TextEncoder().encode(JSON.stringify(v)), n = this.hex(12), s = this.stream(n, b.length); for (let i = 0; i < b.length; i++) b[i] ^= s[i]; const c = n + hexOf(b); return c + this.mac(c); },
  open$(s) { const c = s.slice(0, -64); bad(this.mac(c) !== s.slice(-64), 'server'); const n = c.slice(0, 24), h = c.slice(24), b = new Uint8Array(h.length / 2), k = this.stream(n, b.length); for (let i = 0; i < b.length; i++) b[i] = parseInt(h.substr(i * 2, 2), 16) ^ k[i]; return JSON.parse(new TextDecoder().decode(b)); },
  on_bank(u, a) {
    bad(!u.d, 'state'); const name = clean(a.name, 60), c = this.cfg, k = String(a.bank || ''), bk = c.banks.find(b => b.id === k && !b.hide), other = k === 'other' ? clean(a.other, 40) : ''; bad(!bk && !other, 'bank'); bad(name.replace(/[^\p{L}]/gu, '').length < 5 || /\d/.test(digits(name)), 'bname'); let iban = '', no = '';
    if (String(a.iban || '').trim()) { const r = ibanOf(a.iban); bad(!r.ok, 'iban', r); iban = r.iban; } else { no = digits(a.acc).replace(/[\s\-]/g, ''); bad(!/^\d{6,20}$/.test(no), 'acc'); bad(no !== digits(a.acc2).replace(/[\s\-]/g, ''), 'acc2'); }
    const v = { name, bank: bk ? bk.name : other, branch: clean(a.branch, 40), iban, no }, was = u.bank && this.open$(u.bank.enc); if (was && JSON.stringify(was) === JSON.stringify(v)) { u.bank.keep = !!a.keep; return this.saveU(u); }
    u.bank = { v: (u.bankv = (u.bankv || 0) + 1), enc: this.seal(v), l4: (iban || no).slice(-4), bk: v.bank, id: bk ? bk.id : 'other', keep: !!a.keep, ok: null }; this.saveU(u); if (this.outs(u).some(o => OPEN.includes(o.st))) { this.noteM('info', 'تغيّرت بيانات الحساب', u.name); }
  },
  on_bankv(u) { return u.bank ? { ...this.open$(u.bank.enc), id: u.bank.id, keep: u.bank.keep } : {}; },
  on_bankdel(u) { bad(this.outs(u).some(o => OPEN.includes(o.st)), 'out_open'); u.bank = null; this.saveU(u); },

  // ---- «اطلب مستحقاتك». The amount leaves the wallet when he asks, and all of it comes back if the request ends without being paid.
  o(id) { return this.s.get('o:' + id); }, saveO(o) { this.s.put('o:' + o.id, o); this.dirty.add(o.u); this.mg(); }, outs(u) { return (this.s.get('os:' + u.id) || []).map(i => this.o(i)).filter(Boolean); },
  on_lots(u) { bad(!u.d, 'state'); const l = this.lots(u); return { bal: u.d.bal, ern: this.ern(u), keep: this.kept$(u), lots: l.map(x => x.k === 'r' ? { ...x, x: x.id ? this.way$(x.id) : 'مشاوير أقدم' } : x) }; },
  way$(id) { const q = this.t(id); return q ? `${q.from.t} إلى ${q.to.t}` : 'مشوار'; },
  on_out(u, a) {
    const d = u.d, c = this.cfg, t = this.now(); bad(!d, 'state'); bad(this.outs(u).some(o => OPEN.includes(o.st)), 'out_open'); const v = Math.round(Number(digits(a.v)) * D), last = !!a.leave || d.st === 'stop', keep = this.kept$(u), ern = this.ern(u), max = this.outMax(u, last);
    bad(!(v > 0) || v > max, 'out_max', { max, keep, top: d.bal - ern }); bad(v % D && v !== max, 'whole'); bad(v < c.outMin * D && !(last && v === d.bal), 'out_min', { min: c.outMin }); bad(!u.bank, 'bank');   // by bank transfer only (his word), so there is nowhere to send it without them
    const parts = this.take$(u, v, 'claim'), id = this.seq(), no = (this.s.get('ono') || 0) + 1; this.s.put('ono', no); d.bal -= v; this.cashNote(u, d.bal + v); this.led(u, 'out', -v, `طلب مستحقات رقم ${no}`, id); this.saveU(u);
    const o = { id, no, u: u.id, v, st: 'ask', t, tl: { ask: t }, parts, sum: sumLots(parts), bv: u.bank.v }; this.s.put('os:' + u.id, [id, ...(this.s.get('os:' + u.id) || [])].slice(0, 60)); this.ixAdd('outs', id); this.saveO(o); this.noteM('top', 'طلب مستحقات', `${u.name}، ${lyd(v)} د.ل إلى حسابه المصرفي`); return { id };
  },
  mineO(u, a, st) { const o = this.o(String(a.id)); bad(!o || o.u !== u.id, 'gone'); bad(st && !st.includes(o.st), 'state'); return o; },
  undo$(o, st, why) { const u = this.u(o.u), t = this.now(); this.giveBack(u, o.parts); u.d.bal += o.v; this.led(u, 'outb', o.v, `عاد مبلغ الطلب رقم ${o.no}`, o.id); if (st !== 'off') this.wipeBank(u, o); this.saveU(u); o.st = st; o.tl[st] = t; if (why) o.why = why; this.ixDel('outs', o.id); this.saveO(o); },
  on_outoff(u, a) { this.undo$(this.mineO(u, a, ['ask']), 'off'); },
  end$(o, auto) { const t = this.now(), u = this.u(o.u); o.st = 'got'; o.tl.got = t; o.auto = !!auto; delete o.bad; this.ixDel('outs', o.id); if (u && !u.gone) { this.wipeBank(u, o); this.saveU(u); } this.saveO(o); },
  wipeBank(u, o) { if (u.bank && !u.bank.keep && !this.outs(u).some(x => x.id !== o.id && OPEN.includes(x.st))) u.bank = null; },   // he did not ask for them to be kept
  on_got(u, a) { this.end$(this.mineO(u, a, ['paid'])); this.noteM('info', 'أكّد السائق الاستلام', `${u.name}، ${lyd(this.o(a.id).v)} د.ل`); },
  on_notgot(u, a) { const o = this.mineO(u, a, ['paid']); o.bad = this.now(); this.saveO(o); this.say(u.id, 'o', o.id, 'd', clean(a.text, 200) || 'لم يصل المبلغ'); },
  on_m_out(m, a) {
    const o = this.o(String(a.id)), t = this.now(), need = (...s) => bad(!o || !s.includes(o.st), 'state'); bad(!o, 'gone'); const u = this.u(o.u), v = lyd(o.v), side = { side: 'd' };
    if (a.do === 'ok') { need('ask'); o.st = 'ok'; o.tl.ok = t; this.saveO(o); this.note(u.id, 'info', 'طلبك تحت المعالجة', `وافقت الإدارة على ${v} د.ل`, side); }
    else if (a.do === 'no') { need('ask', 'ok'); const why = clean(a.why, 160); bad(!why, 'text'); this.undo$(o, 'no', why); this.note(u.id, 'cancel', 'رُفض طلب مستحقاتك', `${why}، وعاد ${v} د.ل إلى رصيدك`, side); }
    else if (a.do === 'name') { need('ok'); this.undo$(o, 'name'); this.note(u.id, 'cancel', 'الاسم غير مطابق', `صحّح بيانات حسابك المصرفي، وعاد ${v} د.ل إلى رصيدك`, side); }
    else if (a.do === 'paid') {
      need('ok'); bad(!u.bank || Number(a.bv) !== u.bank.v, 'bank_new'); o.enc = u.bank.enc; o.l4 = u.bank.l4; o.bk = u.bank.bk; o.bv = u.bank.v; if (a.match) { u.bank.ok = t; this.saveU(u); } if (a.img) this.rec$(o, a.img); o.refn = clean(digits(a.ref), 40); o.st = 'paid'; o.tl.paid = t; o.till = t + this.cfg.outDays * DAY;
      this.saveO(o); this.book('cash', -o.v); moneyLine(this, 'out', -o.v, u.id, `طلب رقم ${o.no}`); this.note(u.id, 'coin', `تم تحويل ${v} د.ل إلى حسابك`, `${o.bk}، ينتهي بـ ${o.l4}. افتح الطلب لترى الإيصال`, side); }
    else if (a.do === 'rec') { need('paid', 'got'); if (a.img) this.rec$(o, a.img); if (a.ref != null) o.refn = clean(digits(a.ref), 40); this.saveO(o); if (a.img) this.note(u.id, 'info', 'وصل إشعار التحويل', `طلب رقم ${o.no}`, side); }
    else if (a.do === 'back') { need('paid'); this.undo$(o, 'ret', clean(a.why, 160)); this.book('cash', o.v); moneyLine(this, 'outb', o.v, u.id, `طلب رقم ${o.no}`); this.note(u.id, 'info', `عاد ${v} د.ل إلى رصيدك`, 'لم يكتمل التحويل، ويمكنك أن تطلب من جديد', side); }
    else if (a.do === 'fine') { need('paid'); delete o.bad; o.till = t + this.cfg.outDays * DAY; this.saveO(o); }
    else throw new Err('op');
  },
  rec$(o, img) { const s = String(img); bad(!IMG.test(s) || s.length > 400e3, 'doc'); this.s.put('rc:' + o.id, s); o.rc = this.now(); },
  outFor(o, full) {
    const u = this.u(o.u), b = o.enc || (OPEN.includes(o.st) && u.bank && u.bank.enc), x = { id: o.id, no: o.no, v: o.v, st: o.st, t: o.t, tl: o.tl, sum: o.sum, why: o.why || '', bad: o.bad || null, till: o.till || null, auto: o.auto, rc: o.rc || null, refn: o.refn || '', l4: o.l4 || (OPEN.includes(o.st) && u.bank ? u.bank.l4 : ''), bk: o.bk || (OPEN.includes(o.st) && u.bank ? u.bank.bk : '') };
    if (full) { x.parts = o.parts.map(p => p.k === 'r' ? { ...p, x: p.id ? this.way$(p.id) : 'مشاوير أقدم' } : p); if (b) { x.b = this.open$(b); x.bv = u.bank ? u.bank.v : null; } x.th = this.th(o.u, 'o', o.id); } return x;
  },
  on_outv(u, a) { const o = this.mineO(u, a); this.read(u.id, 'o', o.id); return this.outFor(o, true); },
  on_outl(u) { return { rows: this.outs(u).map(o => this.outFor(o)) }; },
  on_rcv(u, a) { this.mineO(u, a); return { img: this.s.get('rc:' + a.id) }; },
  forM(o) { const u = this.u(o.u), d = u.d; return { ...this.outFor(o), u: u.id, name: u.name, phone: u.phone, stop: d && (d.st === 'stop' || d.until > this.now()), chg: OPEN.includes(o.st) && u.bank && u.bank.v !== o.bv, known: u.bank ? u.bank.ok || null : null, nob: OPEN.includes(o.st) && !u.bank, cmp: this.ix.cmp.some(i => { const c = this.s.get('x:' + i); return o.parts.some(p => p.id && p.id === c.trip); }) }; },
  on_m_outv(m, a) { const o = this.o(String(a.id)); bad(!o, 'gone'); return { ...this.outFor(o, true), ...this.forM(o) }; }, on_m_rcv(m, a) { return { img: this.s.get('rc:' + a.id) }; },
  on_m_outl(m, a) { const w = String(a.st || ''); return { rows: this.s.range('o:', { rev: true, limit: 200 }).map(e => e[1]).filter(o => !w || (w === 'done' ? !OPEN.includes(o.st) : o.st === w)).slice(0, 60).map(o => this.forM(o)) }; },

  // ---- a note on one movement: a small conversation between him and the management, open until the management closes it
  th(uid, k, id) { return this.s.get(`tn:${uid}:${k}${id}`); }, read(uid, k, id) { const h = this.th(uid, k, id); if (h && h.un) { h.un = 0; this.s.put(`tn:${uid}:${k}${id}`, h); this.dirty.add(uid); } },
  line$(uid, k, id) { if (k === 's') { const h = this.th(uid, k, id); return h && { text: SUBS[h.sub], amt: null }; } return k === 'o' ? this.o(id) && this.o(id).u === uid && { text: `طلب مستحقات رقم ${this.o(id).no}`, amt: -this.o(id).v } : this.s.get(`${k === 'w' ? 'lw' : 'l'}:${uid}:${id}`); },
  say(uid, k, id, by, text) {
    bad(!['o', 'l', 'w', 's'].includes(k) || !/^[a-z0-9]{1,12}$/.test(id) || !this.line$(uid, k, id), 'gone'); bad(!text, 'text'); const key = `tn:${uid}:${k}${id}`, h = this.s.get(key) || { u: uid, k, i: id, msgs: [] }, l = this.line$(uid, k, id); h.msgs = [...h.msgs, { by, t: this.now(), x: text }].slice(-40); h.t = this.now(); h.un = by === 'm' ? 1 : 0;
    if (by !== 'm') { h.st = 'open'; this.ixAdd('talks', key); this.noteM('cmp', k === 's' ? `رسالة دعم: ${SUBS[h.sub]}` : 'ملاحظة على معاملة', `${this.u(uid).name}: ${text}`); } this.s.put(key, h); if (by === 'm') this.note(uid, 'info', k === 's' ? 'ردّت الإدارة على رسالتك' : 'ردّت الإدارة على ملاحظتك', l.text, { side: (h.r || (k === 'w' ? 'r' : 'd')) }); this.dirty.add(uid); this.mg();
  },
  /** a new message to the management, on a subject, with the ride or the movement it is about if he came from one */
  on_help(u, a) { const text = clean(a.text, 300), sub = SUBS[a.sub] ? a.sub : 'else', r = a.r === 'd' ? 'd' : 'r'; bad(!text, 'text'); bad(this.s.range(`tn:${u.id}:s`).filter(x => x[1].st === 'open').length >= 10, 'long'); let ref = null; if (a.trip) { const x = this.t(String(a.trip)); bad(!x || ![x.rider, x.driver].includes(u.id), 'gone'); ref = { id: x.id, x: `${x.from.t} إلى ${x.to.t}`, p: x.price || 0, t: x.tend || x.t0 }; } const id = this.seq(); this.s.put(`tn:${u.id}:s${id}`, { u: u.id, k: 's', i: id, sub, r, ref, msgs: [] }); this.say(u.id, 's', id, r, text); return { id }; },
  on_helps(u, a) { const r = a.r === 'd' ? 'd' : 'r'; return { rows: this.s.range(`tn:${u.id}:`).map(e => e[1]).filter(h => h.msgs.length && (h.r || (h.k === 'w' ? 'r' : 'd')) === r).sort((x, y) => y.t - x.t).slice(0, 40).map(h => ({ k: h.k, i: h.i, sub: h.sub || null, text: this.line$(u.id, h.k, h.i)?.text, t: h.t, x: h.msgs.at(-1).x, by: h.msgs.at(-1).by, st: h.st, un: h.un })) }; },
  helpN(uid) { const c = { r: 0, d: 0 }; for (const [, h] of this.s.range(`tn:${uid}:`)) if (h.un) c[h.r || (h.k === 'w' ? 'r' : 'd')]++; return c; },
  on_say(u, a) { this.say(u.id, String(a.k), String(a.id), (this.th(u.id, a.k, a.id) || {}).r || k1(a.k), clean(a.text, 300)); }, on_talk(u, a) { const k = String(a.k), id = String(a.id), l = this.line$(u.id, k, id); bad(!l, 'gone'); this.read(u.id, k, id); return { line: { text: l.text, amt: l.amt ?? -l.v, t: l.t, bal: l.bal, kind: l.kind, ref: l.ref, f: l.f, c: l.c, q: l.q }, th: this.th(u.id, k, id) }; },
  on_m_say(m, a) { const h = this.s.get(String(a.key)); bad(!h || !h.msgs, 'gone'); if (a.text) this.say(h.u, h.k, h.i, 'm', clean(a.text, 200)); if (a.close) { const g = this.s.get(a.key); g.st = 'done'; this.s.put(a.key, g); this.ixDel('talks', a.key); this.dirty.add(h.u); this.mg(); } },
  on_m_talk(m, a) { const h = this.s.get(String(a.key)); bad(!h || !h.msgs, 'gone'); const l = this.line$(h.u, h.k, h.i) || {}; const v = this.u(h.u), sd = h.r || (h.k === 'w' ? 'r' : 'd'); return { ...h, side: sd, name: v.name, phone: v.phone, bal: sd === 'd' ? v.d?.bal || 0 : v.w?.bal || 0, line: { text: l.text, amt: l.amt ?? -l.v, t: l.t } }; },
  moves(uid, side, at, n = 20) { const k = side === 'd' ? 'l' : 'w', l = this.s.range(`${k === 'l' ? 'l' : 'lw'}:${uid}:`, { rev: true, limit: at + n + 1 }).slice(at).map(([q, e]) => { const i = q.split(':')[2], h = this.th(uid, k, i); return { ...e, i, tn: h ? (h.un ? 2 : h.st === 'open' ? 1 : 3) : 0 }; }); return { rows: l.slice(0, n), more: l.length > n }; },
  on_moves(u, a) { return this.moves(u.id, a.r === 'd' ? 'd' : 'r', Math.max(0, +a.at || 0)); },

  // ---- where cards are sold, the banks in the list, and a rider's wallet at the desk
  on_m_shop(m, a) {
    const c = this.cfg, i = c.shops.findIndex(s => s.id === a.id); if (a.do === 'del') { bad(i < 0, 'gone'); c.shops.splice(i, 1); } else if (a.do === 'hide') { bad(i < 0, 'gone'); c.shops[i].hide = !c.shops[i].hide; }
    else { const name = clean(a.name, 30), ph = s => { if (!String(s || '').trim()) return ''; const p = phoneOf(s); bad(!p, 'phone'); return p; }; bad(!name, 'name'); bad(i < 0 && c.shops.length >= 40, 'long'); const s = { ...(i < 0 ? { id: 's' + this.seq() } : c.shops[i]), name, area: clean(a.area, 40), phone: ph(a.phone), wa: ph(a.wa), lat: num(a.lat, 30, 34), lng: num(a.lng, 19, 24) }; if (i < 0) c.shops.push(s); else { delete s.fake; c.shops[i] = s; } } this.cfg$(c);
  },
  on_m_bank(m, a) { const c = this.cfg; if (a.id) { const b = c.banks.find(q => q.id === a.id); bad(!b, 'gone'); b.hide = !b.hide; } else { const n = clean(a.name, 40); bad(!n || c.banks.length >= 40 || c.banks.some(b => b.name === n), 'name'); c.banks.push({ id: 'b' + this.seq(), name: n }); } this.cfg$(c); },
  cfg$(c) { this.s.put('cfg', c); this.dirty.add('*'); },
  topR(v, x, how) { const w = this.wal(v); w.bal += x; this.ledR(v, 'top', x, how); this.saveU(v); },
  outTick(t) { for (const i of [...this.ix.outs]) { const o = this.o(i); if (o.st === 'paid' && !o.bad && o.till <= t) this.end$(o, true); } this.dayNote(t); },
  outNext() { const a = this.ix.outs.map(i => this.o(i)).filter(o => o.st === 'paid' && !o.bad).map(o => o.till), e = this.nextEve(); if (e) a.push(e); return a; },
  forgetW(uid) { this.s.del('w:' + uid); for (const i of this.s.get('os:' + uid) || []) { const o = this.o(i); if (!o) continue; delete o.enc; o.refn = ''; for (const p of o.parts) delete p.x; if (o.st === 'paid') { o.st = 'got'; o.tl.got = this.now(); this.ixDel('outs', i); } this.s.put('o:' + i, o); this.s.del('rc:' + i); } this.s.del('os:' + uid); for (const [k] of this.s.range(`tn:${uid}:`)) { this.s.del(k); this.ixDel('talks', k); } }
};
const k1 = k => k === 'w' ? 'r' : 'd';
