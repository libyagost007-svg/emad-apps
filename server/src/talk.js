// Keeps phone numbers and other apps' names out of what a rider and a driver write to each other: digits in any shape, digits in words, or a number cut into pieces.
const fold = s => String(s || '').normalize('NFKC').replace(/[\u064B-\u065F\u0640\u200b-\u200f\u2060\ufe0f\u20e3]/g, '').replace(/[٠-٩]/g, c => c.charCodeAt(0) - 1632).replace(/[۰-۹]/g, c => c.charCodeAt(0) - 1776).replace(/[أإآٱ]/g, 'ا').replace(/ى/g, 'ي').replace(/ة/g, 'ه').replace(/ؤ/g, 'و').replace(/ئ/g, 'ي').replace(/گ|ڨ/g, 'ق').replace(/ڤ/g, 'ف').replace(/پ/g, 'ب').replace(/چ/g, 'ج').toLowerCase();
const once = s => s.replace(/(\p{L})\1+/gu, '$1');   // «تسسسعة» is «تسعة»
const L = s => s.split(' ').map(w => once(fold(w)));
const NUM = new Map(), put = (v, k, s) => { for (const w of L(s)) if (!NUM.has(w)) NUM.set(w, [v, k]); };
// kind: 1 a digit, 2 ten to nineteen, 3 twenty to ninety, 4 hundreds, 5 the same digit twice, 6 a digit in the plural after how many of it
put(0, 1, 'صفر زيرو زيرؤ سفر صفرا sifr sefr sfr zero ziro o'); put(1, 1, 'واحد واحده وحده وحد احد احدي wahed wahad wa7ed wa7d one'); put(2, 1, 'اثنين اتنين ثنين تنين اثنان اتنان ثنان اتنينه زوز جوز اثنتين تنتين tnen tnin ethnen etnen itnin zoz two'); put(3, 1, 'ثلاثه تلاته ثلاث تلات تلته ثلثه تلاتا tlata talata thalatha tlatha three');
put(4, 1, 'اربعه اربع ربعه اربعا arba arbaa arb3a arba3a four'); put(5, 1, 'خمسه خمس خمسا khamsa khamsah 5amsa hamsa five'); put(6, 1, 'سته ست ستا setta sita sitta six'); put(7, 1, 'سبعه سبع سبعا sab3a sabaa seba sb3a saba seven'); put(8, 1, 'ثمانيه تمانيه تمنيه ثمنيه ثماني تماني تمنيا ثمان تمان تمن tmanya tamanya tmania thmanya eight'); put(9, 1, 'تسعه تسع تسعا tes3a tis3a tesaa tesa ts3a nine');
put(10, 2, 'عشره عشر عشرا 3ashra ashra ten'); [['احداش حداش حداشر احدعش'], ['اطناش اثناش اتناش طناش اتناشر اطناشر'], ['تلطاش تلتاش ثلطاش ثلاثطاش تلاتاش تلطاشر ثلاطاش تلاطاش'], ['اربعطاش ربعطاش اربعتاش اربعطاشر'], ['خمسطاش خمستاش خمسطاشر'], ['سطاش ستاش سطاشر'], ['سبعطاش سبعتاش سبعطاشر'], ['ثمنطاش تمنطاش تمنتاش تمنطاشر ثمانطاش'], ['تسعطاش تسعتاش تسعطاشر']].forEach(([s], i) => put(11 + i, 2, s));
[['عشرين عشرون 3eshrin eshrin ishrin twenty'], ['ثلاثين تلاتين ثلاثون تلتين tlatin thirty'], ['اربعين اربعون ربعين arb3in arbein forty'], ['خمسين خمسون khamsin fifty'], ['ستين ستون setin sixty'], ['سبعين سبعون sab3in seventy'], ['ثمانين تمانين ثمانون تمنين tmanin eighty'], ['تسعين تسعون tes3in tis3in ninety']].forEach(([s], i) => put((i + 2) * 10, 3, s));
[['ميه مايه مئه مياه miya mia'], ['ميتين مئتين مايتين ميتان mitin'], ['ثلاثميه تلاتميه تلتميه ثلاثمئه ثلاثمايه تلاتمايه'], ['اربعميه ربعميه اربعمئه اربعمايه'], ['خمسميه خمسمئه خمسمايه'], ['ستميه ستمئه ستمايه'], ['سبعميه سبعمئه سبعمايه'], ['ثمانميه تمنميه تمانميه ثمانمئه ثمانمايه تمنمايه ثمنميه'], ['تسعميه تسعمئه تسعمايه']].forEach(([s], i) => put((i + 1) * 100, 4, s));
[['صفرين زيروين'], ['واحدين'], ['تنينين اثنينين'], ['ثلاثتين تلاتتين'], ['اربعتين'], ['خمستين'], ['ستتين'], ['سبعتين'], ['ثمانيتين تمنيتين'], ['تسعتين']].forEach(([s], i) => put(i, 5, s)); [['صفار اصفار صفورا زيروات'], ['واحدات وحدات'], ['اثنينات اتنينات تنينات'], ['ثلاثات تلاتات'], ['اربعات'], ['خمسات'], ['ستات'], ['سبعات'], ['ثمانيات تمنيات'], ['تسعات']].forEach(([s], i) => put(i, 6, s));
const UNIT = new Set(L('دقيقه دقايق دقيق دقيقتين ثانيه ثواني ساعه ساعات يوم ايام اسبوع شهر دينار دنانير دنار دل جنيه قرش كيلو كم متر امتار شخص اشخاص نفر انفار راكب ركاب كرسي كراسي شنطه شنط الف الاف طابق دور سنه عام مشوار مشاوير مره مرات بالميه min mins km lyd')), HOW = new Set(L('رقم بيت شقه شارع عماره باب طابق دور الساعه ساعه محل مدرسه موديل سنه عام رقمه')); HOW.delete('رقم');
const CUE = new Set(L('رقمي نمرتي نمره تلفوني تليفوني هاتفي موبايلي نقالي كلمني اتصل اتصلي رن رنلي رنيلي خابرني تلفن هاتف تلفون تليفون موبايل نقال phone mobile call number')), LINK = new Set(L('و ثم بعدين بعدها وبعدين وبعدها فاصله نقطه شرطه ناقص زايد بلس plus dash'));
const APPS = new Set(L('واتس وتس واتساب وتساب واتسابي واتسي وتسابي واتسب واتسات whatsapp whatsap watsapp wats watsap wtsap فيس فيسبوك فيسبوكي فيسي facebook انستا انستقرام انستغرام انستجرام انستاقرام instagram insta تلغرام تلقرام تليغرام تليقرام تيليجرام تليجرام telegram فايبر viber سناب سنابي سناب شات سناب سنابشات snap snapchat ماسنجر مسنجر messenger تيكتوك tiktok ايمو imo سيقنال')); APPS.delete('شات');
/** «ع الواتس», «بالواتس», «عالفيس» */
const bareWord = w => { for (const p of ['', 'ال', 'بال', 'عال', 'لل', 'وال', 'في', 'ب', 'ع', 'و', 'فال']) if (w.startsWith(p) && w.length > p.length + 1 && APPS.has(w.slice(p.length))) return true; return false; };
const numOf = w => { let q = NUM.get(w); if (q) return { v: q[0], k: q[1] }; if (w.length > 2 && w[0] === 'و' && (q = NUM.get(w.slice(1)))) return { v: q[0], k: q[1], and: true }; if (w.length > 4 && w.startsWith('ال') && (q = NUM.get(w.slice(2)))) return { v: q[0], k: q[1] }; return null; };
/** «صفرتسعةواحد» written as one word, three numbers or more */
const glued = w => { if (w.length < 9) return null; const go = (i, n) => { if (i === w.length) return n > 2 ? [] : null; for (let j = Math.min(w.length, i + 9); j > i + 1; j--) { const q = numOf(w.slice(i, j)); if (q) { const r = go(j, n + 1); if (r) return [q, ...r]; } } return null; }; return go(0, 0); };
/** what is written, as chains of digits: each chain is one run of numbers with nothing but marks, faces and joining words between them */
export function chains(text) {
  let s = fold(text).replace(/(^|\D)([0-3]?\d)([/\-.])([01]?\d)\3(20\d\d)(?!\d)/g, (m, a, d, z, mo) => +d && +d < 32 && +mo && +mo < 13 ? a + ' ' : m).replace(/(^|[^\d:])([012]?\d):([0-5]\d)(?![\d:])/g, '$1 ساعه ');
  s = s.replace(/(^|\D)([1-9]\d?)-(\d{4,6})(?!\d)/g, (m, a, x, y) => /^9[1-6]$/.test(x) ? m : a + ' ');   // a car's plate
  s = s.replace(/[0-9oli|ه٥](?:[\s.\-_/()،,]*[0-9oli|ه]){6,}/g, m => (m.match(/\d/g) || []).length > 4 ? m.replace(/o/g, '0').replace(/[li|]/g, '1').replace(/ه/g, '5') : m);
  s = s.replace(/(^|[^\p{L}])((?:\p{L}[\s.\-_*،,]+){2,}\p{L})(?![\p{L}])/gu, (m, a, b) => a + b.replace(/[^\p{L}]/gu, ''));   // letters set apart one by one
  for (const w of ['wa7ed', 'wa7d', 'arb3a', 'arba3a', '5amsa', 'sab3a', 'sb3a', 'tes3a', 'tis3a', 'ts3a', '3ashra', '3eshrin', 'arb3in', 'sab3in', 'tes3in', 'tis3in']) s = s.replaceAll(w, ' ' + String.fromCharCode(97 + NUM.get(once(w))[1]) + 'q' + NUM.get(once(w))[0] + 'q ');
  const tk = []; let app = /(?:https?:|www\.|\b[a-z0-9-]+\.(?:com|net|ly|org|me)\b|@[a-z0-9_.]{3,})/.test(s), cue = false;
  for (const m of s.matchAll(/([bcdefg])q(\d+)q|(\d+)|(\p{L}+)/gu)) {
    if (m[1]) { tk.push({ v: +m[2], k: m[1].charCodeAt(0) - 97 }); continue; } if (m[3]) { tk.push({ d: m[3] }); continue; }
    const w = once(m[4]), q = numOf(w); if (q) { tk.push(q); continue; } const g = glued(w); if (g) { tk.push(...g); continue; }
    if (bareWord(w)) app = true; if (CUE.has(w) || CUE.has(w.replace(/^(?:و|ال|ع|علي)/, ''))) cue = true;
    tk.push(LINK.has(w) ? { and: w === 'و', link: true } : UNIT.has(w) || UNIT.has(w.replace(/^(?:ال|و)/, '')) ? { unit: true, how: HOW.has(w) } : { word: true, how: HOW.has(w) || HOW.has(w.replace(/^(?:ال|و|في|ب)/, '')) });
  }
  const out = []; let cur = null, g = null, and = false, before = false; const flush = () => { if (g && cur) cur.s += String(g.v); g = null; }, open1 = () => { if (!cur) { cur = { s: '', how: before }; } }, end = unit => { flush(); if (cur && cur.s) out.push({ s: cur.s, plain: !unit && !(cur.how && cur.s.length < 5) }); cur = null; };
  for (let i = 0; i < tk.length; i++) {
    const t = tk[i], j = and || t.and; if (t.link) { and = and || t.and; continue; } and = false;
    if (t.word || t.unit) { end(!!t.unit && !!cur && (cur.s + (g ? g.v : '')).length < 5); before = !!t.how; continue; }
    open1();
    if (t.d) { flush(); const n = tk[i + 1]; cur.s += n && n.k === 6 && t.d.length === 1 ? '' : t.d; if (n && n.k === 6 && t.d.length === 1) { cur.s += String(n.v).repeat(+t.d); i++; } continue; }
    if (t.k === 5) { flush(); cur.s += String(t.v).repeat(2); continue; } if (t.k === 6) { if (g && g.k === 1 && g.v > 1) { const n = g.v; g = null; cur.s += String(t.v).repeat(n); } else { flush(); cur.s += String(t.v); } continue; }
    if (g && j && ((g.k === 1 && g.v && t.k === 3 && !g.done) || (g.k === 4 && t.k < 4 && !g.done))) { const was = g.k; g = { v: g.v + t.v, k: was === 4 && t.k === 1 ? 1 : 9, done: was !== 4 || t.k !== 1 }; if (was === 4 && t.k === 1) g.done = false; continue; }
    if (g && !j && g.k === 1 && g.v > 2 && !g.done && t.k === 4 && t.v === 100) { g = { v: g.v * 100, k: 4 }; continue; }   // «خمسة مية»
    flush(); g = { v: t.v, k: t.k };
  }
  end(false); return { runs: out, app, cue };
}
const FULL = /^(?:(?:00)?218|0)?0?9[1-6]\d{7}/, PART = /^(?:(?:00)?218|0)?0?9[1-6]\d{4}/;
const joined = (runs, re, last) => { for (let i = 0; i < runs.length; i++) { const s = runs.slice(i).join(''); if (re.test(s) && (!last || i < runs.length - last || runs.slice(i).join('').length)) return true; } return false; };
/** what in `text` would take the two outside the app: 'phone', 'app' or null. `was` holds the digits this person sent just before, in order; `place` is a place's name, where only a phone counts. */
export function outside(text, { was = [], place = false } = {}) {
  const c = chains(text), plain = c.runs.filter(r => r.plain).map(r => r.s), all = c.runs.map(r => r.s);
  if (all.some(s => place ? FULL.test(s) : s.length >= 7) || joined(plain, FULL)) return 'phone'; if (place) return null;
  if (c.cue && plain.join('').length >= 6) return 'phone'; if (plain.length && was.length && joined([...was, ...plain], PART)) return 'phone'; return c.app ? 'app' : null;
}
/** the digits to remember from a message that was let through */
export const pieces = text => chains(text).runs.filter(r => r.plain).map(r => r.s);
