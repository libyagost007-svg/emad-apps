// «دَرب» — every screen. One app: rider, driver, manager. (built from app/ui by tools/ui.sh)
import { M, load, View, XY, LL, route, along, search, nameAt } from './map.js'; import { play, mute, wake } from './sound.js'; import { Local, Remote, LS } from './net.js'; import { norm, phoneOf, digits, meters, share as feeShare } from './core/engine.js'; import { outside } from './core/talk.js'; import { Voice, micOf } from './voice.js'; import { TEXT, KEY as KEYT, V as TERMS_V, DATE as TERMS_DATE } from './core/terms.js';
import { carOf, esc, ic, act, btn, lnk, row, av, seg, chips, sw, step, note, cut, plate, nav, top, lyd, U, field, mins, rides, drivers, toDrivers, km, clock, when, ERR, CAR, PIN } from './kit.js';
const N = window.Darb || null, app = document.getElementById('app'), mv = new View(), SLOGAN = 'دربك إلى حيث تريد', CENTRE = { lat: 32.1889, lng: 20.5967 }, WHOLE = [[-1900, -1900], [1900, 2100]];
const S = { dr: {}, nw: {}, way: LS.get('darb.way') === 'cmp' ? 'cmp' : 'now', role: LS.get('darb.role') || null, scr: 'home', stack: [], f: {}, o: {}, v: null, a: { from: null, to: null }, ri: 0, sheet: null, up: true, off: 0, pos: null, busy: {}, hide: {}, sim: LS.get('darb.sim'), url: LS.get('darb.url') || '' }; window.__S = S;
const now = () => Date.now() + S.off, T = () => S.v && S.v.trip, Z = id => S.v.cfg.zones.find(z => z.id === id), D = () => S.v.d;
let net;
// ---------- moving around
function go(scr) { if (scr !== S.scr) S.stack.push(S.scr); S.scr = scr; S.sheet = null; draw(); }
function home() { S.mv = 0; S.scr = 'home'; S.stack = []; S.sheet = null; }
function back() { if (T()?.cl && !S.clm && !S.sheet) { if (T().cl.st === 'ring' && T().cl.by !== T().me) return true; S.clm = 1; draw(); return true; } if (S.sheet) { S.sheet = null; draw(); return true; } if (S.role === 'd' && S.scr === 'home' && S.f.px) { S.f = {}; draw(); return true; } if (S.stack.length) { S.scr = S.stack.pop(); if (S.scr === 'report' && S.rs && S.rs.length) { S.r = S.rs.pop(); pull(); } if (S.scr === 'reports') { S.r = null; S.rs = []; pull(); } draw(); return true; } if (S.v ? S.scr !== 'home' : S.role) { if (S.v) S.scr = 'home'; else { S.role = null; LS.set('darb.role', null); S.scr = 'start'; } draw(); return true; } return leave(); }
// ---------- leaving: a ride or an open request is never left by «رجوع»; a main screen asks once more; a form half filled is found as it was
function leave() {
  const t = T(), stay = 'للخروج مؤقتًا اضغط زر الشاشة الرئيسية، ولن يضيع شيء'; if (t && S.role !== 'm') { toast(t.st === 'open' ? 'طلبك ما زال مفتوحًا' : 'مشوارك مستمر', stay); return true; }
  const n = performance.now(); if (leave.t && n - leave.t < 2600) { leave.t = 0; document.querySelector('.toast')?.remove(); return false; } leave.t = n; toast('اضغط «رجوع» مرة أخرى للخروج', S.role === 'd' && S.v && D()?.online ? 'ويستمر استقبال الطلبات' : ''); return true;
}
// the drivers who really have the request open: this phone says so when it shows on the screen, and says so again when it does not
function eye() { const r = S.role === 'd' && S.v && !T() && D()?.online && S.scr === 'home' && !document.hidden && S.v.reqs.length ? S.v.reqs[Math.min(S.ri, S.v.reqs.length - 1)].id : null; if (!S.up || (S.eye || null) === r) return; S.eye = r; net.do('see', { id: r }).catch(() => { S.eye = null; }); }
const dk = () => S.role + ' ' + S.scr + ' ' + (S.f.id || S.f.k || S.f.tid || ''), LOOKS = ['ice', 'sig', 'see', 'rep', 'm_rep', 'rides', 'ride', 'notes', 'loc', 'lots', 'bankv', 'outv', 'outl', 'rcv', 'talk', 'moves', 'helps', 'm_outv', 'm_outl', 'm_rcv', 'm_talk'];
function typed(f, v) { soonUI(); if (!['pin', 'code'].includes(f)) (S.dr[dk()] ||= {})[f] = v; }
function draft() { const k = dk(); if (k === draft.k && S.f === draft.f) return; draft.k = k; draft.f = S.f; const d = S.dr[k]; if (d) for (const f in d) if (!S.f[f]) S.f[f] = d[f]; }
// closed by the phone to save memory, or by him: the same screen and the same words come back within half an hour
const uiNow = () => { const { pin, fresh, ...f } = S.f; return JSON.stringify({ role: S.role, scr: S.scr, stack: S.stack, f, a: S.a, o: S.o, mv: S.mv, r: S.r, rs: S.rs, p: S.p, dr: S.dr, demo: S.demo, sh: S.sheet, wt: S.wt, mt: S.mt, at: S.v ? whereAt(S.v) : '' }); };
function keepUI() { eye(); clearTimeout(keepUI.t); keepUI.t = 0; const k = S.role ? uiNow() : null; keepUI.k = k; LS.set('darb.ui', k && `{"t":${Date.now()},${k.slice(1)}`); }
// where he is and what he typed is kept a moment after it changes, not only when he leaves: Android may close the app without a word
function soonUI() { if (!keepUI.t) keepUI.t = setTimeout(() => { keepUI.t = 0; if (S.role && !S.re && !document.hidden && uiNow() !== keepUI.k) keepUI(); }, 250); }
function bringUI() { let u; try { u = JSON.parse(LS.get('darb.ui') || 'null'); } catch {} LS.set('darb.ui', null); if (!u || u.role !== S.role || Date.now() - u.t > 18e5 ) return; Object.assign(S, { scr: u.scr, stack: u.stack || [], f: u.f || {}, a: u.a || S.a, o: u.o || {}, mv: u.mv, r: u.r, rs: u.rs, wt: u.wt, mt: u.mt, p: u.p || S.p, dr: u.dr || {}, demo: u.demo, sheet: u.sh, reT: u.at, re: 1 }); }
function refill() { refillW(); const s = S.scr; if (s === 'trips') getHist(); if (s === 'past') getRide(S.f.tid); if (s === 'notes') getNotes(); if (s === 'reports' || s === 'report') { S.rk = null; pull(); } }
addEventListener('pagehide', keepUI); window.onAway = keepUI;
window.onBack = back;
function setRole(r) { S.role = r; S.ok = false; LS.set('darb.role', r); home(); S.f = {}; S.hide = {}; draw(); gps(); }
function toast(t, s = '', bad) { document.querySelector('.toast')?.remove(); const d = document.createElement('div'); d.className = 'toast' + (bad ? ' bad' : ''); d.setAttribute('role', 'status'); d.innerHTML = `<div><b>${esc(t)}</b>${s ? `<small>${esc(s)}</small>` : ''}</div>`; app.append(d); clearTimeout(toast.t); toast.t = setTimeout(() => d.remove(), bad ? 4200 : 3400); d.onclick = () => d.remove(); }
/** why something written was not sent, said plainly */
function talkNo(k, msg) { if (msg) S.f.nok = k; toast(`${msg ? 'لم تُرسل رسالتك' : 'لم يُحفظ'}، ففيه${msg ? 'ا' : ''} ${k === 'app' ? 'اسم تطبيق آخر' : 'رقم هاتف'}`, 'يبقى التواصل داخل دَرب. عدّل النص ثم أعد المحاولة.', true); play('low'); }
async function call(op, a, o = {}) {
  if (S.busy[op]) return null; S.busy[op] = 1;
  try { const r = await net.do(op, a); if (!LOOKS.includes(op)) delete S.dr[dk()]; if (r && r.held) toast('محفوظ في هاتفك', 'يُرسل عند عودة الشبكة'); if (r && r.err === 'talk') { talkNo(r.k, op === 'msg'); return null; } return r || {}; } catch (x) {
    if (!x.code) { console.error(x); x.code = 'server'; } if (o.err && o.err(x)) return null; let t = ERR[x.code] || ERR.server, d = x.data || {};
    if (x.code === 'price' && d.lo) t = `السعر من ${d.lo} إلى ${d.hi} د.ل.`; if (x.code === 'card_used' && d.t) t = `استُعملت هذه البطاقة: ${when(d.t)}`; if (x.code === 'far' && d.m) t = `أنت على بعد ${km(d.m)} من الراكب.`;
    toast(t, '', true); play('low'); return null;
  } finally { delete S.busy[op]; }
}
// ---------- what the service tells us
function hook(n) {
  net = n; window.__net = n;
  n.on('view', v => { const o = S.v; S.v = v; if (!o || o.me.mgr !== v.me.mgr) N?.manager?.(!!v.me.mgr); S.off = v.now - Date.now(); react(o, v); callSee(o, v); freshen(o, v); sendYes(); draw(); gps(); wantSide(); if (!o && S.re) { S.re = 0; refill(); } }).on('note', onNote).on('loc', onLoc).on('sig', onSig).on('state', u => { S.up = u; if (!u) S.eye = null; draw(); if (u && S.bad) again3(); })
    .on('out', () => { S.v = null; S.role = null; LS.set('darb.role', null); S.scr = 'start'; S.stack = []; S.sheet = null; draw(); gps(); toast('سُجّل خروجك', 'ادخل برقمك لتتابع'); }).on('hello', d => { S.fresh = d.fresh; draw(); });
  n.open();
}
function onNote(x) {
  if (x.kind === 'call' || x.kind === 'callend') return; if (document.hidden) return; const t = T(); if (x.side && x.side !== S.role && x.kind !== 'req') { play(x.kind); return toast(x.title, `${x.text ? x.text + '، ' : ''}في واجهة ${{ r: 'الراكب', d: 'السائق', m: 'الإدارة' }[x.side]}`); } if (x.kind === 'req' && S.role !== 'd') return toast(x.title, x.text);
  play(x.kind); if (['won', 'arrive', 'req', 'cancel'].includes(x.kind)) N?.buzz?.(x.kind === 'req' ? 400 : 150);
  if (['req', 'offer', 'start', 'end', 'ctr', 'won', 'arrive'].includes(x.kind) && t) return; if (x.kind === 'req' || (x.kind === 'msg' && S.scr === 'chat')) return; toast(x.title, x.text);
}
const whereAt = v => (v.trip ? v.trip.id + v.trip.st : '') + (v.last ? v.last.id : '');
function react(o, v) {
  if (!o && S.re) { if (S.reT === whereAt(v)) return; S.f = {}; home(); }   // brought back as it was, unless the ride went on meanwhile
  const a = o && o.trip, b = v.trip;
  if ((a && a.id) !== (b && b.id)) { S.car = null; S.leg = null; S.eta = null; S.left = null; S.hide = {}; if (['chat', 'counter'].includes(S.scr)) home(); if (b && b.me === 'r') { S.a = { from: null, to: null }; S.o = {}; home(); } if (b && b.me === 'd') home(); if (['cancel', 'wrong', 'sos', 'over', 'unpaid', 'undo'].includes(S.sheet && S.sheet[0])) S.sheet = null; }
  if (b && a && b.id === a.id && b.st !== a.st) { S.leg = null; S.sheet = null; S.eta = null; S.left = null; if (S.scr !== 'chat') home(); }
  // offers stand one under the other. When one that was there moves (a cheaper one came in above it, or one left), the presses of the next half second are not taken: the finger was going to another row
  if (b && a && b.id === a.id && b.off && a.off) { const pos = l => new Map(inOrder(l).map((o, i) => [o.id, i])), p = pos(a.off), q = pos(b.off); if ([...p].some(([k, i]) => q.has(k) && q.get(k) !== i)) S.mvd = 1; for (const o of b.off) if (!p.has(o.id)) S.nw[o.id] = now(); }
  if (v.last && !(o && o.last)) { S.stars = 0; S.thx = ''; home(); }
  if (S.ri >= v.reqs.length) S.ri = Math.max(0, v.reqs.length - 1);
  if (o && o.d && v.d && v.d.bal !== o.d.bal && S.role === 'd' && a && !b) coin((v.d.bal > o.d.bal ? '+' : '−') + lyd(Math.abs(o.d.bal - v.d.bal)));
  if (a && !b && a.me === 'd' && a.pay === 'wallet' && v.led && v.led[0] && v.led[0].ref === a.id && v.led[0].kind === 'ride') { S.end1 = { t: a, l: v.led[0] }; }
}
function coin(t) { const c = document.createElement('div'); c.className = 'coin out'; c.textContent = t; app.append(c); play('coin'); setTimeout(() => c.remove(), 1500); }
// ---------- where things are
const pt = p => p && p.lat != null ? { lat: p.lat, lng: p.lng } : null, near = (p, d) => (([x, y]) => [[x - d, y - d], [x + d, y + d]])(XY(p));
function legOf(t) { const k = t.st === 'ride' || t.st === 'pay' ? 'ride' : 'to'; if (S.leg && S.leg.k === k + t.id && S.leg.r) return S.leg; const a = k === 'ride' ? pt(t.from) || (t.me === 'd' ? S.pos : t.loc) : t.me === 'r' ? t.loc || null : S.pos, b = k === 'ride' ? pt(t.to) : pt(t.from); S.leg = { k: k + t.id, r: a && b && M.ready ? route(a, b) : null }; return S.leg; }
function setEta(n) { S.eta = n; const e = document.querySelector('[data-eta]'); if (e) e.textContent = mins(Math.max(1, n)); }
function onLoc(l) { const t = T(); if (!t || t.id !== l.trip) return; if (l.f != null) { const g = legOf(t); if (!g.r && !g.s && M.ready) { const zp = p => pt(p) || pt(Z(p && p.z)) || CENTRE; g.s = route(g.k.startsWith('to') ? t.loc || CENTRE : zp(t.from), g.k.startsWith('to') ? zp(t.from) : zp(t.to)); }   // a place known only by its name: the invented car heads for its area, with no line drawn as if the way were known
    const q = g.r || g.s; if (q && g.k.startsWith(l.leg)) slide(along(q.pts, l.f)); } else if (l.lat != null) { t.loc = { lat: l.lat, lng: l.lng }; const [x, y] = XY(l); let a = S.car ? Math.atan2(y - S.car.y, x - S.car.x) : 0; if (S.car && Math.hypot(x - S.car.x, y - S.car.y) < 3) a = S.car.a; const g = !S.car; slide({ x, y, a }); if (g) draw(); } if (l.eta != null) setEta(l.eta); }
function slide(c) { const o = S.car; S.car = c; const me = S.role === 'd'; if (!o || document.hidden) return mv.set({ cars: [{ ...c, me }] }); const t0 = performance.now(), f = t => { if (S.car !== c) return; const p = Math.max(0, Math.min(1, (t - t0) / 1000)), k = p * (2 - p); mv.cars = [{ x: o.x + (c.x - o.x) * k, y: o.y + (c.y - o.y) * k, a: p < .5 ? o.a : c.a, me }]; if (mv.c.isConnected) mv.draw(true); if (p < 1) requestAnimationFrame(f); }; requestAnimationFrame(f); }
const simOn = () => S.sim == null ? net && net.kind === 'local' : S.sim === '1';
// location is read only when it is needed: 0 off, 1 on duty (light), 2 in a ride (often), 3 between cities (less often)
function gps() {
  let m = 0; const t = T(), d = S.v && D(), on = d && d.online; if (on && !simOn()) m = !t || t.me !== 'd' ? 1 : t.inter ? 3 : 2; if (m !== S.gm) { S.gm = m; N?.gps?.(m); }
  const w = on ? (t && t.me === 'd' ? 2 : 1) : t && t.me === 'r' ? (t.st === 'open' ? 4 : 3) : 0; if (w !== S.wk) { S.wk = w; N?.work?.(net && net.kind === 'remote' ? w : 0); } sim();
}
window.onLoc = (lat, lng, h, ac, fk) => { const p = { lat, lng, h, ac, fk }; if (S.ask) { const f = S.ask; S.ask = null; return f(p); } S.pos = p; sendLoc(); if (S.role === 'd' && S.v && D()?.online) { const [x, y] = XY(p); slide({ x, y, a: h == null || h < 0 ? (S.car ? S.car.a : 0) : (h - 90) * Math.PI / 180 }); } };
function sendLoc() { const p = S.pos; if (!p || !S.up || !S.v || !D()?.online) return; const t = T(); let eta; if (t && t.me === 'd' && ['go', 'ride'].includes(t.st)) { const b = pt(t.st === 'go' ? t.from : t.to); if (b) eta = simOn() && S.left != null ? S.left : route(p, b).min; } net.do('loc', { lat: p.lat, lng: p.lng, h: p.h, ac: p.ac || undefined, fk: p.fk || undefined, eta }).catch(() => {}); if (eta != null) setEta(eta); }
// trial driving: the car follows the real streets by itself, a whole leg in about half a minute
let simT = 0;
function sim() {
  const on = simOn() && S.v && D()?.online; if (!on) { clearInterval(simT); simT = 0; return; } if (!S.pos) S.pos = D().loc || { ...CENTRE }; if (simT) return; let k = 0;
  simT = setInterval(() => { const t = T(); if (document.hidden || !t || t.me !== 'd' || !['go', 'ride'].includes(t.st)) return; const g = legOf(t); if (!g.r || g.end) return; g.f = Math.min(1, (g.f || 0) + 1 / (t.inter ? 34 : 22)); const c = along(g.r.pts, g.f), p = LL(c.x, c.y); S.pos = p; S.left = Math.ceil(g.r.min * (1 - g.f)); slide(c); if (g.f === 1) g.end = true; if (g.end || ++k % 3 === 0) sendLoc(); else setEta(S.left); }, 1000);
}
async function here() { if (simOn() || !N) return { lat: 32.18657, lng: 20.59655 }; return new Promise(r => { const t = setTimeout(() => { S.ask = null; r(null); }, 15000); S.ask = p => { clearTimeout(t); r(p); }; window.onPerm = (k, ok) => { if (!ok) { clearTimeout(t); S.ask = null; r(null); } }; N.where(); }); }
// ---------- drawing
const SHEETS = {};
const show = n => { show.n |= n; if (show.n === 7) document.body.classList.add('go'); }; show.n = N ? 0 : 6;   // the first look is whole: its words, its place under the status bar, and its map
window.onInsets = (t, b, w, i) => { keys.ime = i; const k = innerWidth / w, r = document.documentElement.style; r.setProperty('--it', Math.round(t * k) + 'px'); r.setProperty('--ib', Math.round(b * k) + 'px'); keys(); if (onInsets.l !== t + '|' + b) { onInsets.l = t + '|' + b; draw.w = null; } draw(); show(2); };
// ---------- the keyboard: the field being written stays whole above it, and a keyboard he put away stays away until he presses a field
// (a field that is written in is never taken off the page and put back: giving it the focus again is what used to pull the keyboard up by itself)
function keys() { const h = innerHeight; if (Math.abs((keys.w || 0) - innerWidth) > 40) { keys.w = innerWidth; keys.h = 0; } keys.h = Math.max(keys.h, h); document.body.classList.toggle('kbd', keys.ime == null ? h < keys.h * .84 : keys.ime > 0); see(); }
function see() {
  const e = document.activeElement; if (!e || !e.dataset || !e.dataset.f || !document.body.classList.contains('kbd')) return; const s = e.closest('.shade>.sheet') || e.closest('.pd'); if (!s) return;
  const b = (e.closest('label') || e).getBoundingClientRect(), v = s.getBoundingClientRect(), low = Math.min(v.bottom, innerHeight) - 6; let d = 0; if (b.bottom > low) d = b.bottom - low; if (b.top - d < v.top + 4) d = b.top - v.top - 4; if (d) s.scrollTop += d;
}
keys(); addEventListener('resize', keys); app.addEventListener('focusin', () => { see(); setTimeout(see, 60); });
app.addEventListener('click', e => { if (!e.target.closest('input,textarea,label,button')) document.activeElement?.blur?.(); });
const hasF = (n, f) => n.nodeType === 1 && (n.dataset.f === f || !!n.querySelector(`[data-f="${f}"]`));
/** the same screen again around the field being written: everything else is replaced, the field itself is not touched */
function around(ph, h, el) {
  const f = el.dataset.f, box = document.createElement('div'); box.innerHTML = h; const way = [];
  for (let a = ph, b = box; ;) { const x = [...a.childNodes].find(n => n === el || (n.nodeType === 1 && n.contains(el))), y = [...b.childNodes].find(n => hasF(n, f)); if (!x || !y || x.nodeName !== y.nodeName) return false; way.push([a, x, b, y]); if (x === el) { if (y.dataset.f !== f || x.type !== y.type) return false; break; } a = x; b = y; }
  for (const [a, x, b, y] of way) {
    const B = [...b.childNodes], j = B.indexOf(y); for (const n of [...a.childNodes]) if (n !== x) n.remove(); for (const n of B.slice(0, j)) a.insertBefore(n, x); for (const n of B.slice(j + 1)) a.append(n);
    for (const q of [...x.attributes]) if (!y.hasAttribute(q.name)) x.removeAttribute(q.name); for (const q of y.attributes) if (x.getAttribute(q.name) !== q.value) x.setAttribute(q.name, q.value);
  }
  const v = way.at(-1)[3].value; if (el.value !== v) el.value = v; return true;
}
function draw() {
  if (document.hidden && document.body.dataset.ready) return; if (hold && performance.now() - hold < 700) { again = true; return; }
  const el = document.activeElement, keep = el && el.dataset && el.dataset.f ? { f: el.dataset.f, a: /^(text|tel|)$/.test(el.type) || el.tagName === 'TEXTAREA' ? el.selectionStart : null } : null; let r;
  draft(); try { r = screen(); } catch (x) { if (S.re) { S.re = 0; S.f = {}; home(); return draw(); } console.error(x.stack || x); r = { c: 'r', h: `<div class="pd"></div><div class="bot">${note('no', 'حدث خطأ في عرض الشاشة')}${btn('الرئيسية', 'tab|home')}</div>` }; }
  const w = `${S.role || '-'} ${S.v ? (T() ? T().st : S.scr) : S.role ? S.scr : 'start'}`; if (w !== draw.w) { draw.w = w; const q = getComputedStyle(document.documentElement); console.info(`darb screen ${w} ${parseInt(q.getPropertyValue('--it')) || 0} ${parseInt(q.getPropertyValue('--ib')) || 0}`); }   // the screen's name only, for finding faults
  let h = r.h; if (net && net.kind === 'remote' && !S.up && S.v) h = `<div class="net">${ic('share', 16)}لا اتصال. نحاول من جديد.</div>` + h;
  if (T()?.cl && S.clm) h = callBar(T()) + h;
  if (S.sheet) { let q = ''; try { q = SHEETS[S.sheet[0]](S.sheet[1]); } catch (x) { S.sheet = null; } if (q) h += `<div class="shade${S.sheet[0] === 'menu' ? ' side' : ''}" data-a="shade"><div class="sheet" data-a="stay">${q}</div></div>`; }
  const c = 'ph ' + r.c; let ph = app.querySelector('.ph'); if (!ph) { ph = document.createElement('div'); app.prepend(ph); }
  if (ph.className !== c) { ph.className = c; document.body.style.background = r.c === 'd' ? '#1a0f15' : '#fff'; }
  const th = (r.c === 'd' ? 1 : 0) + (r.c === 'd' || /^<div class="hero1/.test(r.h) ? 2 : 0); if (th !== draw.t) { draw.t = th; N?.theme?.(th > 1, th % 2 === 1); }
  const key = S.role + S.scr + (T() ? T().st + T().id : '') + (S.sheet ? S.sheet[0] : '');
  ph.dataset.same = draw.k === key ? '1' : '';
  if (draw.h !== h) { if (S.mvd) { S.mvd = 0; S.shift = now(); } const pd = ph.querySelector('.pd'), sc = pd && draw.k === key ? pd.scrollTop : 0; mv.c.remove(); if (!keep || !ph.contains(el) || !around(ph, h, el)) ph.innerHTML = h; draw.h = h; if (sc) { const q = ph.querySelector('.pd'); if (q) q.scrollTop = sc; } }
  r.after?.(ph); const m = ph.querySelector('[data-map]'); if (m) { if (mv.c.parentNode !== m) m.prepend(mv.c); mv.pad = { t: 0, b: m.parentNode.querySelector(':scope > .sheet') ? 22 : 0 }; mv.th = r.c; if (M.ready) r.map?.(); mv.size(); mv.draw(true); }
  if (keep) { const q = ph.querySelector(`[data-f="${keep.f}"]`); if (q && q !== document.activeElement && document.body.classList.contains('kbd')) { q.focus({ preventScroll: true }); if (keep.a != null) try { q.setSelectionRange(keep.a, keep.a); } catch {} } } else if (r.focus && draw.fk !== S.role + S.scr) ph.querySelector(`[data-f="${r.focus}"]`)?.focus();
  draw.k = key; draw.fk = S.role + S.scr; see(); tickUI(); eye(); soonUI();
}
// a finger is on the screen: nothing under it is replaced until it lifts, so no press is ever lost
let hold = 0, again = false; const lift = () => setTimeout(() => { hold = 0; if (again) { again = false; draw(); } }, 40);
addEventListener('pointerdown', () => { hold = performance.now(); setTimeout(() => { if (again && hold) { again = false; draw(); } }, 720); }, true); addEventListener('pointerup', lift, true); addEventListener('pointercancel', lift, true);
function mapTo(key, o, pts, pad) { mv.set(o); mv.moved = o.moved || null; if (mapTo.k !== key) { mapTo.k = key; mv.move = !!o.move; if (pts && pts.length) mv.fit(pts, pad); } }
const mapBox = (extra = '', c = '') => `<div class="lm ${c}" data-map>${extra}</div>`;
function tickUI() {
  const t = now();
  for (const e of document.querySelectorAll('[data-cd]')) { const s = Math.max(0, Math.ceil((+e.dataset.cd - t) / 1000)); e.textContent = e.dataset.s ? s : `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`; if (s === 0 && e.dataset.end && !e.done) { e.done = 1; setTimeout(draw, 150); } }
  for (const e of document.querySelectorAll('[data-up]')) { const s = Math.max(0, Math.floor((t - +e.dataset.up) / 1000)); e.textContent = `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`; }
  for (const e of document.querySelectorAll('[data-bar]')) { const [a, b] = e.dataset.bar.split(',').map(Number); e.style.width = Math.max(0, Math.min(100, (b - t) / (b - a) * 100)) + '%'; }
}
setInterval(() => { if (!document.hidden) tickUI(); }, 1000);
const cd = (t, o = '') => `<bdi dir="ltr" class="ti" data-cd="${t}" ${o}></bdi>`, upt = t => `<bdi dir="ltr" class="ti" data-up="${t}"></bdi>`, etaOf = d => `<span data-eta>${mins(Math.max(1, S.eta ?? d ?? 1))}</span>`;
