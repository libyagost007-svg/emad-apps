'use strict';
/*
 * خانة: يقرأ أجزاء ملف Word (OOXML) ويرتّبها صفحاتٍ بعناصر HTML، ثم تُطبع إلى PDF.
 * كل نص المستند يدخل الصفحة عبر textContent فقط، فلا يستطيع ملف أن يحقن شيئًا.
 * وحدة الترتيب: 8 بكسل لكل نقطة (ثُمن النقطة هو وحدة حدود Word)، ثم تُصغَّر الصفحة كلها عند الطباعة.
 */
const K = 8, TW = K / 20, EMU = K / 12700, HP = K / 2;
const NS = { svg: 'http://www.w3.org/2000/svg' };

// ───────────── أدوات XML ─────────────
const kids = (e, n) => { const r = []; if (e) for (let c = e.firstElementChild; c; c = c.nextElementSibling) if (!n || c.localName === n) r.push(c); return r; };
const kid = (e, n) => { if (e) for (let c = e.firstElementChild; c; c = c.nextElementSibling) if (c.localName === n) return c; return null; };
const path = (e, ...ns) => { for (const n of ns) e = kid(e, n); return e; };
const at = (e, n) => { if (!e) return null; const v = e.getAttribute('w:' + n); if (v !== null) return v; for (const a of e.attributes) if (a.localName === n) return a.value; return null; };
const deep = (e, n) => { if (!e) return null; for (const x of e.getElementsByTagNameNS('*', n)) return x; return null; };
const num = (v, d = 0) => { const f = parseFloat(v); return isFinite(f) ? f : d; };
/** أرقام الملفات التالفة تُحصر في ما يقبله Word. */
const lim = (v, a, b) => Math.min(b, Math.max(a, v)), count = v => lim(Math.round(num(v)), 0, 63);
/** قياس: بالعشرين من النقطة، أو بوحدة مكتوبة (12pt، 2cm). */
const len = v => { if (v == null) return null; const m = /^(-?[\d.]+)(pt|cm|mm|in|pc|pi)$/.exec(v); return lim(m ? num(m[1]) * { pt: 20, cm: 566.929, mm: 56.6929, in: 1440, pc: 240, pi: 240 }[m[2]] : num(v), -31680, 31680) * TW; };
const on = (e, n) => { const c = kid(e, n); if (!c) return undefined; const v = at(c, 'val'); return !(v === '0' || v === 'false' || v === 'off' || v === 'none'); };
const val = (e, n) => at(kid(e, n), 'val');
const el = (t, c, css) => { const e = document.createElement(t); if (c) e.className = c; if (css) Object.assign(e.style, css); return e; };
const sv = (t, a) => { const e = document.createElementNS(NS.svg, t); for (const k in a) if (a[k] != null) e.setAttribute(k, a[k]); return e; };
const px = v => v + 'px';
const box = e => e.getBoundingClientRect();
const ARAB = /[\u0590-\u08FF\uFB1D-\uFDFF\uFE70-\uFEFC]/;
const LATIN = /[A-Za-z\u00C0-\u024F\u0370-\u04FF]/;

// ───────────── أجزاء الملف ─────────────
const parts = {};
async function part(p) {
  if (p in parts) return parts[p];
  const r = await fetch('docx/' + encodeURIComponent(p)); if (!r.ok) return parts[p] = null;
  const b = new Uint8Array(await r.arrayBuffer());
  const enc = b[0] === 0xFF && b[1] === 0xFE ? 'utf-16le' : b[0] === 0xFE && b[1] === 0xFF ? 'utf-16be' : 'utf-8';
  const d = new DOMParser().parseFromString(new TextDecoder(enc).decode(b).replace(/^\uFEFF?\s*/, ''), 'application/xml');
  if (d.getElementsByTagName('parsererror').length) return parts[p] = null;
  return parts[p] = d.documentElement;
}
/** علاقات جزء: المعرّف ← المسار داخل الملف. */
async function rels(p) {
  const i = p.lastIndexOf('/'), dir = p.slice(0, i + 1), x = await part(dir + '_rels/' + p.slice(i + 1) + '.rels'), m = {};
  for (const r of kids(x, 'Relationship')) {
    let t = r.getAttribute('Target') || ''; const ext = r.getAttribute('TargetMode') === 'External';
    if (!ext) { if (t[0] === '/') t = t.slice(1); else { const s = dir.split('/').filter(Boolean); for (const q of t.split('/')) if (q === '..') s.pop(); else if (q !== '.') s.push(q); t = s.join('/'); } }
    m[r.getAttribute('Id')] = { t, ext, type: (r.getAttribute('Type') || '').split('/').pop() };
  }
  return m;
}

// ───────────── الخطوط ─────────────
/** مقاييس السطر الحقيقية لخطوط Word الشائعة (صعود، نزول، فراغ)، فتبقى الأسطر والصفحات في أماكنها حتى لو استُبدل رسم الخط. */
const METRIC = {
  'arial': [.9053, .2119, .0327], 'helvetica': [.9053, .2119, .0327], 'times new roman': [.8911, .2163, .0425], 'courier new': [.8325, .3003, 0],
  'calibri': [.9521, .2686, 0], 'calibri light': [.9521, .2686, 0], 'candara': [.9521, .2686, 0], 'corbel': [.9521, .2686, 0], 'constantia': [.9521, .2686, 0],
  'cambria': [.9502, .2222, 0], 'tahoma': [1.0005, .2065, 0], 'verdana': [1.0054, .2100, 0], 'segoe ui': [1.0791, .2510, 0], 'georgia': [.9170, .2192, 0],
  'microsoft sans serif': [.9219, .2100, 0], 'trebuchet ms': [.9390, .2222, 0], 'arial black': [1.1006, .3096, 0], 'comic sans ms': [1.1021, .2915, 0], 'impact': [1.0088, .2109, 0],
};
/** أسماء عائلات الخطوط المرفقة في التطبيق (المفتاح كما في Fonts.kt). */
const FAMILY = {
  naskh: 'Noto Naskh Arabic', amiri: 'Amiri', sans: 'Noto Sans Arabic', tajawal: 'Tajawal', kufi: 'Noto Kufi Arabic', latin: 'Noto Sans', serif: 'Noto Serif',
  scheherazade: 'Scheherazade New', markazi: 'Markazi Text', vazir: 'Vazirmatn', lateef: 'Lateef', harmattan: 'Harmattan', plex: 'IBM Plex Sans Arabic', cairo: 'Cairo',
  almarai: 'Almarai', changa: 'Changa', messiri: 'El Messiri', readex: 'Readex Pro', rubik: 'Rubik', mada: 'Mada', alexandria: 'Alexandria', estedad: 'Estedad',
  reemkufi: 'Reem Kufi', kufam: 'Kufam', zain: 'Zain', mirza: 'Mirza', ruqaa: 'Aref Ruqaa', lemonada: 'Lemonada', baloo: 'Baloo Bhaijaan 2', playpen: 'Playpen Sans Arabic',
  marhey: 'Marhey', lalezar: 'Lalezar', jomhuria: 'Jomhuria', katibeh: 'Katibeh', rakkas: 'Rakkas', qahiri: 'Qahiri', blaka: 'Blaka', vibes: 'Vibes'
};
const SAME = { 'amiri quran': 'amiri', 'scheherazade': 'scheherazade', 'vazir': 'vazir', 'droid arabic naskh': 'naskh', 'droid arabic kufi': 'kufi', 'droid sans arabic': 'sans', 'markazi': 'markazi', 'aref ruqaa ink': 'ruqaa' };
/** أقرب خط عربي مرفق لكل خط Word غير موجود. */
const NEAR = [
  [/simplified arabic|akhbar|al-mohanad|mohanad|ae_alarabiya|naskh|times new roman|cambria|georgia/, 'naskh'],
  [/traditional arabic|arabic transparent|thuluth|diwan|ae_almateen|kfgqpc|me_quran|uthman/, 'amiri'],
  [/sakkal|arabic typesetting|uighur|jameel|nastaleeq/, 'lateef'], [/andalus|aldhabi|urdu typesetting/, 'scheherazade'], [/kufi|monotype koufi/, 'kufi'], [/ruq|diwani|farsi simple/, 'ruqaa'],
  [/bold heading|mudir|pt simple|titr/, 'lalezar'], [/dubai|din next|ge ss|frutiger|ge dinar|neo sans/, 'tajawal'], [/hacen|cocon/, 'almarai'],
  [/arial|calibri|tahoma|verdana|segoe|helvetica|sans|aptos|candara|corbel|trebuchet/, 'sans'],
];
/** خطوط لاتينية بعرض الحروف نفسه تمامًا (Liberation وCarlito وCaladea). */
const WF = {
  sans: [/^(arial|helvetica|arial unicode ms|microsoft sans serif)$/, 'Liberation Sans', [.9053, .2119, .0327]],
  carlito: [/^calibri( light)?$/, 'Carlito', [.9521, .2686, 0]],
  caladea: [/^cambria( math)?$/, 'Caladea', [.9502, .2222, 0]],
  mono: [/courier|consolas|mono|fixed/, 'Liberation Mono', [.8325, .3003, 0]],
  serif: [/^(times|times new roman)$/, 'Liberation Serif', [.8911, .2163, .0425]],
};
const SYMBOL = /^(symbol|wingdings( 2| 3)?|webdings|zapfdingbats)$/;
const Fonts = {
  list: [], embed: {}, table: {}, made: {}, wait: [], swaps: new Map(), exact: true,
  async init(rel) {
    this.list = await (await fetch('fonts.json')).json();
    const ft = Object.values(rel).find(r => r.type === 'fontTable'); if (!ft) return;
    const x = await part(ft.t), rs = await rels(ft.t);
    for (const f of kids(x, 'font')) {
      const n = (at(f, 'name') || '').toLowerCase(); this.table[n] = { family: val(f, 'family'), alt: val(f, 'altName') };
      for (const [t, w, s] of [['embedRegular', 'normal', 'normal'], ['embedBold', 'bold', 'normal'], ['embedItalic', 'normal', 'italic'], ['embedBoldItalic', 'bold', 'italic']]) {
        const e = kid(f, t), r = e && rs[at(e, 'id')]; if (r) (this.embed[n] = this.embed[n] || []).push({ w, s, t: r.t, key: at(e, 'fontKey') });
      }
    }
  },
  norm: n => n.toLowerCase().trim(),
  /** خط موجود فعلًا في الهاتف بهذا الاسم: خط المستخدم أولًا ثم المرفق. */
  local(n) {
    const u = this.list.filter(f => f.user && this.norm(f.word).replace(/ (regular|bold)$/, '') === n); if (u.length) return u;
    const k = SAME[n] || Object.keys(FAMILY).find(k => FAMILY[k].toLowerCase() === n); return k ? this.list.filter(f => !f.user && f.family === k) : [];
  },
  /** يجهّز خطًا باسم من المستند، للعربية (a) أو اللاتينية (l)، ويرجع اسمه في CSS مع بدائله. */
  get(name, arab) {
    const n = this.norm(name || 'Times New Roman'), id = n + (arab ? '|a' : '|l'); let m = this.made[id];
    if (!m) { m = this.made[id] = { css: 'w' + Object.keys(this.made).length, m: [.9, .25, 0] }; this.make(n, name, arab, m); }
    return m;
  },
  stack(name, arab) { return `${this.get(name, arab).css},${this.get(name, !arab).css},sans-serif`; },
  make(n, name, arab, m) {
    const over = METRIC[n];
    const add = (load, w, s, extra) => this.wait.push((async () => {
      let b = await load(); if (!b) return false;
      m.m = extra && extra.metric || this.metrics(b) || m.m;
      const d = { weight: w, style: s, ascentOverride: m.m[0] * 100 + '%', descentOverride: m.m[1] * 100 + '%', lineGapOverride: m.m[2] * 100 + '%' };
      try { const f = new FontFace(m.css, b, d); await f.load(); document.fonts.add(f); return true; } catch (e) { return false; }
    })());
    const buf = u => async () => { const r = await fetch(u); return r.ok ? r.arrayBuffer() : null; };
    if (this.embed[n]) { // خط مضمّن في الملف نفسه
      for (const e of this.embed[n]) add(async () => { const b = await buf('docx/' + encodeURIComponent(e.t))(); return b && this.unmask(b, e.key); }, e.w, e.s);
      return;
    }
    const mine = l => { const v = l.filter(f => f.wght); if (v.length) { add(buf('font/' + v[0].key), '100 900', 'normal', { metric: over }); return; } for (const f of l) add(buf('font/' + f.key), f.bold ? 'bold' : 'normal', 'normal', { metric: over }); };
    const have = this.local(n); if (have.length) { mine(have); return; }
    if (SYMBOL.test(n)) { m.m = [.9, .25, 0]; return; }
    const roman = (this.table[n] || {}).family === 'roman'; m.swap = true;
    if (arab) {
      const alt = (this.table[n] || {}).alt, l2 = alt ? this.local(this.norm(alt)) : [];
      const key = (NEAR.find(r => r[0].test(n)) || [0, roman ? 'naskh' : 'sans'])[1]; const l = l2.length ? l2 : this.list.filter(f => !f.user && f.family === key);
      m.to = l2.length ? alt : FAMILY[key]; mine(l);
    } else {
      let k = Object.keys(WF).find(k => WF[k][0].test(n)); if (!k) k = roman || /arabic|majalla|andalus|serif|georgia|garamond|book/.test(n) && !/sans/.test(n) ? 'serif' : 'sans';
      const [, fam, mt] = WF[k]; m.to = fam;
      for (const [q, w, s] of [['', 'normal', 'normal'], ['_b', 'bold', 'normal'], ['_i', 'normal', 'italic'], ['_bi', 'bold', 'italic']]) add(buf(`wf/${k}${q}.woff2`), w, s, { metric: over || mt });
    }
  },
  /** يسجّل أن حروفًا ظهرت فعلًا بهذا الخط، ليعرف المستخدم ما الذي استُبدل. */
  used(name, arab) { const m = this.get(name, arab); if (!m.swap) return; const o = this.swaps.get(name); if (!o || (arab && !o.arab)) this.swaps.set(name, { to: m.to, arab }); if (arab || !/^(Liberation|Carlito|Caladea)/.test(m.to)) this.exact = false; },
  /** ascent وdescent وlineGap كما يحسبها Word على ويندوز. */
  metrics(b) {
    const d = new DataView(b); if (b.byteLength < 100) return null; let o = 0; if (d.getUint32(0) === 0x74746366) o = d.getUint32(12);
    if (![0x00010000, 0x4F54544F, 0x74727565].includes(d.getUint32(o))) return null;
    const t = {}; for (let i = 0, n = d.getUint16(o + 4); i < n; i++) { const r = o + 12 + i * 16; t[String.fromCharCode(d.getUint8(r), d.getUint8(r + 1), d.getUint8(r + 2), d.getUint8(r + 3))] = d.getUint32(r + 8); }
    if (!t.head || !t.hhea) return null; const em = d.getUint16(t.head + 18), h = t.hhea, ha = d.getInt16(h + 4), hd = -d.getInt16(h + 6), hg = d.getInt16(h + 8), q = t['OS/2'];
    if (!q) return [ha / em, hd / em, hg / em];
    if (d.getUint16(q + 62) & 128) return [d.getInt16(q + 68) / em, -d.getInt16(q + 70) / em, Math.max(0, d.getInt16(q + 72)) / em];
    const wa = d.getUint16(q + 74), wd = d.getUint16(q + 76); return [wa / em, wd / em, Math.max(0, hg - (wa + wd - ha - hd)) / em];
  },
  /** الخطوط المضمّنة في docx أول 32 بايت منها مشفّرة بمفتاح مكتوب في fontTable. */
  unmask(b, key) {
    const k = (key || '').replace(/[^0-9a-fA-F]/g, ''); if (k.length !== 32) return b; const u = new Uint8Array(b.slice(0)), g = []; for (let i = 0; i < 16; i++) g.push(parseInt(k.substr(30 - i * 2, 2), 16));
    for (let i = 0; i < 32; i++) u[i] ^= g[i % 16]; return u.buffer;
  },
  async ready() { while (this.wait.length) { const w = this.wait; this.wait = []; await Promise.all(w); } }
};
/** رموز Wingdings وSymbol الشائعة بحروف Unicode. */
const SYM = {
  wingdings: { 0x6C: '●', 0x6D: '❍', 0x6E: '■', 0x6F: '□', 0x71: '❑', 0x72: '❒', 0x75: '◆', 0x76: '❖', 0x77: '⬥', 0x9F: '•', 0xA7: '▪', 0xA8: '◻', 0xD8: '➢', 0xE0: '→', 0xDF: '←', 0xE1: '↑', 0xE2: '↓', 0xE8: '➔', 0xF0: '⇨', 0xEF: '⇦', 0xFB: '✗', 0xFC: '✓', 0xFD: '☒', 0xFE: '☑', 0x28: '☎', 0x29: '✆', 0x2A: '✉', 0x46: '☞', 0x45: '☜', 0x4A: '☺', 0xAB: '★', 0xB6: '✰', 0x22: '✂', 0x9E: '·', 0xA1: '○', 0xA4: '◉', 0x73: '⬧', 0x74: '⧫' },
  'wingdings 2': { 0x50: '✓', 0x4F: '✗', 0x52: '☑', 0x54: '☒', 0xA3: '□', 0x97: '●', 0x98: '●', 0x99: '○' }, webdings: { 0x61: '✔', 0x72: '✘', 0x63: '□', 0x67: '■' },
  symbol: { 0xB7: '•', 0xB0: '°', 0xB1: '±', 0xB4: '×', 0xB8: '÷', 0xB9: '≠', 0xA3: '≤', 0xB3: '≥', 0xD6: '√', 0xA5: '∞', 0x61: 'α', 0x62: 'β', 0x67: 'γ', 0x64: 'δ', 0x70: 'π', 0x6D: 'μ', 0x57: 'Ω', 0x44: 'Δ', 0x53: 'Σ', 0xAE: '→', 0xAC: '←', 0xAD: '↑', 0xAF: '↓', 0xDE: '⇒', 0x2D: '−', 0x2A: '∗' }
};
const symbol = (font, code) => { const t = SYM[(font || '').toLowerCase()]; const c = code & 0xFF; if (t && t[c]) return t[c]; return code >= 0xF000 && code <= 0xF0FF ? (t ? '▪' : String.fromCharCode(c)) : String.fromCodePoint(code); };

// ───────────── التنسيقات ─────────────
const Doc = { styles: {}, rDef: {}, pDef: {}, nums: {}, abs: {}, theme: {}, set: {}, notes: {}, ends: {} };
const HL = { yellow: '#ff0', green: '#0f0', cyan: '#0ff', magenta: '#f0f', blue: '#00f', red: '#f00', darkBlue: '#000080', darkCyan: '#008080', darkGreen: '#008000', darkMagenta: '#800080', darkRed: '#800000', darkYellow: '#808000', darkGray: '#808080', lightGray: '#c0c0c0', black: '#000', white: '#fff' };
const hex = v => v && /^[0-9a-fA-F]{6}$/.test(v) ? '#' + v : null;
const rgb = h => [1, 3, 5].map(i => parseInt(h.substr(i, 2), 16));
function shade(e) {
  if (!e) return undefined; const v = at(e, 'val'), f = hex(at(e, 'fill')), c = hex(at(e, 'color')) || '#000000'; if (v === 'nil') return null;
  const p = v === 'solid' ? 1 : /^pct(\d+)/.test(v) ? RegExp.$1 / 100 : 0; if (!p) return f; const a = rgb(c), b = rgb(f || '#ffffff');
  return '#' + a.map((x, i) => Math.round(x * p + b[i] * (1 - p)).toString(16).padStart(2, '0')).join('');
}
const dark = h => { if (!h) return false; const [r, g, b] = rgb(h); return .299 * r + .587 * g + .114 * b < 96; };
const LINE = { single: 'solid', thick: 'solid', double: 'double', triple: 'double', dotted: 'dotted', dashed: 'dashed', dashSmallGap: 'dashed', dotDash: 'dashed', dotDotDash: 'dashed', wave: 'solid', inset: 'inset', outset: 'outset', threeDEmboss: 'ridge', threeDEngrave: 'groove' };
/** حد واحد: {w,s,c,sp} أو null (بلا حد). */
function edge(e) {
  if (!e) return undefined; const v = at(e, 'val'); if (!v || v === 'nil' || v === 'none') return null; const s = LINE[v] || (/(thin|thick).*Gap/.test(v) ? 'double' : 'solid'); let w = lim(num(at(e, 'sz'), 4), 1, 96);
  if (s === 'double') w = Math.max(3, /Gap/.test(v) ? w * 1.5 : w * 3); return { w, s, c: hex(at(e, 'color')) || '#000', sp: lim(num(at(e, 'space')), 0, 31) * K };
}
function edges(e) { if (!e) return undefined; const o = {}; for (const c of kids(e)) { const n = { start: 'left', end: 'right' }[c.localName] || c.localName; o[n] = edge(c); } return o; }
const css = b => b ? `${b.w}px ${b.s} ${b.c}` : 'none';

const themeFont = t => { if (!t) return null; const m = /^(major|minor)(Ascii|HAnsi|EastAsia|Bidi)$/.exec(t); if (!m) return null; const f = Doc.theme[m[1]] || {}; return m[2] === 'Bidi' ? f.cs || f.arab : m[2] === 'EastAsia' ? f.ea : f.latin; };
function rPr(e) {
  const o = {}; if (!e) return o;
  for (const c of kids(e)) {
    const v = at(c, 'val');
    switch (c.localName) {
      case 'rStyle': o.style = v; break;
      case 'rFonts': { const f = {}; const g = (k, t) => { const x = themeFont(at(c, t)) || at(c, k); if (x) f[k] = x; }; g('ascii', 'asciiTheme'); g('hAnsi', 'hAnsiTheme'); g('cs', 'cstheme'); o.fonts = f; break; }
      case 'b': case 'bCs': case 'i': case 'iCs': case 'strike': case 'dstrike': case 'caps': case 'smallCaps': case 'vanish': case 'rtl': case 'cs': o[c.localName] = on(e, c.localName); break;
      case 'sz': case 'szCs': o[c.localName] = lim(/pt$/.test(v) ? parseFloat(v) * 2 : num(v, 20), 2, 3276); break;
      case 'color': o.color = v === 'auto' ? null : hex(v); break;
      case 'u': o.u = v || 'single'; o.uc = hex(at(c, 'color')); break;
      case 'highlight': o.hl = HL[v] || null; break;
      case 'shd': o.shd = shade(c); break;
      case 'vertAlign': o.vert = v; break;
      case 'position': o.pos = num(v) * HP; break;
      case 'spacing': o.sp = len(v); break;
      case 'w': o.w = lim(num(v, 100), 1, 600) / 100; break;
      case 'bdr': o.bdr = edge(c); break;
    }
  }
  return o;
}
function pPr(e) {
  const o = {}; if (!e) return o;
  for (const c of kids(e)) {
    const v = at(c, 'val'), n = c.localName;
    switch (n) {
      case 'pStyle': o.style = v; break;
      case 'jc': o.jc = v; break;
      case 'bidi': case 'keepNext': case 'keepLines': case 'pageBreakBefore': case 'widowControl': case 'contextualSpacing': o[n] = on(e, n); break;
      case 'ind': {
        const i = {}; const g = (k, ...a) => { for (const x of a) { const t = at(c, x); if (t != null) { i[k] = len(t); return; } } };
        g('l', 'start', 'left'); g('r', 'end', 'right'); g('f', 'firstLine'); if (at(c, 'hanging') != null) i.f = -len(at(c, 'hanging')); o.ind = i; break;
      }
      case 'spacing': {
        const s = {}; if (at(c, 'before') != null) { s.b = len(at(c, 'before')); s.ba = false; } if (at(c, 'after') != null) { s.a = len(at(c, 'after')); s.aa = false; }
        const t = x => x === '1' || x === 'true' || x === 'on'; if (at(c, 'beforeAutospacing') != null) s.ba = t(at(c, 'beforeAutospacing')); if (at(c, 'afterAutospacing') != null) s.aa = t(at(c, 'afterAutospacing'));
        if (at(c, 'line') != null) { s.rule = at(c, 'lineRule') || 'auto'; s.line = s.rule === 'auto' ? lim(num(at(c, 'line'), 240) / 240, .1, 132) : Math.abs(len(at(c, 'line'))); } o.sp = s; break;
      }
      case 'numPr': o.num = { id: val(c, 'numId'), lvl: val(c, 'ilvl') }; break;
      case 'tabs': o.tabs = kids(c, 'tab').map(t => ({ v: at(t, 'val'), p: len(at(t, 'pos')), l: at(t, 'leader') })); break;
      case 'pBdr': o.bdr = edges(c); break;
      case 'shd': o.shd = shade(c); break;
      case 'framePr': o.frame = c; break;
      case 'rPr': o.mark = rPr(c); break;
      case 'sectPr': o.sect = c; break;
    }
  }
  return o;
}
/** دمج تنسيقين: الثاني يغلب، والأجزاء المركّبة تُدمج داخليًا. */
function mix(a, b) {
  const o = Object.assign({}, a); for (const k in b) { if (b[k] === undefined) continue;
    if (k === 'fonts' || k === 'ind' || k === 'sp' && typeof b[k] === 'object' || k === 'num') { const x = Object.assign({}, a[k]); for (const j in b[k]) if (b[k][j] != null) x[j] = b[k][j]; o[k] = x; }
    else if (k === 'tabs') { const cut = b.tabs.map(t => Math.round(t.p)); o.tabs = (a.tabs || []).filter(t => !cut.includes(Math.round(t.p))).concat(b.tabs); }
    else o[k] = b[k]; }
  return o;
}
function tblPr(e) {
  const o = {}; if (!e) return o; const m = kid(e, 'tblCellMar'); const w = c => { const t = at(c, 'type'), v = at(c, 'w'); if (v == null) return null; if (t === 'pct' || /%$/.test(v)) return { pct: /%$/.test(v) ? parseFloat(v) / 100 : num(v) / 5000 }; return t === 'auto' || t === 'nil' ? null : { px: len(v) }; };
  if (kid(e, 'tblStyle')) o.style = val(e, 'tblStyle'); if (kid(e, 'tblW')) o.w = w(kid(e, 'tblW')); if (kid(e, 'jc')) o.jc = val(e, 'jc'); if (kid(e, 'tblInd')) o.ind = len(at(kid(e, 'tblInd'), 'w')) || 0;
  if (kid(e, 'tblBorders')) o.bdr = edges(kid(e, 'tblBorders')); if (kid(e, 'tblLayout')) o.fixed = at(kid(e, 'tblLayout'), 'type') === 'fixed'; if (kid(e, 'bidiVisual')) o.bidi = on(e, 'bidiVisual');
  if (m) { o.mar = {}; for (const c of kids(m)) o.mar[{ start: 'left', end: 'right' }[c.localName] || c.localName] = lim(num(at(c, 'w')), 0, 31680) * TW; }
  if (kid(e, 'tblLook')) o.look = kid(e, 'tblLook'); if (kid(e, 'tblpPr')) o.float = kid(e, 'tblpPr'); if (kid(e, 'shd')) o.shd = shade(kid(e, 'shd')); if (kid(e, 'tblStyleRowBandSize')) o.band = Math.max(1, count(val(e, 'tblStyleRowBandSize'))); if (kid(e, 'tblCellSpacing')) o.gap = lim(num(at(kid(e, 'tblCellSpacing'), 'w')), 0, 1440) * TW;
  return o;
}
const mixT = (a, b) => { const o = Object.assign({}, a, b); if (a.bdr && b.bdr) o.bdr = Object.assign({}, a.bdr, b.bdr); if (a.mar && b.mar) o.mar = Object.assign({}, a.mar, b.mar); return o; };
function tcPr(e) {
  const o = {}; if (!e) return o; const m = kid(e, 'tcMar'), w = kid(e, 'tcW');
  if (w && at(w, 'type') !== 'auto' && at(w, 'type') !== 'nil') o.w = at(w, 'type') === 'pct' || /%$/.test(at(w, 'w')) ? null : Math.max(0, len(at(w, 'w')) || 0); o.span = Math.max(1, count(val(e, 'gridSpan'))); if (kid(e, 'vMerge')) o.vm = val(e, 'vMerge') === 'restart' ? 'restart' : 'continue';
  if (kid(e, 'tcBorders')) o.bdr = edges(kid(e, 'tcBorders')); if (kid(e, 'shd')) o.shd = shade(kid(e, 'shd')); if (kid(e, 'vAlign')) o.va = val(e, 'vAlign'); if (kid(e, 'textDirection')) o.dir = val(e, 'textDirection');
  if (m) { o.mar = {}; for (const c of kids(m)) o.mar[{ start: 'left', end: 'right' }[c.localName] || c.localName] = lim(num(at(c, 'w')), 0, 31680) * TW; } return o;
}
async function loadStyles(rel) {
  const by = t => Object.values(rel).find(r => r.type === t); const get = async t => by(t) ? part(by(t).t) : null;
  const th = await get('theme'); for (const k of ['major', 'minor']) { const f = deep(th, k + 'Font'); if (f) { const g = n => { const c = kid(f, n); return c && c.getAttribute('typeface') || null; }; const ar = kids(f, 'font').find(x => x.getAttribute('script') === 'Arab'); Doc.theme[k] = { latin: g('latin'), cs: g('cs'), ea: g('ea'), arab: ar && ar.getAttribute('typeface') || (k === 'major' ? 'Times New Roman' : 'Arial') }; } }
  for (const c of kids(deep(th, 'clrScheme'))) { const x = c.firstElementChild; Doc.theme['c_' + c.localName] = x ? '#' + (x.getAttribute('lastClr') || x.getAttribute('val') || '000000') : null; }
  const st = await get('styles'); const dd = kid(st, 'docDefaults'); Doc.rDef = rPr(path(dd, 'rPrDefault', 'rPr')); Doc.pDef = pPr(path(dd, 'pPrDefault', 'pPr'));
  for (const s of kids(st, 'style')) {
    const o = { type: at(s, 'type'), base: val(s, 'basedOn'), p: pPr(kid(s, 'pPr')), r: rPr(kid(s, 'rPr')), t: tblPr(kid(s, 'tblPr')), c: tcPr(kid(s, 'tcPr')), cond: {} };
    for (const x of kids(s, 'tblStylePr')) o.cond[at(x, 'type')] = { p: pPr(kid(x, 'pPr')), r: rPr(kid(x, 'rPr')), c: tcPr(kid(x, 'tcPr')), t: tblPr(kid(x, 'tblPr')) };
    Doc.styles[at(s, 'styleId')] = o; const d = at(s, 'default'); if (d === '1' || d === 'true') Doc[o.type + 'Def'] = at(s, 'styleId');
  }
  const se = await get('settings'); const cp = kid(se, 'compat'); let mode = 12; for (const c of kids(cp, 'compatSetting')) if (at(c, 'name') === 'compatibilityMode') mode = num(at(c, 'val'), 12);
  Doc.set = { evenOdd: on(se, 'evenAndOddHeaders'), tab: len(val(se, 'defaultTabStop')) || 720 * TW, mode, add: on(cp, 'doNotUseHTMLParagraphAutoSpacing'), split: on(cp, 'splitPgBreakAndParaMark'), mirror: on(se, 'mirrorMargins') };
  const nm = await get('numbering');
  for (const a of kids(nm, 'abstractNum')) { const lv = {}; for (const l of kids(a, 'lvl')) lv[at(l, 'ilvl')] = level(l); Doc.abs[at(a, 'abstractNumId')] = { lv, link: val(a, 'numStyleLink'), name: val(a, 'styleLink'), cnt: {} }; }
  for (const n of kids(nm, 'num')) { const ov = {}; for (const o of kids(n, 'lvlOverride')) ov[at(o, 'ilvl')] = { start: val(o, 'startOverride'), lvl: kid(o, 'lvl') && level(kid(o, 'lvl')) }; Doc.nums[at(n, 'numId')] = { abs: val(n, 'abstractNumId'), ov, used: {} }; }
  for (const [t, k] of [['footnotes', 'notes'], ['endnotes', 'ends']]) { const r = by(t); if (r) { const x = await part(r.t); Doc[k] = { rel: await rels(r.t), map: {} }; for (const f of kids(x)) if (!at(f, 'type') || at(f, 'type') === 'normal') Doc[k].map[at(f, 'id')] = f; } }
}
const level = l => ({ start: Math.round(num(val(l, 'start'), 1)), fmt: val(l, 'numFmt') || at(deep(l, 'numFmt'), 'val') || 'decimal', text: val(l, 'lvlText') || '', jc: val(l, 'lvlJc'), suff: val(l, 'suff') || 'tab', p: pPr(kid(l, 'pPr')), r: rPr(kid(l, 'rPr')), restart: val(l, 'lvlRestart'), pic: !!kid(l, 'lvlPicBulletId'), lgl: on(l, 'isLgl') });
const memo = {};
/** سلسلة نمط كاملة (basedOn) مدموجة. */
function style(id) {
  if (!id || !Doc.styles[id]) return { p: {}, r: {}, t: {}, c: {}, cond: {} }; if (memo[id]) return memo[id]; const s = Doc.styles[id]; memo[id] = { p: {}, r: {}, t: {}, c: {}, cond: {} };
  const b = style(s.base); const cond = Object.assign({}, b.cond); for (const k in s.cond) { const x = cond[k] || { p: {}, r: {}, c: {}, t: {} }, y = s.cond[k]; cond[k] = { p: mix(x.p, y.p), r: mix(x.r, y.r), c: mixT(x.c, y.c), t: mixT(x.t, y.t) }; }
  const p = mix(b.p, s.p); if (s.p.num && s.p.ind) p.numInd = true; return memo[id] = { p, r: mix(b.r, s.r), t: mixT(b.t, s.t), c: mixT(b.c, s.c), cond };
}

// ───────────── الترقيم ─────────────
const ROMAN = [[1000, 'm'], [900, 'cm'], [500, 'd'], [400, 'cd'], [100, 'c'], [90, 'xc'], [50, 'l'], [40, 'xl'], [10, 'x'], [9, 'ix'], [5, 'v'], [4, 'iv'], [1, 'i']];
const ABJAD = 'أ ب ج د هـ و ز ح ط ي ك ل م ن س ع ف ص ق ر ش ت ث خ ذ ض ظ غ'.split(' '), ALPHA = 'أ ب ت ث ج ح خ د ذ ر ز س ش ص ض ط ظ ع غ ف ق ك ل م ن هـ و ي'.split(' ');
function fmt(n, f) {
  if (!(n >= 1 && n < 32768)) return String(n); const letter = (n, s) => s[(n - 1) % s.length].repeat(Math.floor((n - 1) / s.length) + 1);
  switch (f) {
    case 'lowerLetter': return letter(n, 'abcdefghijklmnopqrstuvwxyz'); case 'upperLetter': return letter(n, 'ABCDEFGHIJKLMNOPQRSTUVWXYZ');
    case 'lowerRoman': case 'upperRoman': { let r = '', x = n; for (const [v, s] of ROMAN) while (x >= v) { r += s; x -= v; } return f === 'upperRoman' ? r.toUpperCase() : r; }
    case 'arabicAbjad': return letter(n, ABJAD); case 'arabicAlpha': return letter(n, ALPHA); case 'decimalZero': return String(n).padStart(2, '0');
    case 'ordinal': return n + (n % 100 > 10 && n % 100 < 14 ? 'th' : ['th', 'st', 'nd', 'rd'][n % 10] || 'th'); case 'none': return ''; case 'numberInDash': return `- ${n} -`; default: return String(n);
  }
}
function absOf(n) { let a = Doc.abs[n.abs]; if (a && a.link && !Object.keys(a.lv).length) { const t = Object.values(Doc.abs).find(x => x.name === a.link); if (t) a = t; } return a; }
/** علامة فقرة مرقّمة: نصها وتنسيقها، ويزيد العدّاد. */
function label(id, lvl) {
  const n = Doc.nums[id]; if (!n) return null; const a = absOf(n); if (!a) return null; const L = i => (n.ov[i] && n.ov[i].lvl) || a.lv[i]; const l = L(lvl); if (!l) return null;
  const c = a.cnt, o = n.ov[lvl]; if (o && o.start != null && !n.used[lvl]) { c[lvl] = num(o.start) - 1; } n.used[lvl] = true;
  c[lvl] = c[lvl] == null ? l.start : c[lvl] + 1; for (const k in c) if (+k > +lvl && !(L(k) && L(k).restart === '0')) delete c[k]; for (let i = 0; i < lvl; i++) if (c[i] == null && L(i)) c[i] = L(i).start;
  if (l.fmt === 'bullet') { const f = l.r.fonts && (l.r.fonts.ascii || l.r.fonts.hAnsi) || ''; const t = l.pic || !l.text ? '•' : [...l.text].map(ch => SYMBOL.test(f.toLowerCase()) || (ch.charCodeAt(0) & 0xFF00) === 0xF000 ? symbol(f, ch.charCodeAt(0)) : ch).join(''); return { l, t, bullet: true }; }
  return { l, t: l.text.replace(/%(\d)/g, (_, d) => { const q = L(d - 1); return q ? fmt(c[d - 1], l.lgl ? 'decimal' : q.fmt) : ''; }) };
}

// ───────────── الفقرات ─────────────
const pics = []; // تحميل الصور
const lost = new Set(); // صور ورسوم لا يعرضها الهاتف (EMF وWMF وTIFF، والمخططات)
let hints = 0;
const cssMemo = {};
/** قطعة نص بخط واحد. _f: الخط وحجمه، لحساب ارتفاع السطر بعد تحميل الخطوط. */
function span(text, r, name, arab, cs) {
  let size = (cs ? r.szCs || r.sz : r.sz || 20) || 20; const vert = r.vert === 'superscript' || r.vert === 'subscript'; if (vert) size *= .65;
  const s = document.createElement('span'); s.className = 't'; s.textContent = text; Fonts.used(name, arab);
  const bold = cs ? r.bCs : r.b, it = cs ? r.iCs : r.i, key = [name, arab, size, bold, it, r.color, r.hl, r.shd, r.u, r.uc, r.strike, r.dstrike, r.caps, r.smallCaps, r.vert, r.pos, r.sp, r.bg, r.bdr && css(r.bdr)].join('|');
  let c = cssMemo[key];
  if (!c) {
    c = `font-family:${Fonts.stack(name, arab)};font-size:${size * HP}px;color:${r.color || (dark(r.hl || r.shd || r.bg) ? '#fff' : '#000')}`;
    if (bold) c += ';font-weight:bold'; if (it) c += ';font-style:italic'; if (r.hl || r.shd) c += `;background:${r.hl || r.shd}`;
    const d = []; if (r.u && r.u !== 'none') d.push('underline'); if (r.strike || r.dstrike) d.push('line-through');
    if (d.length) { c += `;text-decoration-line:${d.join(' ')};text-decoration-skip-ink:none;text-underline-position:from-font`; const u = r.u || ''; c += `;text-decoration-style:${r.dstrike || /double/i.test(u) ? 'double' : /dot/i.test(u) && !/dash/i.test(u) ? 'dotted' : /dash/i.test(u) ? 'dashed' : /wav/i.test(u) ? 'wavy' : 'solid'}`; if (r.uc) c += `;text-decoration-color:${r.uc}`; c += `;text-decoration-thickness:${Math.max(4, size * HP * (/thick|heavy/i.test(u) ? .1 : .05))}px`; }
    if (r.caps) c += ';text-transform:uppercase'; if (r.smallCaps) c += ';font-variant-caps:small-caps'; if (r.sp && !arab) c += `;letter-spacing:${r.sp}px`; if (r.bdr) c += `;border:${css(r.bdr)}`;
    if (vert) c += `;vertical-align:${(r.vert === 'superscript' ? .33 : -.14) * size / .65 * HP}px`; else if (r.pos) c += `;vertical-align:${r.pos}px`;
    cssMemo[key] = c;
  }
  s.style.cssText = c; s._f = { name, arab, size: size * HP, flat: vert }; if (r.w && r.w !== 1) s._w = r.w; return s;
}
/** يقسم نص run إلى قطع بحسب الخط: العربية بخط cs، واللاتينية والأرقام بخط ascii. */
function segs(text, r) {
  const f = r.fonts || {}, la = f.ascii || f.hAnsi || 'Times New Roman', ar = f.cs || (r.rtl || r.cs ? 'Times New Roman' : la), out = [];
  if (r.rtl || r.cs) {
    const m = Fonts.get(ar, true); if (!m.swap) return [span(text, r, ar, ARAB.test(text) || !LATIN.test(text), true)];
    let p = 0; for (const q of text.matchAll(/[A-Za-z0-9\u00C0-\u024F]+(?:[\/.:,\-][A-Za-z0-9\u00C0-\u024F]+)*/g)) { if (q.index > p) out.push(span(text.slice(p, q.index), r, ar, true, true)); out.push(span(q[0], r, ar, false, true)); p = q.index + q[0].length; }
    if (p < text.length) out.push(span(text.slice(p), r, ar, true, true)); return out;
  }
  let p = 0; for (const q of text.matchAll(/[\u0590-\u08FF\uFB1D-\uFDFF\uFE70-\uFEFC]+(?:[\s\u200c-\u200f]+[\u0590-\u08FF\uFB1D-\uFDFF\uFE70-\uFEFC]+)*/g)) { if (q.index > p) out.push(span(text.slice(p, q.index), r, la, false, false)); out.push(span(q[0], r, f.cs || la, true, false)); p = q.index + q[0].length; }
  if (p < text.length) out.push(span(text.slice(p), r, la, false, false)); return out;
}
const mark = (c, o) => { const e = el('i', c); Object.assign(e, o); return e; };
/** يجمع محتوى فقرة: قائمة {n: عنصر, rtl, x: نص}. */
function runs(e, base, env, out) {
  for (const c of kids(e)) switch (c.localName) {
    case 'r': run(c, base, env, out); break;
    case 'hyperlink': {
      const id = at(c, 'id'), r = id && env.rel[id]; const mine = []; runs(c, base, env, mine); let u = r && r.ext && /^(https?:|mailto:)/i.test(r.t) ? r.t : null; if (u && at(c, 'anchor')) u += '#' + at(c, 'anchor');
      if (u) for (const m of mine) if (m.x != null) { const a = el('a'); try { a.href = u; } catch (x) { /* عنوان غير صالح */ } a.append(m.n); m.n = a; } out.push(...mine); break;
    }
    case 'fldSimple': { const f = (at(c, 'instr') || '').trim().split(/\s+/)[0].toUpperCase(); if (FLD[f]) out.push(field(f, at(c, 'instr'), rOf(kid(c, 'r'), base), env)); else runs(c, base, env, out); break; }
    case 'ins': case 'moveTo': case 'smartTag': case 'customXml': case 'sdtContent': case 'bdo': case 'dir': runs(c, base, env, out); break;
    case 'sdt': runs(kid(c, 'sdtContent'), base, env, out); break;
    case 'oMath': case 'oMathPara': { const t = [...c.getElementsByTagNameNS('*', 't')].map(x => x.textContent).join(''); const r = mix(base, { i: true }); for (const s of segs(t, r)) out.push({ n: s, rtl: false, x: t }); break; }
    case 'AlternateContent': { const p = pick(c); if (p) runs(p, base, env, out); break; }
  }
}
const pick = c => { const ok = kids(c, 'Choice').find(x => (x.getAttribute('Requires') || '').split(/\s+/).every(q => /^(wps|wpg|wpc|wp14|w14|w15|a14|pic14)$/.test(q)) && !deep(x, 'chart')); return ok || kid(c, 'Fallback') || kid(c, 'Choice'); };
const rOf = (r, base) => { const d = rPr(kid(r, 'rPr')); return mix(mix(base, d.style ? style(d.style).r : {}), d); };
const FLD = { PAGE: 1, NUMPAGES: 1, SECTIONPAGES: 1 };
function field(f, code, r, env) {
  const ar = /\\\*\s*(\w+)/.exec(code || ''); const s = segs('0', r)[0]; s.classList.add('fld'); s._fld = f; const g = ar && { roman: 'lowerRoman', arabicabjad: 'arabicAbjad', arabicalpha: 'arabicAlpha', alphabetic: 'lowerLetter' }[ar[1].toLowerCase()]; s._fmt = g ? (ar[1] === 'ROMAN' ? 'upperRoman' : g) : null; return { n: s, rtl: !!r.rtl, x: '0' };
}
function run(e, base, env, out) {
  const r = rOf(e, base); if (env.bg && !r.bg) r.bg = env.bg; const hid = () => env.fld.some(f => f.code || f.hide); const push = (n, x) => out.push({ n, rtl: !!r.rtl, x: x == null ? null : x });
  for (const c of kids(e)) {
    const n = c.localName;
    if (n === 'fldChar') {
      const t = at(c, 'fldCharType');
      if (t === 'begin') { const f = { code: true, s: '', r }; env.fld.push(f); const cb = deep(c, 'checkBox'); if (cb && !hid2(env)) { const ck = kid(cb, 'checked') ? on(cb, 'checked') : on(cb, 'default'); push(span(ck ? '☒' : '☐', r, 'Symbol', false, r.rtl), ck ? '☒' : '☐'); } }
      else { const f = env.fld[env.fld.length - 1]; if (f && f.code) { f.code = false; const k = f.s.trim().split(/\s+/)[0].toUpperCase(); if (FLD[k]) { f.hide = true; if (!hid2(env)) out.push(field(k, f.s, f.r, env)); } } if (t === 'end') env.fld.pop(); }
      continue;
    }
    if (n === 'instrText') { const f = env.fld[env.fld.length - 1]; if (f) f.s += c.textContent; continue; }
    if (n === 'lastRenderedPageBreak') { if (hints && !env.hf) push(mark('brk', { _t: 'hint' })); continue; }
    if (hid() || (r.vanish && n !== 'br')) continue;
    switch (n) {
      case 't': case 'noBreakHyphen': case 'softHyphen': {
        const t = n === 't' ? c.textContent.replace(/[\r\n\t]+/g, ' ') : n === 'softHyphen' ? '\u00AD' : '\u2011'; if (!t) break;
        const fn = (r.fonts && r.fonts.ascii || '').toLowerCase();
        if (SYMBOL.test(fn) && !ARAB.test(t)) { const u = [...t].map(ch => symbol(fn, ch.charCodeAt(0))).join(''); push(span(u, r, 'Symbol', false, r.rtl), u); break; }
        for (const s of segs(t, r)) push(s, s.textContent); break;
      }
      case 'sym': { const u = symbol(at(c, 'font'), parseInt(at(c, 'char') || '20', 16)); push(span(u, r, 'Symbol', false, r.rtl), u); break; }
      case 'tab': push(mark('tab', { _r: r }), '\t'); break;
      case 'ptab': push(mark('tab', { _r: r, _pt: at(c, 'alignment') }), '\t'); break;
      case 'cr': push(el('br')); break;
      case 'br': { const t = at(c, 'type'); push(t === 'page' || t === 'column' ? (env.cell ? el('br') : mark('brk', { _t: t })) : el('br')); break; }
      case 'pgNum': out.push(field('PAGE', '', r, env)); break;
      case 'drawing': { for (const d of kids(c)) { const x = drawing(d, env); if (x) push(x); } break; }
      case 'pict': case 'object': { for (const x of vml(c, env)) push(x); break; }
      case 'AlternateContent': { const p = pick(c); if (p) for (const d of kids(p)) { if (d.localName === 'drawing') for (const q of kids(d)) { const x = drawing(q, env); if (x) push(x); } else if (d.localName === 'pict') for (const x of vml(d, env)) push(x); } break; }
      case 'footnoteReference': case 'endnoteReference': {
        const k = n === 'footnoteReference' ? 'notes' : 'ends', id = at(c, 'id'); if (!Doc[k].map || !Doc[k].map[id]) break; Doc[k].n = (Doc[k].n || 0) + 1; const t = k === 'ends' ? fmt(Doc[k].n, 'lowerRoman') : String(Doc[k].n);
        const s = span(t, mix({ vert: 'superscript' }, r), (r.fonts || {}).ascii || 'Times New Roman', false, false); s.classList.add('fn'); s._note = { k, id, t }; if (k === 'ends') (Doc.endList = Doc.endList || []).push(s._note); push(s, t); break;
      }
      case 'footnoteRef': case 'endnoteRef': if (env.note) push(span(env.note, mix({ vert: 'superscript' }, r), (r.fonts || {}).ascii || 'Times New Roman', false, false), env.note); break;
    }
  }
}
const hid2 = env => env.fld.slice(0, -1).some(f => f.code || f.hide);

const JC = { left: 'start', start: 'start', right: 'end', end: 'end', center: 'center', both: 'justify', distribute: 'justify', thaiDistribute: 'justify', lowKashida: 'justify', mediumKashida: 'justify', highKashida: 'justify' };
function para(e, env) {
  const d = pPr(kid(e, 'pPr')), sid = d.style && Doc.styles[d.style] ? d.style : Doc.paragraphDef, st = style(sid); let p = mix(mix(Doc.pDef, env.tp || {}), st.p);
  const base = mix(mix(Doc.rDef, env.tr || {}), st.r), nm = Object.assign({}, p.num, d.num); let lab = null;
  if (nm.id && nm.id !== '0') {
    let lv = nm.lvl; const n = Doc.nums[nm.id], a = n && absOf(n); if (lv == null && a) lv = Object.keys(a.lv).find(k => a.lv[k].p.style === sid) || '0'; lab = label(nm.id, lv || '0');
    if (lab) p = d.num && d.num.id || !p.numInd ? mix(p, { ind: lab.l.p.ind, tabs: lab.l.p.tabs }) : mix(p, { tabs: lab.l.p.tabs });
    if (!p.ind) delete p.ind; if (!p.tabs) delete p.tabs; if (lab && p.numInd && !(d.num && d.num.id)) p.ind = Object.assign({}, lab.l.p.ind, st.p.ind);
  }
  p = mix(p, d); const mk = mix(mix(base, d.mark && d.mark.style ? style(d.mark.style).r : {}), d.mark || {});
  if (p.shd !== undefined && p.shd) env = Object.assign({}, env, { bg: p.shd });
  const items = []; if (env.bg) base.bg = env.bg;
  if (lab) {
    const r = mix(mk, lab.l.r); if (lab.l.r.u === undefined) delete r.u; r.rtl = p.bidi && !lab.bullet ? true : undefined; if (r.rtl) { r.szCs = r.szCs || r.sz; } delete r.vanish;
    if (lab.t) { const w = el('span', 'lab', { unicodeBidi: 'isolate', direction: p.bidi ? 'rtl' : 'ltr' }); if (lab.bullet) w.append(span(lab.t, r, 'Symbol', false, p.bidi)); else w.append(...segs(lab.t, r)); w._jc = lab.l.jc; items.push({ n: w, x: null }); }
    if (lab.l.suff === 'tab') items.push({ n: mark('tab', { _r: r }), x: null }); else if (lab.l.suff === 'space') items.push({ n: span('\u00A0', r, 'Symbol', false, p.bidi), x: null });
  }
  runs(e, base, env, items);
  const w = el('div', 'p'), q = el('div', 'q'); w.append(q); w._ = { p, sid, mk, k: 'p' };
  // اتجاه كل مجموعة runs متتالية كما يراه Word: علامة rtl على run هي التي تحكم الأقواس والعلامات فيه
  for (let i = 0; i < items.length;) {
    let j = i; if (items[i].x == null) { q.append(items[i].n); i++; continue; } while (j < items.length && items[j].x != null && items[j].rtl === items[i].rtl) j++;
    const g = items.slice(i, j), t = g.map(x => x.x).join(''), ar = ARAB.test(t); const flip = p.bidi ? !items[i].rtl && !ar && /[A-Za-z0-9]/.test(t) : items[i].rtl && ar;
    // معزولة: الكلمة المضغوطة العرض عنصر محايد، ولو جاءت بين رقمين غير معزولين تبادل الرقمان مكانيهما
    if (flip && !g.some(x => x.x === '\t')) { const s = el('span', '', { direction: p.bidi ? 'ltr' : 'rtl', unicodeBidi: 'isolate' }); s.append(...g.map(x => x.n)); q.append(s); } else q.append(...g.map(x => x.n)); i = j;
  }
  const c = w.style, ind = p.ind || {}; c.direction = p.bidi ? 'rtl' : 'ltr'; let l = ind.l || 0, r = ind.r || 0;
  const B = p.bdr; if (B && Object.values(B).some(Boolean)) {
    const side = { left: p.bidi ? 'Right' : 'Left', right: p.bidi ? 'Left' : 'Right' };
    for (const k of ['top', 'bottom']) if (B[k]) { c[k === 'top' ? 'borderTop' : 'borderBottom'] = css(B[k]); c[k === 'top' ? 'paddingTop' : 'paddingBottom'] = px(B[k].sp); }
    // left وright فعليان هنا، والمسافة خارج عرض النص
    for (const [k, s] of [['left', 'Left'], ['right', 'Right']]) if (B[k]) { c['border' + s] = css(B[k]); c['padding' + s] = px(B[k].sp); if ((k === 'left') === !p.bidi) l -= B[k].sp + B[k].w; else r -= B[k].sp + B[k].w; }
  }
  if (p.shd) c.background = p.shd;
  c.marginInlineStart = px(l); c.marginInlineEnd = px(r); w._.l = ind.l || 0; w._.r = ind.r || 0; if (ind.f) q.style.textIndent = px(ind.f);
  c.textAlign = JC[p.jc] || 'start'; if (p.jc === 'distribute' || p.jc === 'thaiDistribute') c.textAlignLast = 'justify';
  return w;
}
/** ارتفاع الأسطر ومكان النص داخلها، كما يحسبهما Word. ينادى بعد تحميل الخطوط. */
function dress(w) {
  if (w._.done) return; w._.done = true; const sp = w._.p.sp || {}, rule = sp.line == null ? 'auto' : sp.rule, L = sp.line == null ? 1 : sp.line, q = w.firstElementChild; let big = null;
  for (const s of q.querySelectorAll('.t')) {
    const f = s._f, m = Fonts.get(f.name, f.arab).m, n = (m[0] + m[1] + m[2]) * f.size; if (f.flat) { s.style.lineHeight = 0; s._lh = 0; continue; }
    const h = rule === 'auto' ? n * L : rule === 'exact' ? 0 : Math.max(n, L); s._lh = rule === 'exact' ? L : h; s.style.lineHeight = h ? `calc(${h.toFixed(2)}px*var(--k))` : 0; if (!big || n > big.n) big = { n, m, s: f.size, css: s.style.fontFamily };
  }
  const mk = w._.mk, cs = mk.rtl || mk.cs, size = ((cs ? mk.szCs || mk.sz : mk.sz) || 20) * HP, name = (mk.fonts || {})[cs ? 'cs' : 'ascii'] || 'Times New Roman';
  const mm = Fonts.get(name, !!cs).m, mn = (mm[0] + mm[1] + mm[2]) * size; w._.unit = rule === 'auto' ? mn * L : rule === 'exact' ? L : Math.max(mn, L);
  if (bare(w)) { q.style.height = `calc(${w._.unit.toFixed(2)}px*var(--k))`; q.style.lineHeight = 0; return; }
  // سطر ليس فيه إلا صورة: تحتها نزول علامة الفقرة
  if (rule !== 'exact' && !q.textContent.trim()) for (const o of q.querySelectorAll('.obj')) o.style.marginBottom = px((mm[1] * size).toFixed(1));
  if (rule === 'exact') { q.style.lineHeight = `calc(${L}px*var(--k))`; if (big) { q.style.fontFamily = big.css; q.style.fontSize = px(big.s); } w._.exact = L; }
  if (!big) return; const [A, D, G] = big.m, s = big.s, H = rule === 'auto' ? big.n * L : rule === 'exact' ? L : Math.max(big.n, L), now = (H - (A + D) * s) / 2 + A * s;
  const want = rule === 'exact' ? .8 * L : rule === 'auto' ? (L >= 1 ? (G + A) * s : H - D * s) : H - big.n + (G + A) * s; const t = want - now; if (Math.abs(t) > .5) q.style.top = px(t.toFixed(2)); w._.top = t; if (rule === 'auto' && L > 1) w._.slack = big.n * (L - 1); // فراغ التباعد المضاعف تحت آخر سطر لا يمنعه من البقاء في الصفحة
}
const bare = w => !w.firstElementChild.textContent && !w.firstElementChild.querySelector('.obj,.tab,br');
/** المسافات الجدولية: كل tab يأخذ عرضه بعد قياس مكانه الفعلي. */
function tabs(w) {
  const ts = w.querySelectorAll('.tab'); if (!ts.length) return; const p = w._.p, rtl = !!p.bidi, q = w.firstElementChild, al = w.style.textAlign; w.style.textAlign = 'start';
  const b = box(q), l = w._.l, R = w._.r, zero = rtl ? b.right + l : b.left - l, wide = b.width + l + R, f = (p.ind || {}).f || 0; const first = w._.cont ? 0 : f;
  const stops = (p.tabs || []).filter(t => t.v !== 'clear' && t.v !== 'bar').sort((a, c) => a.p - c.p), d = Doc.set.tab;
  ts.forEach((t, i) => {
    t.style.width = '0'; const r = box(t), x = rtl ? zero - r.right : r.left - zero; let s = null;
    if (t._pt) s = { p: t._pt === 'center' ? wide / 2 : t._pt === 'right' ? wide : 0, v: t._pt };
    else { s = stops.find(k => k.p > x + 1); if (first < 0 && x < l - 1 && (!s || s.p > l)) s = { p: l, v: 'left' }; if (!s) s = { p: (Math.floor((x + 1) / d) + 1) * d, v: 'left' }; }
    let g = s.p - x; const v = s.v;
    if (v === 'right' || v === 'end' || v === 'center' || v === 'decimal' || v === 'num' && false) {
      const rg = document.createRange(); rg.setStartAfter(t); const nx = ts[i + 1]; const br = [...q.querySelectorAll('br')].find(z => t.compareDocumentPosition(z) & 4); const end = nx && (!br || nx.compareDocumentPosition(br) & 4) ? nx : br; if (end) rg.setEndBefore(end); else rg.setEndAfter(q.lastChild);
      let cw = 0; const rs = [...rg.getClientRects()].filter(z => z.width > 0); if (rs.length) { const y = rs[0].top + rs[0].height; const ln = rs.filter(z => z.top < y); cw = Math.max(...ln.map(z => z.right)) - Math.min(...ln.map(z => z.left)); }
      g -= v === 'center' ? cw / 2 : cw; if (!t._pt && s.p > wide + 1 && v !== 'center') g = Math.min(g, wide - x - cw);
    }
    t.style.width = px(Math.max(0, g - .1)); if (s.l && s.l !== 'none') leader(t, s.l);
  });
  w.style.textAlign = al === 'justify' ? 'start' : al;
}
/** نقاط أو خط يملأ المسافة الجدولية، بحروف حقيقية كما يفعل Word. */
function leader(t, k) {
  t.textContent = ''; const r = t._r, w = box(t).width; if (w < 8) return; if (k === 'underscore' || k === 'heavy') { t.style.borderBottom = `${k === 'heavy' ? 10 : 5}px solid currentColor`; return; }
  const s = span({ hyphen: '-', middleDot: '·' }[k] || '.', r, (r.fonts || {}).ascii || 'Times New Roman', false, r.rtl); s._lh = 0; s.style.lineHeight = 0; const h = el('span', 'ld'); h.append(s); t.append(h); const one = box(s).width; s.textContent = s.textContent.repeat(Math.max(0, Math.floor(w / one - .2)));
}
/**
 * Word 2013 وما بعده: في الفقرات المضبوطة من الطرفين تُضغط مسافات السطر حتى الربع إن كان ذلك يُدخل كلمة أخرى فيه.
 * المتصفح لا يفعل ذلك، فتُحسب الأسطر هنا كلمةً كلمة، ويُضيَّق ما يلزم من المسافات.
 */
function justify(w) {
  if (Doc.set.mode < 15 || w.style.textAlign !== 'justify' || w._.fit || w.querySelector('.tab,.obj,br')) return; const q = w.firstElementChild, W = box(q).width; if (box(q).height < 2 || q.getClientRects().length > 1) return; w._.fit = true;
  // بجانب صورة يلتف حولها النص: عرض كل سطر يُقاس من ترتيب المتصفح
  let wide1 = null; if (w.parentElement.querySelector(':scope>.fl')) { const g = document.createRange(); g.selectNodeContents(q); wide1 = []; let y = -1e9, L = 0, R = 0; for (const r of g.getClientRects()) { const c = (r.top + r.bottom) / 2; if (c > y) { if (y > -1e9) wide1.push(R - L); L = r.left; R = r.right; y = r.bottom; } else { L = Math.min(L, r.left); R = Math.max(R, r.right); } } }
  let li = 0; const room1 = () => wide1 ? wide1[li] || W : W;
  const toks = [], tw = document.createTreeWalker(q, NodeFilter.SHOW_TEXT); let cur = null; q.style.whiteSpace = 'pre'; const g = document.createRange(), wide = (n, a, b) => { g.setStart(n, a); g.setEnd(n, b); let x = 0; for (const r of g.getClientRects()) x += r.width; return x; };
  for (let n; (n = tw.nextNode());) { if (!n.parentElement.closest('.t') || n.parentElement.closest('.anc')) continue; for (const m of n.data.matchAll(/[ ]+|[^ ]+/g)) { const sp = m[0][0] === ' ', x = wide(n, m.index, m.index + m[0].length); if (cur && cur.sp === sp) { cur.w += x; cur.c += m[0].length; cur.at.push([n, m.index, m[0].length]); } else { cur = { sp, w: x, c: m[0].length, at: [[n, m.index, m[0].length]] }; toks.push(cur); } } }
  q.style.whiteSpace = ''; const tight = []; let x = num(q.style.textIndent), gaps = [], pend = null, full = false;
  for (const t of toks) {
    if (t.sp) { pend = full ? null : t; continue; } if (full) { full = false; li++; x = t.w; continue; } const extra = (pend ? pend.w : 0) + t.w; if (x + extra <= room1() || !gaps.length && !pend) { x += extra; if (pend) gaps.push(pend); pend = null; continue; }
    const all = pend ? gaps.concat(pend) : gaps, room = all.reduce((a, k) => a + k.w, 0), need = x + extra - room1(); if (pend && need <= room * .25) { tight.push([all, need]); x = 0; gaps = []; pend = null; full = true; continue; }
    li++; x = t.w; gaps = []; pend = null;
  }
  // السطر المضغوط ينتهي بالكلمة التي أُدخلت، وما بعدها يبدأ سطرًا جديدًا
  const cuts = []; for (const [all, need] of tight) { const c = all.reduce((a, k) => a + k.c, 0), d = -(need + 1) / c; for (const k of all) for (const [n, i, l] of k.at) cuts.push([n, i, l, d]); }
  for (const [n, i, l, d] of cuts.reverse()) { const m = n.splitText(i); m.splitText(l); const s = el('span', 'ws', { wordSpacing: px(d.toFixed(2)) }); m.replaceWith(s); s.append(m); }
}
/** يعيد حساب أسطر فقرة تغيّر عرضها بعد ظهور عنصر عائم. */
function refit(w) { for (const s of [...w.querySelectorAll('.ws')]) s.replaceWith(...s.childNodes); w._.fit = false; justify(w); }
/** ضغط أو تمديد عرض الحروف (w:w) كلمةً كلمة. */
function scaleW(root) {
  for (const s of root.querySelectorAll('.t')) if (s._w) {
    const k = s._w; delete s._w; const ws = s.textContent.split(/(\s+)/).filter(Boolean); s.textContent = '';
    for (const x of ws) { const a = el('span'), b = el('span'); b.textContent = x; if (/^\s+$/.test(x)) { a.append(b); s.append(a); const w = box(b).width / x.length; b.style.letterSpacing = px(w * (k - 1)); continue; } a.style.display = b.style.display = 'inline-block'; b.style.whiteSpace = 'pre'; a.append(b); s.append(a); const w = box(b).width; a.style.width = px(w * k); b.style.transformOrigin = getComputedStyle(s).direction === 'rtl' || ARAB.test(x) && a.closest('.p').style.direction === 'rtl' ? 'right' : 'left'; b.style.transform = `scaleX(${k})`; }
  }
}
/** يجهّز كل فقرات عنصر بعد وضعه في الصفحة. */
function settle(root) { const ps = root.classList.contains('p') ? [root] : [...root.querySelectorAll('.p')]; for (const p of ps) dress(p); if (ps.some(p => [...p.querySelectorAll('.t')].some(s => s._w))) scaleW(root); for (const p of ps) { tabs(p); justify(p); for (const a of p.querySelectorAll('.lab')) if (/right|end|center/.test(a._jc || '') && !a._ok) { a._ok = 1; const w = box(a).width; a.style.marginInlineStart = px(-w / (a._jc === 'center' ? 2 : 1)); tabs(p); } } }

// ───────────── التباعد بين الفقرات ─────────────
const AUTO = 14 * K;
const bef = b => { if (b._.k !== 'p' || b._.cont) return 0; const s = b._.p.sp || {}; return s.ba ? AUTO : s.b || 0; }, aft = b => { if (b._.k !== 'p' || b._.open) return 0; const s = b._.p.sp || {}; return s.aa ? AUTO : s.a || 0; };
const same = (a, b) => a && b && a._.k === 'p' && b._.k === 'p' && a._.sid === b._.sid;
function gap(a, b) {
  let x = a ? aft(a) : 0, y = bef(b); if (same(a, b)) { if (a._.p.contextualSpacing) x = 0; if (b._.p.contextualSpacing) y = 0; if (a._.p.num && b._.p.num) { if ((a._.p.sp || {}).aa) x = 0; if ((b._.p.sp || {}).ba) y = 0; } } return Doc.set.add ? x + y : Math.max(x, y);
}
const mt = (b, v) => { b.style.marginTop = v ? `calc(${v.toFixed(1)}px*var(--k))` : 0; };
const bkey = b => b._ && b._.k === 'p' && b._.p.bdr ? JSON.stringify([b._.p.bdr, b._.l, b._.r]) : null;
/** حدود الفقرات المتتالية المتطابقة تُدمج في إطار واحد. */
function joinBorders(list) {
  for (let i = 1; i < list.length; i++) { const a = list[i - 1], b = list[i], k = bkey(a); if (k && k === bkey(b)) { a.style.borderBottom = a.style.paddingBottom = b.style.borderTop = b.style.paddingTop = ''; if (a._.p.bdr.between) { a.style.borderBottom = css(a._.p.bdr.between); } b._.glue = true; } }
}
/** يضع كتلًا متتالية في وعاء (خلية، مربع نص، رأس صفحة). */
function stack(into, list) {
  let prev = null; for (const b of list) { const g = gap(prev, b); if (b._.glue) { mt(b, 0); b.style.paddingTop = px(g); } else mt(b, g); into.append(b); prev = b; }
  if (prev && aft(prev) && !into._tight) into.style.paddingBottom = `calc(${aft(prev).toFixed(1)}px*var(--k))`; return into;
}
/** كل كتل عنصر (فقرات وجداول)، مع فتح الأغلفة. */
function blocks(e) { const o = []; for (const c of kids(e)) { const n = c.localName; if (n === 'p' || n === 'tbl') o.push(c); else if (n === 'sdt') o.push(...blocks(kid(c, 'sdtContent'))); else if (['customXml', 'ins', 'moveTo', 'smartTag', 'sdtContent'].includes(n)) o.push(...blocks(c)); else if (n === 'AlternateContent') o.push(...blocks(pick(c))); } return o; }
const build = (e, env) => { const l = blocks(e).map(b => b.localName === 'p' ? para(b, env) : table(b, env)); joinBorders(l); return l; };

// ───────────── الجداول ─────────────
function look(e) { const h = parseInt(at(e, 'val') || '04A0', 16), g = (n, b) => { const v = at(e, n); return v == null ? !!(h & b) : v === '1' || v === 'true'; }; return { fr: g('firstRow', 0x20), lr: g('lastRow', 0x40), fc: g('firstColumn', 0x80), lc: g('lastColumn', 0x100), nh: g('noHBand', 0x200), nv: g('noVBand', 0x400) }; }
function rowsOf(e, n) { const o = []; for (const c of kids(e)) if (c.localName === n) o.push(c); else if (c.localName === 'sdt') o.push(...rowsOf(kid(c, 'sdtContent'), n)); else if (['customXml', 'ins', 'sdtContent'].includes(c.localName)) o.push(...rowsOf(c, n)); return o; }
function table(e, env) {
  const d = tblPr(kid(e, 'tblPr')), st = style(d.style || Doc.tableDef), T = mixT(mixT(style(Doc.tableDef).t, st.t), d), mar = Object.assign({ left: 0, right: 0, top: 0, bottom: 0 }, T.mar), lk = look(T.look), band = T.band || 1;
  let grid = kids(kid(e, 'tblGrid'), 'gridCol').map(g => Math.max(0, len(at(g, 'w')) || 0));
  const rows = rowsOf(e, 'tr').filter(r => !kid(kid(r, 'trPr'), 'del')).map(r => { const p = kid(r, 'trPr'), h = kid(p, 'trHeight'); let col = count(val(p, 'gridBefore')); const o = { before: col, after: count(val(p, 'gridAfter')), h: h ? Math.max(0, len(at(h, 'val')) || 0) : 0, exact: h && at(h, 'hRule') === 'exact', keep: on(p, 'cantSplit'), head: on(p, 'tblHeader') }; o.cells = rowsOf(r, 'tc').map(c => { const x = { e: c, d: tcPr(kid(c, 'tcPr')), col }; col += x.d.span || 1; return x; }); o.end = col; return o; });
  const n = Math.max(grid.length, ...rows.map(r => r.end + r.after), 1); while (grid.length < n) grid.push(0);
  // عرض الأعمدة: شبكة الجدول، فإن خالفتها عروض الخلايا المكتوبة فالخلايا أصدق
  const full = rows.find(r => r.cells.length === n && r.cells.every(c => c.d.w > 0)); if (full) { const s = full.cells.map(c => c.d.w), a = s.reduce((x, y) => x + y, 0), g = grid.reduce((x, y) => x + y, 0); if (!g || grid.some(v => !v) || s.some((v, i) => Math.abs(v - grid[i]) > .05 * a)) grid = s; }
  let sum = grid.reduce((x, y) => x + y, 0); const avail = env.w || 0; const want = T.w && (T.w.pct ? T.w.pct * avail : T.w.px); if (!sum) { sum = want || avail; grid = grid.map(() => sum / n); } else if (want && (T.w.pct || T.fixed) && Math.abs(want - sum) > .01 * sum && avail) { grid = grid.map(v => v * want / sum); sum = want; }
  if (grid.some(v => !v)) { const z = grid.filter(v => !v).length, left = Math.max((want || avail) - sum, 40 * z); grid = grid.map(v => v || left / z); sum = grid.reduce((x, y) => x + y, 0); }
  const w = el('div', 'w'), tb = el('table'), cg = el('colgroup'), body = el('tbody'); w._ = { k: 't', n: 0 }; w.append(tb); tb.append(cg, body); for (const g of grid) cg.append(el('col', '', { width: px(g) })); tb.style.width = px(sum); if (T.shd) tb.style.background = T.shd;
  w.style.direction = T.bidi ? 'rtl' : 'ltr'; if (T.gap) { tb.style.borderCollapse = 'separate'; tb.style.borderSpacing = px(T.gap * 2); }
  const jc = T.jc === 'center' ? 'center' : /^(right|end)$/.test(T.jc || '') ? 'end' : 'start'; tb.style.marginInlineStart = jc === 'start' ? px((T.ind || 0) - (Doc.set.mode < 15 ? mar.left : 0)) : 'auto'; tb.style.marginInlineEnd = jc === 'center' ? 'auto' : jc === 'end' ? px(Doc.set.mode < 15 ? -mar.right : 0) : '0';
  if (jc === 'center' && sum > avail && avail) tb.style.marginInlineStart = px((avail - sum) / 2);
  const B = T.bdr || {}, N = rows.length;
  rows.forEach((r, i) => {
    const tr = el('tr'); tr._ = { keep: r.keep, head: r.head }; if (r.h) tr.style.height = r.exact ? px(r.h) : `calc(${r.h}px*var(--k))`;
    const pad = (k, at0) => { if (!k) return; const x = el('td'); x.colSpan = k; x._col = at0; tr.append(x); }; pad(r.before, 0);
    for (const c of r.cells) {
      if (c.d.vm === 'continue') { const up = rows.slice(0, i).some(q => q.cells.some(z => z.col === c.col && z.d.vm === 'restart')); if (up) continue; }
      let rs = 1; if (c.d.vm === 'restart') while (i + rs < N && rows[i + rs].cells.some(z => z.col === c.col && z.d.vm === 'continue')) rs++;
      const sp = c.d.span || 1, last = c.col + sp >= n, bh = Math.floor((i - (lk.fr ? 1 : 0)) / band), bv = Math.floor((c.col - (lk.fc ? 1 : 0)) / 1), fr = lk.fr && i === 0, lr = lk.lr && i + rs === N, fc = lk.fc && c.col === 0, lc = lk.lc && last;
      const cs = ['wholeTable']; if (!lk.nv && !fc && !lc) cs.push(bv % 2 ? 'band2Vert' : 'band1Vert'); if (!lk.nh && !fr && !lr) cs.push(bh % 2 ? 'band2Horz' : 'band1Horz'); if (fc) cs.push('firstCol'); if (lc) cs.push('lastCol'); if (fr) cs.push('firstRow'); if (lr) cs.push('lastRow');
      if (fr && fc) cs.push('nwCell'); if (fr && lc) cs.push('neCell'); if (lr && fc) cs.push('swCell'); if (lr && lc) cs.push('seCell');
      let P = st.p, R = st.r, C = st.c; const bd = {}; const top = i === 0, bot = i + rs === N, lf = c.col === 0;
      const lay = (b, t, bo, l, ri) => { if (!b) return; const s = (k, v) => { if (v !== undefined) bd[k] = v; }; s('top', t ? b.top : b.insideH); s('bottom', bo ? b.bottom : b.insideH); s('left', l ? b.left : b.insideV); s('right', ri ? b.right : b.insideV); };
      lay(B, top, bot, lf, last);
      for (const k of cs) { const x = st.cond[k]; if (!x) continue; P = mix(P, x.p); R = mix(R, x.r); C = mixT(C, x.c); const row = /Row|Horz/.test(k), col = /Col|Vert/.test(k), one = /Cell/.test(k); const q = Object.assign({}, x.t.bdr, x.c.bdr); lay(q, row || one ? true : top, row || one ? true : bot, col || one ? true : lf, col || one ? true : last); }
      const D = mixT(C, c.d); if (c.d.bdr) for (const k of ['top', 'bottom', 'left', 'right']) if (c.d.bdr[k] !== undefined) bd[k] = c.d.bdr[k];
      const td = el('td'); td._col = c.col; if (sp > 1) td.colSpan = sp; if (rs > 1) td.rowSpan = rs; const s = td.style, S = T.bidi ? 'Right' : 'Left', E = T.bidi ? 'Left' : 'Right';
      if (bd.top) s.borderTop = css(bd.top); if (bd.bottom) s.borderBottom = css(bd.bottom); if (bd.left) s['border' + S] = css(bd.left); if (bd.right) s['border' + E] = css(bd.right);
      const m = Object.assign({}, mar, D.mar); s.paddingTop = px(m.top); s.paddingBottom = px(m.bottom); s['padding' + S] = px(m.left); s['padding' + E] = px(m.right); if (D.shd) s.background = D.shd; s.verticalAlign = D.va === 'center' ? 'middle' : D.va === 'bottom' ? 'bottom' : 'top';
      const cw = grid.slice(c.col, c.col + sp).reduce((x, y) => x + y, 0) - m.left - m.right, f = el('div', 'f'); const list = build(c.e, Object.assign({}, env, { tp: P, tr: R, cell: true, bg: D.shd || env.bg, w: cw })); stack(f, list);
      if (/tbRl|btLr|tbLrV/.test(D.dir || '')) { f.style.writingMode = 'vertical-rl'; if (D.dir === 'btLr') f.style.transform = 'rotate(180deg)'; f.style.margin = '0 auto'; if (r.h) f.style.maxHeight = px(r.h); f._v = true; }
      if (r.exact) { const x = el('div', '', { height: px(Math.max(0, r.h - m.top - m.bottom)), overflow: 'hidden', display: 'flex', flexDirection: 'column', justifyContent: D.va === 'center' ? 'center' : D.va === 'bottom' ? 'flex-end' : 'flex-start' }); f.style.flexShrink = 0; x.append(f); td.append(x); tr._.fix = true; } else td.append(f);
      tr.append(td);
    }
    pad(r.after, r.end); if (!tr.children.length) pad(n, 0); body.append(tr);
  });
  let h = 0; while (h < N && rows[h].head) h++; w._.heads = h < N ? h : 0; w._.float = T.float; w._.sum = sum;
  // صف فيه علامة آخر صفحة عرضها Word: فاصل محتمل قبل الصف
  for (const t of body.children) { const m = t.querySelectorAll('.brk'); if (m.length) { t._.hint = [...m].some(x => x._t === 'hint'); m.forEach(x => x.remove()); } }
  return w;
}
/** نسخة عميقة تحفظ خصائصنا على العناصر. */
function copy(n) { const c = n.cloneNode(true); const a = n.querySelectorAll('*'), b = c.querySelectorAll('*'); const put = (x, y) => { if (x._) y._ = Object.assign({}, x._); for (const k of ['_f', '_lh', '_col', '_r', '_pt', '_fld', '_fmt', '_jc', '_ok', '_h', '_obj', '_note']) if (x[k] !== undefined) y[k] = x[k]; }; put(n, c); a.forEach((x, i) => put(x, b[i])); return c; }
/** يقسم جدولًا قبل الصف i. */
function cutTable(w, i, part) {
  const tb = w.querySelector('table'), body = tb.tBodies[0], w2 = w.cloneNode(false), t2 = tb.cloneNode(false), b2 = body.cloneNode(false); w2._ = Object.assign({}, w._, { cont: true, tries: 0 }); w2.append(t2); t2.append(tb.querySelector('colgroup').cloneNode(true), b2); mt(w2, 0);
  const rs = [...body.rows], mv = rs.slice(i); let head = null;
  for (let r = 0; r < i; r++) for (const td of [...rs[r].cells]) if (td.rowSpan > 1 && r + td.rowSpan > i) { // خلية مدموجة تعبر الفاصل: تكملتها فارغة
    const c = td.cloneNode(false); c._col = td._col; c.rowSpan = r + td.rowSpan - i; td.rowSpan = i - r; if (mv[0]) { const nx = [...mv[0].cells].find(x => x._col > c._col); mv[0].insertBefore(c, nx || null); }
  }
  if (part) b2.append(part); b2.append(...mv); const hs = w._.heads; if (hs && !w._.cont) head = rs.slice(0, hs); else if (hs) head = rs.slice(0, hs); if (head && i >= hs) b2.prepend(...head.map(copy)); else w2._.heads = 0; return w2;
}

// ───────────── الرسوم والصور ─────────────
const img = (id, env) => { const r = env.rel[id]; if (!r || r.ext) return null; const i = new Image(); i.src = 'docx/' + encodeURIComponent(r.t); pics.push(i.decode().catch(() => { lost.add(r.t); i.style.visibility = 'hidden'; })); return i; };
const clr = (e, env) => { const c = e && e.firstElementChild; if (!c) return null; let h = null; if (c.localName === 'srgbClr') h = '#' + c.getAttribute('val'); else if (c.localName === 'sysClr') h = '#' + (c.getAttribute('lastClr') || '000000'); else if (c.localName === 'prstClr') h = c.getAttribute('val'); else if (c.localName === 'schemeClr') { const v = c.getAttribute('val'); h = Doc.theme['c_' + ({ tx1: 'dk1', bg1: 'lt1', tx2: 'dk2', bg2: 'lt2', phClr: 'accent1' }[v] || v)] || '#000000'; }
  if (!/^#[0-9a-fA-F]{6}$/.test(h || '')) return h; let v = rgb(h); const g = n => { const x = kid(c, n); return x ? num(x.getAttribute('val')) / 1e5 : null; }; const lm = g('lumMod'), lo = g('lumOff'), sh = g('shade'), ti = g('tint'), al = g('alpha');
  if (lm != null || lo != null) { const mx = Math.max(...v) / 255, mn = Math.min(...v) / 255; let L = (mx + mn) / 2, s = mx === mn ? 0 : (mx - mn) / (1 - Math.abs(2 * L - 1)), hh = 0; const [r, gg, b] = v.map(x => x / 255); if (mx !== mn) hh = mx === r ? ((gg - b) / (mx - mn) + 6) % 6 : mx === gg ? (b - r) / (mx - mn) + 2 : (r - gg) / (mx - mn) + 4; L = Math.min(1, L * (lm == null ? 1 : lm) + (lo || 0)); const q = (1 - Math.abs(2 * L - 1)) * s, x = q * (1 - Math.abs(hh % 2 - 1)), m = L - q / 2; v = [[q, x, 0], [x, q, 0], [0, q, x], [0, x, q], [x, 0, q], [q, 0, x]][Math.floor(hh) % 6].map(z => (z + m) * 255); }
  if (sh != null) v = v.map(x => x * sh); if (ti != null) v = v.map(x => 255 - (255 - x) * ti); return `rgba(${v.map(Math.round).join(',')},${al == null ? 1 : al})`; };
const fill = (e, env, dflt) => { if (kid(e, 'noFill')) return 'none'; const s = kid(e, 'solidFill'); if (s) return clr(s, env) || 'none'; const g = kid(e, 'gradFill'); if (g) { const l = kids(kid(g, 'gsLst'), 'gs'); return l.length ? clr(l[0], env) : 'none'; } return dflt; };
/** شكل هندسي جاهز: مسار SVG في مستطيل w×h. */
function geom(t, w, h, av) {
  const a = (n, d) => av[n] == null ? d : av[n] / 1e5, m = Math.min(w, h), P = (...p) => 'M' + p.map(q => q.join(' ')).join('L') + 'Z';
  switch (t) {
    case 'line': case 'straightConnector1': return `M0 0L${w} ${h}`; case 'ellipse': case 'flowChartConnector': return `M0 ${h / 2}A${w / 2} ${h / 2} 0 1 1 ${w} ${h / 2}A${w / 2} ${h / 2} 0 1 1 0 ${h / 2}Z`;
    case 'roundRect': case 'flowChartAlternateProcess': { const r = m * Math.min(.5, a('adj', .16667)); return `M${r} 0H${w - r}A${r} ${r} 0 0 1 ${w} ${r}V${h - r}A${r} ${r} 0 0 1 ${w - r} ${h}H${r}A${r} ${r} 0 0 1 0 ${h - r}V${r}A${r} ${r} 0 0 1 ${r} 0Z`; }
    case 'triangle': case 'flowChartExtract': return P([w * a('adj', .5), 0], [w, h], [0, h]); case 'rtTriangle': return P([0, 0], [w, h], [0, h]); case 'diamond': case 'flowChartDecision': return P([w / 2, 0], [w, h / 2], [w / 2, h], [0, h / 2]);
    case 'parallelogram': case 'flowChartInputOutput': { const d = m * a('adj', .25); return P([d, 0], [w, 0], [w - d, h], [0, h]); } case 'hexagon': { const d = m * a('adj', .25); return P([d, 0], [w - d, 0], [w, h / 2], [w - d, h], [d, h], [0, h / 2]); }
    case 'rightArrow': { const d = m * a('adj2', .5), y = h * (1 - a('adj1', .5)) / 2; return P([0, y], [w - d, y], [w - d, 0], [w, h / 2], [w - d, h], [w - d, h - y], [0, h - y]); } case 'leftArrow': { const d = m * a('adj2', .5), y = h * (1 - a('adj1', .5)) / 2; return P([w, y], [d, y], [d, 0], [0, h / 2], [d, h], [d, h - y], [w, h - y]); }
    case 'downArrow': { const d = m * a('adj2', .5), x = w * (1 - a('adj1', .5)) / 2; return P([x, 0], [w - x, 0], [w - x, h - d], [w, h - d], [w / 2, h], [0, h - d], [x, h - d]); } case 'upArrow': { const d = m * a('adj2', .5), x = w * (1 - a('adj1', .5)) / 2; return P([x, h], [w - x, h], [w - x, d], [w, d], [w / 2, 0], [0, d], [x, d]); }
    case 'homePlate': { const d = m * a('adj', .5); return P([0, 0], [w - d, 0], [w, h / 2], [w - d, h], [0, h]); } case 'chevron': { const d = m * a('adj', .5); return P([0, 0], [w - d, 0], [w, h / 2], [w - d, h], [0, h], [d, h / 2]); }
    case 'star5': { const p = []; for (let i = 0; i < 10; i++) { const r = i % 2 ? .19098 * 1 : .5, g = -Math.PI / 2 + i * Math.PI / 5; p.push([w / 2 + r * w * Math.cos(g), h / 2 + r * h * Math.sin(g)]); } return P(...p); }
    default: return `M0 0H${w}V${h}H0Z`;
  }
}
function custom(g, w, h) {
  let d = ''; for (const p of kids(kid(g, 'pathLst'), 'path')) { const sx = w / (num(p.getAttribute('w')) || w), sy = h / (num(p.getAttribute('h')) || h); const q = e => kids(e, 'pt').map(t => num(t.getAttribute('x')) * sx + ' ' + num(t.getAttribute('y')) * sy); for (const c of kids(p)) switch (c.localName) { case 'moveTo': d += 'M' + q(c); break; case 'lnTo': d += 'L' + q(c); break; case 'cubicBezTo': d += 'C' + q(c).join(' '); break; case 'quadBezTo': d += 'Q' + q(c).join(' '); break; case 'close': d += 'Z'; } } return d || geom('rect', w, h, {});
}
function shape(e, w, h, env) {
  const pr = kid(e, 'spPr'), st = kid(e, 'style'), n = el('div', 'x', { width: px(w), height: px(h) }), g = kid(pr, 'prstGeom'), av = {}; for (const q of kids(kid(g, 'avLst'), 'gd')) av[q.getAttribute('name')] = num((q.getAttribute('fmla') || '').replace('val ', ''));
  const ln = kid(pr, 'ln'), t = g ? g.getAttribute('prst') : 'rect', open = /^(line|straightConnector1|bentConnector|curvedConnector)/.test(t); const lr = kid(st, 'lnRef'), fr = kid(st, 'fillRef'); let sc = ln && fill(ln, env), fc = fill(pr, env); if (sc === undefined || sc === null) sc = lr && lr.getAttribute('idx') !== '0' ? clr(lr, env) : 'none'; if (fc === undefined) fc = fr && fr.getAttribute('idx') !== '0' ? clr(fr, env) : 'none';
  const lw = ln && ln.getAttribute('w') ? num(ln.getAttribute('w')) * EMU : .75 * K; const s = sv('svg', { width: Math.max(1, w), height: Math.max(1, h) }); s.style.cssText = 'position:absolute;left:0;top:0;overflow:visible'; const ds = ln && kid(ln, 'prstDash'), dv = ds && ds.getAttribute('val');
  const dash = { dot: [1, 1], sysDot: [1, 1], dash: [4, 3], sysDash: [3, 1], lgDash: [8, 3], dashDot: [4, 3, 1, 3], lgDashDot: [8, 3, 1, 3], sysDashDot: [3, 1, 1, 1], lgDashDotDot: [8, 3, 1, 3, 1, 3], sysDashDotDot: [3, 1, 1, 1, 1, 1] }[dv];
  const pa = sv('path', { d: kid(pr, 'custGeom') ? custom(kid(pr, 'custGeom'), w, h) : geom(t, w, h, av), fill: open ? 'none' : fc, stroke: sc, 'stroke-width': lw, 'stroke-dasharray': dash ? dash.map(x => x * lw).join(' ') : null }); s.append(pa); n.append(s);
  for (const [k, end] of [['tailEnd', 1], ['headEnd', 0]]) { const a = ln && kid(ln, k); if (open && a && a.getAttribute('type') !== 'none') { const z = Math.max(3 * lw, 3 * K), g2 = Math.atan2(h, w), X = end ? w : 0, Y = end ? h : 0, u = end ? g2 : g2 + Math.PI; const q = (r, o) => `${X - r * Math.cos(u) + o * Math.sin(u)} ${Y - r * Math.sin(u) - o * Math.cos(u)}`; s.append(sv('path', { d: `M${X} ${Y}L${q(z, z / 2)}L${q(z, -z / 2)}Z`, fill: sc })); } }
  const bf = kid(pr, 'blipFill'); if (bf) { const i = img(at(kid(bf, 'blip'), 'embed'), env); if (i) { i.style.cssText = `position:absolute;left:0;top:0;width:${w}px;height:${h}px`; n.append(i); } }
  const tx = path(e, 'txbx', 'txbxContent'), bp = kid(e, 'bodyPr'); if (tx) n.append(textBox(tx, w, h, ['lIns', 'tIns', 'rIns', 'bIns'].map((k, i) => (bp && bp.getAttribute(k) != null ? num(bp.getAttribute(k)) : i % 2 ? 45720 : 91440) * EMU), bp && bp.getAttribute('anchor'), bp && bp.getAttribute('vert'), fc && fc !== 'none' && /^#/.test(fc) ? fc : null, env, fr ? kid(st, 'fontRef') : null)); return n;
}
function textBox(tx, w, h, pad, anchor, vert, bg, env, fref) {
  const v = vert && /vert/.test(vert) && vert !== 'horz', W = v ? h : w, H = v ? w : h; const o = el('div', '', { boxSizing: 'border-box', position: 'absolute', left: 0, top: 0, width: px(W), height: px(H), padding: pad.map(px)[1] + ' ' + px(pad[2]) + ' ' + px(pad[3]) + ' ' + px(pad[0]), display: 'flex', flexDirection: 'column', justifyContent: anchor === 'ctr' || anchor === 'middle' ? 'center' : anchor === 'b' || anchor === 'bottom' ? 'flex-end' : 'flex-start' });
  if (v) { o.style.transformOrigin = '0 0'; o._late = vert === 'vert270' ? `translateY(${h}px) rotate(-90deg)` : `translateX(${w}px) rotate(90deg)`; }
  const f = el('div', 'f', { flexShrink: 0 }); f._tight = true; const c = fref && clr(fref, env); stack(f, build(tx, Object.assign({}, env, { tp: {}, tr: c ? { color: /^rgba/.test(c) ? c.replace(/,[\d.]+\)$/, ')').replace('rgba', 'rgb') : c } : {}, cell: true, bg, w: W - pad[0] - pad[2], fld: [] }))); o.append(f); return o;
}
function picture(e, w, h, env) {
  const n = el('div', 'x', { width: px(w), height: px(h) }), bf = kid(e, 'blipFill'), b = kid(bf, 'blip'), i = b && img(at(b, 'embed') || at(b, 'link'), env), pr = kid(e, 'spPr'); if (!i) return n; const c = kid(bf, 'srcRect'), g = k => c ? num(c.getAttribute(k)) / 1e5 : 0, l = g('l'), t = g('t'), r = g('r'), bo = g('b'), iw = w / Math.max(.01, 1 - l - r), ih = h / Math.max(.01, 1 - t - bo);
  const a = kid(b, 'alphaModFix'), lum = kid(b, 'lum'); i.style.cssText = `position:absolute;left:${-l * iw}px;top:${-t * ih}px;width:${iw}px;height:${ih}px`; if (a) i.style.opacity = num(a.getAttribute('amt'), 1e5) / 1e5; else if (lum && num(lum.getAttribute('bright')) >= 5e4) i.style.opacity = .3; const cl = el('div', '', { position: 'absolute', inset: 0, overflow: 'hidden' }); cl.append(i); n.append(cl);
  const pg = kid(pr, 'prstGeom'), pt = pg && pg.getAttribute('prst'); if (pt === 'ellipse') cl.style.borderRadius = '50%'; else if (pt === 'roundRect') cl.style.borderRadius = px(Math.min(w, h) * .1667);
  const ln = kid(pr, 'ln'), s = ln && fill(ln, env); if (s && s !== 'none') { const z = num(ln.getAttribute('w'), 9525) * EMU; const o = el('div', '', { position: 'absolute', inset: px(-z / 2), border: `${z}px solid ${s}`, borderRadius: pt === 'ellipse' ? '50%' : 0 }); n.append(o); } return n;
}
/** تدوير وقلب. يُؤجَّل إلى آخر الترتيب حتى لا يفسد القياس. */
function turn(n, xf) { if (!xf) return n; const r = num(xf.getAttribute('rot')) / 6e4, fh = xf.getAttribute('flipH') === '1', fv = xf.getAttribute('flipV') === '1'; if (r || fh || fv) { if (r) n._late = `rotate(${r}deg)`; if (fh || fv) for (const c of n.children) if (c.tagName.toLowerCase() === 'svg' || c.querySelector('img') || c.tagName === 'IMG') c.style.transform = `scale(${fh ? -1 : 1},${fv ? -1 : 1})`; } return n; }
function graphic(e, w, h, env) {
  switch (e && e.localName) {
    case 'pic': return turn(picture(e, w, h, env), path(e, 'spPr', 'xfrm')); case 'wsp': case 'cxnSp': case 'sp': return turn(shape(e, w, h, env), path(e, 'spPr', 'xfrm'));
    case 'wgp': case 'grpSp': case 'wpc': {
      const n = el('div', 'x', { width: px(w), height: px(h) }), xf = path(e, 'grpSpPr', 'xfrm'), g = (q, a, d) => { const c = kid(xf, q); return c ? num(c.getAttribute(a)) : d; }, ox = g('chOff', 'x', 0), oy = g('chOff', 'y', 0), kx = w / (g('chExt', 'cx', w / EMU) || 1), ky = h / (g('chExt', 'cy', h / EMU) || 1);
      for (const c of kids(e)) { const x = path(c, c.localName === 'grpSp' || c.localName === 'wgp' ? 'grpSpPr' : 'spPr', 'xfrm'); if (!x) continue; const o = kid(x, 'off'), s = kid(x, 'ext'); if (!o || !s) continue; const m = graphic(c, num(s.getAttribute('cx')) * kx, num(s.getAttribute('cy')) * ky, env); if (m) { m.style.position = 'absolute'; m.style.left = px((num(o.getAttribute('x')) - ox) * kx); m.style.top = px((num(o.getAttribute('y')) - oy) * ky); n.append(m); } } return turn(n, xf);
    }
  } if (e) lost.add(at(e, 'id') || at(e, 'dm') || e.localName); return null;
}
/** wp:inline صورة في السطر، وwp:anchor صورة معلّقة بمكان. */
function drawing(d, env) {
  const x = kid(d, 'extent'); if (!x) return null; const w = num(x.getAttribute('cx')) * EMU, h = num(x.getAttribute('cy')) * EMU, dp = kid(d, 'docPr'); if (dp && dp.getAttribute('hidden') === '1') return null; const g = path(d, 'graphic', 'graphicData'), n = graphic(g && g.firstElementChild, w, h, env) || el('div', 'x', { width: px(w), height: px(h) });
  if (d.localName === 'inline') { const o = el('span', 'obj', { width: px(w), height: px(h) }); o._h = h; o.append(n); return o; }
  const D = k => num(d.getAttribute(k)) * EMU, pos = q => { const p = kid(d, q), o = kid(p, 'posOffset'), a = kid(p, 'align'), c = kid(p, 'pctPosHOffset') || kid(p, 'pctPosVOffset'); return { rel: p && p.getAttribute('relativeFrom') || 'column', off: o ? num(o.textContent) * EMU : 0, al: a && a.textContent.trim(), pct: c ? num(c.textContent) / 1e5 : null }; };
  const wr = kids(d).find(c => /^wrap/.test(c.localName)); return anchor(n, { w, h, H: pos('positionH'), V: pos('positionV'), wrap: wr ? wr.localName : 'wrapNone', side: wr && wr.getAttribute('wrapText'), dt: D('distT'), db: D('distB'), dl: D('distL'), dr: D('distR'), back: d.getAttribute('behindDoc') === '1', z: num(d.getAttribute('relativeHeight')) });
}
const anchor = (n, o) => { const a = mark('anc', { _obj: Object.assign(o, { n }) }); return a; };
/** VML: رسوم الملفات الأقدم، والعلامة المائية، ومربعات النص القديمة. */
function vml(e, env) {
  const out = []; const css1 = s => { const o = {}; for (const p of (s || '').split(';')) { const i = p.indexOf(':'); if (i > 0) o[p.slice(0, i).trim().toLowerCase()] = p.slice(i + 1).trim(); } return o; };
  const L = v => { if (v == null) return 0; if (/^-?[\d.]+$/.test(v)) return num(v) / 12700 * K * (Math.abs(num(v)) > 5000 ? 1 : 12700 * .75); return (len(v.replace('px', 'pt')) || 0) * (/px$/.test(v) ? .75 : 1); }; const col = c => { const m = /#[0-9a-fA-F]{6}|#[0-9a-fA-F]{3}|^[a-z]+/i.exec(c || ''); return m ? m[0] : null; };
  const make = (s, w, h) => {
    const n = el('div', 'x', { width: px(w), height: px(h) }), t = s.localName, im = kid(s, 'imagedata'), tp = kid(s, 'textpath'), tb = kid(s, 'textbox'), fc = s.getAttribute('fillcolor'), sc = s.getAttribute('strokecolor'), no = k => /^(f|false)$/.test(s.getAttribute(k) || '');
    if (t === 'group') { const [cw, ch] = (s.getAttribute('coordsize') || '1000,1000').split(',').map(Number), [cx, cy] = (s.getAttribute('coordorigin') || '0,0').split(',').map(Number); for (const c of kids(s)) { const q = css1(c.getAttribute('style')); if (!q.width) continue; const m = make(c, num(q.width) * w / cw, num(q.height) * h / ch); m.style.position = 'absolute'; m.style.left = px((num(q.left) - cx) * w / cw); m.style.top = px((num(q.top) - cy) * h / ch); n.append(m); } return n; }
    if (tp) { const tcss = css1(tp.getAttribute('style')), f = (tcss['font-family'] || 'Arial').replace(/["']/g, ''), x = tp.getAttribute('string') || '', d = el('div', '', { position: 'absolute', left: '50%', top: '50%', whiteSpace: 'nowrap', color: col(fc) || '#c0c0c0', opacity: kid(s, 'fill') && kid(s, 'fill').getAttribute('opacity') ? Math.min(1, num(kid(s, 'fill').getAttribute('opacity').replace(/^\./, '0.')) / (/f$/.test(kid(s, 'fill').getAttribute('opacity')) ? 65536 : 1)) : 1, fontFamily: Fonts.stack(f, ARAB.test(x)), fontSize: '100px', lineHeight: 1, direction: ARAB.test(x) ? 'rtl' : 'ltr' }); Fonts.used(f, ARAB.test(x)); d.textContent = x; if (/bold/.test(tcss['font-weight'] || '')) d.style.fontWeight = 'bold'; d._fit = [w, h]; n.append(d); return n; }
    if (im) { const i = img(at(im, 'id') || at(im, 'relid'), env); if (i) { const g = k => { const v = im.getAttribute(k) || '0'; return /f$/.test(v) ? num(v) / 65536 : num(v); }, l = g('cropleft'), tt = g('croptop'), iw = w / Math.max(.01, 1 - l - g('cropright')), ih = h / Math.max(.01, 1 - tt - g('cropbottom')); i.style.cssText = `position:absolute;left:${-l * iw}px;top:${-tt * ih}px;width:${iw}px;height:${ih}px`; if (im.getAttribute('blacklevel') || im.getAttribute('gain')) i.style.opacity = .3; const c = el('div', '', { position: 'absolute', inset: 0, overflow: 'hidden' }); c.append(i); n.append(c); } return n; }
    const ty = (s.getAttribute('type') || '').toLowerCase(), line = t === 'line', plain = !line && (t !== 'shape' || /t202$/.test(ty) || !ty), kind = line ? 'line' : t === 'oval' ? 'ellipse' : t === 'roundrect' ? 'roundRect' : 'rect'; const lw = L(s.getAttribute('strokeweight') || '.75pt'); const g = sv('svg', { width: Math.max(1, w), height: Math.max(1, h) }); g.style.cssText = 'position:absolute;left:0;top:0;overflow:visible';
    if (plain || line || t === 'shape') g.append(sv('path', { d: line && s._d ? s._d : geom(kind, w, h, {}), fill: line || no('filled') ? 'none' : col(fc) || (/t202$/.test(ty) || t !== 'shape' ? '#fff' : 'none'), stroke: no('stroked') ? 'none' : col(sc) || '#000', 'stroke-width': lw })); n.append(g);
    if (tb) { const i = (tb.getAttribute('inset') || '').split(','), d = [7.2, 3.6, 7.2, 3.6].map((v, k) => i[k] && i[k].trim() ? L(i[k].trim()) : v * K), q = css1(s.getAttribute('style')), v = css1(tb.getAttribute('style')); const tx = kid(tb, 'txbxContent'); if (tx) n.append(textBox(tx, w, h, d, q['v-text-anchor'], /vertical/.test(v['layout-flow'] || '') ? (/bottom-to-top/.test(v['mso-layout-flow-alt'] || '') ? 'vert270' : 'vert') : null, null, env)); } return n;
  };
  for (const s of kids(e)) {
    const t = s.localName; if (!['shape', 'rect', 'roundrect', 'oval', 'line', 'group'].includes(t)) continue; const q = css1(s.getAttribute('style')); if (q.visibility === 'hidden') continue; let w = L(q.width), h = L(q.height), x = L(q['margin-left'] || q.left), y = L(q['margin-top'] || q.top);
    if (t === 'line') { const [x1, y1] = (s.getAttribute('from') || '0,0').split(',').map(L), [x2, y2] = (s.getAttribute('to') || '0,0').split(',').map(L); w = Math.abs(x2 - x1); h = Math.abs(y2 - y1); s._d = (x2 - x1) * (y2 - y1) < 0 ? `M0 ${h}L${w} 0` : `M0 0L${w} ${h}`; x += Math.min(x1, x2); y += Math.min(y1, y2); }
    if (s.getAttribute('o:hr') === 't' || at(s, 'hr') === 't') { const o = el('span', 'obj', { width: '100%', height: px(Math.max(h, 8)) }); o.append(el('div', '', { height: px(Math.max(h, 8)), background: col(s.getAttribute('fillcolor')) || '#a0a0a0' })); out.push(o); continue; }
    if (!w && !h) continue; const n = make(s, w, h); const r = num(q.rotation); if (r) n._late = `rotate(${/fd$/.test(q.rotation) ? r / 65536 : r}deg)`;
    if (q.position !== 'absolute') { const o = el('span', 'obj', { width: px(w), height: px(h) }); o._h = h; o.append(n); out.push(o); continue; }
    const wr = kid(s, 'wrap'), wt = wr && wr.getAttribute('type'), rl = (k, d) => ({ margin: 'margin', page: 'page', text: d, char: 'character', line: 'line', 'left-margin-area': 'leftMargin', 'right-margin-area': 'rightMargin', 'top-margin-area': 'topMargin', 'bottom-margin-area': 'bottomMargin' }[q[k]] || d); const al = v => v && v !== 'absolute' ? v : null, z = num(q['z-index']);
    out.push(anchor(n, { w, h, H: { rel: rl('mso-position-horizontal-relative', 'column'), off: x, al: al(q['mso-position-horizontal']) }, V: { rel: rl('mso-position-vertical-relative', 'paragraph'), off: y, al: al(q['mso-position-vertical']) }, wrap: { square: 'wrapSquare', tight: 'wrapTight', through: 'wrapThrough', topAndBottom: 'wrapTopAndBottom' }[wt] || 'wrapNone', side: wr && wr.getAttribute('side'), dt: 0, db: 0, dl: L(q['mso-wrap-distance-left'] || '9pt'), dr: L(q['mso-wrap-distance-right'] || '9pt'), back: z < 0, z: Math.abs(z) }));
  } return out;
}

// ───────────── الصفحات ─────────────
const EPS = 1;
class Page {
  constructor(sect, first) {
    this.s = sect; this.first = first; const g = sect.g; this.el = el('div', 'pg'); this.in = el('div', 'in', { width: px(g.W), height: px(g.H) }); this.el.append(this.in); this.el.style.width = px(g.W); this.el.style.height = px(g.H); document.body.append(this.el);
    this.top = sect.top(this); this.bot = g.H - sect.bottom(this); this.regions = []; this.notes = null; this.noteH = 0; this.region(sect, this.top);
  }
  /** منطقة أعمدة على الصفحة. المقاطع المتصلة تضيف مناطق متتالية. */
  region(sect, y) { const g = sect.g, r = { y, s: sect, boxes: [] }; for (const c of sect.cols) { const b = el('div', 'f box', { left: px(g.l + c.x), top: px(y), width: px(c.w) }); b._w = c.w; this.in.append(b); r.boxes.push(b); } this.regions.push(r); this.r = r; this.i = 0; }
  get box() { return this.r.boxes[this.i]; }
  get limit() { return this.bot - this.noteH; }
  rel(v) { return v - box(this.in).top; }
}
const bottom = b => { const r = box(b._.k === 'p' ? b.firstElementChild : b); return b._.k === 'p' ? r.bottom - (b._.done ? (b._.top || 0) + (b._.slack || 0) : 0) + num(b.style.paddingBottom) + num(getComputedStyle(b).borderBottomWidth) : r.bottom; };

/** أسطر فقرة: بداية كل سطر (عقدة وموضع)، وحدّه الأسفل. */
function lines(w) {
  const q = w.firstElementChild, out = [], tw = document.createTreeWalker(q, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT), rg = document.createRange(), k = num(getComputedStyle(q).getPropertyValue('--k'), 1) || 1; let cur = null;
  const add = (t, b, node, find) => { const c = (t + b) / 2; if (cur && c < cur.b - Math.min(b - t, cur.b - cur.t) * .1) { cur.t = Math.min(cur.t, t); cur.b = Math.max(cur.b, b); return; } cur = { t, b, node, off: find ? find(c) : -1 }; out.push(cur); };
  for (let n; (n = tw.nextNode());) {
    if (n.nodeType === 3) {
      if (!n.data) continue; rg.selectNodeContents(n); const s = n.parentElement.closest('.t'), lh = (s && s._lh || 0) * k;
      for (const r of rg.getClientRects()) { const c = (r.top + r.bottom) / 2, h = lh ? lh / 2 : r.height / 2; if (s && s._f.flat && cur) continue; const node = n, y = r.top; add(c - h, c + h, node, () => { let a = 0, z = node.data.length - 1; const g = document.createRange(); while (a < z) { const m = (a + z) >> 1; g.setStart(node, m); g.setEnd(node, m + 1); const rr = g.getClientRects(), x = rr[rr.length - 1]; if (x && x.top >= y - 1) z = m; else a = m + 1; } return a; }); }
    } else if (n.classList.contains('obj') || (n.classList.contains('tab') && !cur)) { const r = box(n); add(r.top, r.bottom + num(n.style.marginBottom), n); if (n.classList.contains('obj')) tw.currentNode = n.lastElementChild ? deepLast(n) : n; }
  }
  return out;
}
const deepLast = n => { while (n.lastChild) n = n.lastChild; return n; };
const shell = w => { const x = w.cloneNode(false), q = w.firstElementChild.cloneNode(false); x.append(q); x._ = Object.assign({}, w._, { tries: 0 }); return x; };
/** يفصل محتوى الفقرة بعد موضع إلى فقرة تكملة. */
function cutPara(w, node, off, soft) {
  const q = w.firstElementChild, r = document.createRange(); if (off < 0) r.setStartBefore(node); else r.setStart(node, off); r.setEndAfter(q.lastChild); const f = r.extractContents(), w2 = shell(w), q2 = w2.firstElementChild;
  const meta = (a, b) => { const x = [...a.querySelectorAll('.t')], y = [...b.querySelectorAll('.t')]; if (y[0] && !y[0]._f && x.length) { const l = x[x.length - 1]; y[0]._f = l._f; y[0]._lh = l._lh; } }; q2.append(f); meta(q, q2);
  w._.open = true; w2._.cont = true; q2.style.textIndent = 0; w2.style.borderTop = w2.style.paddingTop = ''; mt(w2, 0); if (soft && w.style.textAlign === 'justify') q.style.textAlignLast = 'justify'; if (w2.style.textAlignLast) q2.style.textAlignLast = ''; return w2;
}
/** يقسم فقرة عند حدّ أسفل. null: لا يدخل منها شيء. */
function splitPara(w, limit, force) {
  const ls = lines(w), n = ls.length; if (n < 2) return null; const shift = w._.top || 0; let k = 0; const base = box(w.firstElementChild).top - shift; const ex = w._.exact;
  while (k < n && (ex ? base + (k + 1) * ex : ls[k].b - shift - (w._.slack || 0)) <= limit + EPS) k++; if (k >= n) k = n - 1; const wc = w._.p.widowControl !== false;
  if (!force) { if (w._.p.keepLines) return null; if (wc && !w.closest('td')) { if (n - k < 2) k = n - 2; if (k < 2) return null; } } if (k < 1) { if (!force) return null; k = 1; }
  const l = ls[k]; if (!l.node.isConnected) return null; const pr = l.off > 0 ? l.node.data[l.off - 1] : '', hard = l.off === 0 && l.node.previousSibling && l.node.previousSibling.nodeName === 'BR'; return cutPara(w, l.node, l.off, !hard && pr !== '\n');
}
/** يقسم محتوى خلية عند حدّ أسفل، ويرجع ما بقي. */
function splitFlow(f, limit) {
  const rest = [...f.children]; let i = 0; for (; i < rest.length; i++) if (bottom(rest[i]) > limit + EPS) break; if (i >= rest.length) return []; const b = rest[i]; let part = b._.k === 'p' ? splitPara(b, limit) : splitTable(b, limit); const out = rest.slice(part ? i + 1 : i); if (part) out.unshift(part); return out;
}
/** يقسم جدولًا عند حدّ أسفل. null: لا يدخل منه صف. */
function splitTable(w, limit, force) {
  const tb = w.querySelector('table'), rs = [...tb.tBodies[0].rows], h = w._.heads || 0; let i = 0; while (i < rs.length && box(rs[i]).bottom <= limit + EPS) i++; if (i >= rs.length) return null;
  const r = rs[i], busy = rs.slice(0, i).some((x, j) => [...x.cells].some(c => c.rowSpan > 1 && j + c.rowSpan > i)), tall = box(r).height > limit * .9;
  if (!r._.fix && (!r._.keep || tall) && ![...r.cells].some(c => c.rowSpan > 1) && (!busy || tall) && limit - box(r).top > 8 * K) {
    const cells = [...r.cells], plan = cells.map(td => { const f = td.firstElementChild; if (!f || f._v) return [f, []]; return [f, splitFlow(f, limit - num(td.style.paddingBottom))]; }); const moved = plan.some(p => p[1].length), kept = plan.every(([f, m]) => !f || !m.length || f.children.length > m.filter(x => x.parentNode === f).length);
    const some = plan.some(([f, m]) => f && [...f.children].some(x => !m.includes(x)));
    if (moved && some && (kept || tall)) { const r2 = r.cloneNode(false); r2._ = Object.assign({}, r._); r2.style.height = r.style.height = ''; cells.forEach((td, j) => { const t2 = td.cloneNode(false); t2._col = td._col; const [f, m] = plan[j]; if (f) { const f2 = f.cloneNode(false); t2.append(f2); f2.append(...m); if (m.length) { f.style.paddingBottom = 0; if (m[0]._ && !m[0]._.cont) mt(m[0], 0); } else f2.style.paddingBottom = 0; } r2.append(t2); }); return cutTable(w, i + 1, r2); }
    // لم يدخل شيء: تُعاد الأسطر المفصولة إلى مكانها بنقل الصف كله
    plan.forEach(([f, m]) => { for (const x of m) if (x.parentNode !== f) { const p = f.children[f.children.length - 1]; if (x._.k === 'p' && p && p._ && p._.open && x._.cont) { p.firstElementChild.append(...x.firstElementChild.childNodes); p._.open = false; p.firstElementChild.style.textAlignLast = ''; } else f.append(x); } });
  }
  while (i > h && busyAt(rs, i)) { if (force) break; i--; } if (!force || i > h) while (i > h && keepRow(rs[i - 1])) i--; if (i <= h) { if (!force) return null; i = Math.max(h, 1); while (i < rs.length && box(rs[i]).bottom <= limit + EPS) i++; if (i <= h) i = h + 1; if (i >= rs.length) return null; } return cutTable(w, i);
}
const busyAt = (rs, i) => rs.slice(0, i).some((x, j) => [...x.cells].some(c => c.rowSpan > 1 && c.rowSpan < 12 && j + c.rowSpan > i));
const keepRow = r => { const p = r && r.querySelector('.p'); return p && p._ && p._.p.keepNext; };

/** الأغراض المعلّقة بفقرة: ما يلتف حوله النص يحجز مكانه كعنصر عائم. */
function wraps(pg, w) {
  if (w._.floats) { w._.floats.forEach(f => f.remove()); w._.floats = null; } const as = [...w.querySelectorAll('.anc')].filter(a => a._obj.wrap !== 'wrapNone'); if (!as.length) return; const b = w.parentNode, fs = [];
  for (const a of as) { if (a.closest('td')) { cellWrap(a); continue; } const o = a._obj, P = spot(pg, a, w), bx = box(b), pt = box(pg.in), x = P.x + pt.left - bx.left, text = !/page|[mM]argin/.test(o.V.rel) || o.V.rel === 'paragraph'; o.up = Math.max(0, -(w._.top || 0)); const f = floatBox(b._w || bx.width, x, o, text ? P.y + pt.top - (box(w).top) : P.y + pt.top - bx.top); if (!f) continue; if (text) b.insertBefore(f, w); else b.prepend(f); fs.push(f); }
  w._.floats = fs;
}
function floatBox(W, x, o, y) {
  const l = x - o.dl, r = W - (x + o.w + o.dr), min = 72 * K; if (y + o.h <= 0) return null; let side = 'left', w = W; const s = o.side; const tb = o.wrap === 'wrapTopAndBottom' || (l < min && r < min);
  if (!tb) { if (s === 'left' || (s !== 'right' && l > r)) { side = 'right'; w = W - Math.max(0, l); } else { side = 'left'; w = x + o.w + o.dr; } w = Math.min(W, w); }
  const t = Math.max(0, y - o.dt), h = y + o.h + o.db + (o.up || 0); const f = el('div', 'fl', { float: side, width: px(w), height: px(h), shapeOutside: `inset(${t}px 0 0 0)` }); return f;
}
function cellWrap(a) { const o = a._obj, p = a.closest('.p'), f = p.parentNode, W = box(f).width; if (a._cw) return; a._cw = true; const x = o.H.al === 'center' ? (W - o.w) / 2 : /right|outside/.test(o.H.al || '') ? W - o.w : o.H.off; const fl = floatBox(W, x, o, o.V.al ? 0 : Math.max(0, o.V.off)); if (fl) f.insertBefore(fl, p); }
/** مكان غرض معلّق على الصفحة. */
function spot(pg, a, w) {
  const g = pg.s.g, o = a._obj, pt = box(pg.in), host = a.closest('td') ? a.closest('td').querySelector('.f') : a.closest('.box') || a.closest('.hf') || w.parentNode, hb = box(host), pr = box(w); const col = [hb.left - pt.left, hb.width]; const even = pg.no % 2 === 0;
  const H = { page: [0, g.W], margin: [g.l, g.W - g.l - g.r], leftMargin: [0, g.l], rightMargin: [g.W - g.r, g.r], insideMargin: even ? [g.W - g.r, g.r] : [0, g.l], outsideMargin: even ? [0, g.l] : [g.W - g.r, g.r], character: [box(a).left - pt.left, 0] }[o.H.rel] || col; let al = o.H.al; if (al === 'inside') al = even ? 'right' : 'left'; if (al === 'outside') al = even ? 'left' : 'right';
  const x = al === 'center' ? H[0] + (H[1] - o.w) / 2 : al === 'right' ? H[0] + H[1] - o.w : al === 'left' ? H[0] : H[0] + (o.H.pct != null ? o.H.pct * H[1] : o.H.off);
  const py = pr.top - pt.top - (w._.top && 0), V = { page: [0, g.H], margin: [g.t, g.H - g.t - g.b], topMargin: [0, g.t], bottomMargin: [g.H - g.b, g.b], insideMargin: [0, g.t], outsideMargin: [g.H - g.b, g.b], line: [box(a).top - pt.top, 0] }[o.V.rel] || [py, 0]; const va = o.V.al;
  const y = va === 'center' ? V[0] + (V[1] - o.h) / 2 : va === 'bottom' || va === 'outside' ? V[0] + V[1] - o.h : va === 'top' || va === 'inside' ? V[0] : V[0] + (o.V.pct != null ? o.V.pct * V[1] : o.V.off); return { x, y };
}
/** يرسم كل الأغراض المعلّقة في أماكنها النهائية. */
function hang(pg, root) {
  const as = [...root.querySelectorAll('.anc')].map(a => { const w = a.closest('.p') || a.closest('.f'); return { o: a._obj, P: spot(pg, a, w), a }; }).sort((x, y) => x.o.z - y.o.z);
  for (const { o, P, a } of as) { const n = o.n; n.style.position = 'absolute'; n.style.left = px(P.x); n.style.top = px(P.y); n.style.zIndex = o.back ? -1 : 2; pg.in.append(n); a.remove(); settle(n); }
}

/** يرتّب كل المقاطع في صفحات. */
class Flow {
  constructor(sects) { this.ss = sects; this.pages = []; this.no = 0; this.q = []; this.skip = 0; }
  add(sect, first) { if (this.pages.length >= 3000) throw new Error('too many pages'); if (this.pg) this.seal(this.pg); const pg = new Page(sect, first); pg.no = this.no = first && sect.start != null ? sect.start : this.no + 1; this.pages.push(pg); this.pg = pg; this.fresh = 'auto'; return pg; }
  /** يحفظ الصفحة بعد امتلائها خارج المستند، فيبقى الترتيب سريعًا. */
  seal(pg) { const s = pg.s; if (s.va && pg.regions.length === 1 && s.cols.length === 1) { const b = pg.box, room = pg.limit - pg.rel(this.end(b)); if (room > 0) b.style.marginTop = px(s.va === 'center' ? room / 2 : s.va === 'bottom' ? room : 0); } this.fields(pg, pg.in); hang(pg, pg.in); if (pg.notes) { pg.notes.style.top = px(pg.bot - pg.noteH); } pg.el.remove(); }
  fields(pg, root) { for (const f of root.querySelectorAll('.fld')) if (f._fld === 'PAGE') { f.firstChild.data = fmt(pg.no, f._fmt || pg.s.fmt); const p = f.closest('.p'); if (p) tabs(p); } }
  end(b) { const l = [...b.children].filter(x => x._), z = l[l.length - 1]; return z ? bottom(z) + (z._.slack || 0) : box(b).top; }
  empty(b) { return ![...b.children].some(x => x._ && !x._.frame); }
  next(why) { const pg = this.pg; if (pg.i + 1 < pg.r.boxes.length) { pg.i++; this.fresh = why; return; } this.add(pg.s, false); this.fresh = why; }
  run() {
    this.ss.forEach((s, i) => {
      const prev = this.ss[i - 1], cont = s.type === 'continuous' && prev && this.pg && prev.g.W === s.g.W && prev.g.H === s.g.H;
      if (cont) { if (this.pg.r.boxes.length > 1) this.balance(); const pg = this.pg, y = Math.max(...pg.r.boxes.map(b => pg.rel(this.end(b)))), l = this.last; const f = s.items.find(x => x._), lead = l && f && !this.empty(pg.r.boxes[0]) ? gap(l, f) : 0; pg.region(s, Math.max(pg.top, y + lead)); this.fresh = 'cont'; }
      else { if (s.type === 'evenPage' && this.pg && (this.no + 1) % 2) this.add(prev, false); if (s.type === 'oddPage' && this.pg && (this.no + 1) % 2 === 0) this.add(prev, false); this.add(s, true); this.fresh = 'hard'; }
      if (i === this.ss.length - 1 && Doc.endBlocks) s.items.push(...Doc.endBlocks); this.q = s.items; s.items = null; let n = 0; const all = this.q.length; while (this.q.length) { this.place(this.q.shift()); if (++n % 25 === 0) step(all - this.q.length, all, i, this.ss.length); }
    }); if (this.pg) this.seal(this.pg);
  }
  /** يوازن الأعمدة قبل مقطع متصل. */
  balance() {
    const pg = this.pg, bs = pg.r.boxes, all = bs.flatMap(b => [...b.children].filter(x => x._)); if (!all.length || all.some(x => x._.floats)) return; const y0 = box(bs[0]).top, n = bs.length; let H = 0; for (const b of bs) H += this.end(b) - box(b).top;
    // فقرة انقسمت بين عمودين تعود واحدة قبل إعادة التوزيع
    for (let i = all.length - 1; i > 0; i--) { const a = all[i - 1], b = all[i]; if (a._.k === 'p' && b._.k === 'p' && a._.open && b._.cont) { a.firstElementChild.append(...b.firstElementChild.childNodes); a._.open = b._.open; a.firstElementChild.style.textAlignLast = b.firstElementChild.style.textAlignLast; all.splice(i, 1); } }
    const clear = () => bs.forEach(b => b.replaceChildren());
    for (let h = H / n; h <= H * 1.2; h += 6 * K) {
      const q = all.map(copy); let i = 0, ok = true, prev = null; clear();
      while (q.length) { const x = q.shift(), b = bs[i]; mt(x, prev ? gap(prev, x) : 0); b.append(x); if (bottom(x) - y0 <= h + EPS) { prev = x; continue; } const r = x._.k === 'p' ? splitPara(x, y0 + h) : splitTable(x, y0 + h); if (r) q.unshift(r); else if (b.children.length > 1) { x.remove(); q.unshift(x); } else { ok = false; break; } if (++i >= n) { ok = false; break; } prev = null; }
      if (ok) return;
    }
    clear(); bs[0].append(...all);
  }
  /** يضيف كتلة إلى العمود الحالي ويجهّزها. */
  put(b, box0) {
    const pg = this.pg, prev = [...box0.children].filter(x => x._ && !x._.frame).pop(); let g = gap(prev, b); if (!prev) g = this.fresh === 'auto' || this.fresh === 'cont' || b._.cont ? 0 : bef(b);
    if (b._.glue && prev) { mt(b, 0); b.style.paddingTop = px(g); } else mt(b, g); box0.append(b); settle(b);
    // آخر سطر قبل فاصل محفوظ، وبخط بديل: لا يُمدَّد إن كان أقصر من أن يملأ السطر
    if (b._.hcut) { b._.hcut = false; const q = b.firstElementChild; if (q.style.textAlignLast) { q.style.textAlignLast = 'start'; const r = document.createRange(); r.selectNodeContents(q); const y = box(q).bottom, l = [...r.getClientRects()].filter(z => z.width && z.bottom > y - (b._.unit || 0) * .8), w = l.length ? Math.max(...l.map(z => z.right)) - Math.min(...l.map(z => z.left)) : 0; if (w > box(q).width * .85) q.style.textAlignLast = 'justify'; } } if (b.querySelector('.anc')) { wraps(pg, b); tabs(b); if (b._.k === 'p' && b._.floats) refit(b); }
  }
  place(b) {
    const pg = this.pg; if (b.brk) {
      if (b.brk === 'hint') { if (this.skip > 0) { this.skip--; return; } if (this.trust(pg)) this.next('auto'); return; }
      if (b.brk === 'column' && pg.i + 1 < pg.r.boxes.length) { pg.i++; this.fresh = 'hard'; return; } this.add(pg.s, false); this.fresh = 'hard'; this.dropHint(); return;
    }
    if (b._.p && b._.p.frame && !b._.frame) { this.frame(b); return; } if (b._.float) { if (this.floatTable(b)) return; }
    if (b._.k === 'p' && b._.p.pageBreakBefore && !b._.cont && !(this.empty(pg.box) && pg.i === 0 && pg.regions.length === 1)) { this.add(pg.s, false); this.fresh = 'hard'; this.dropHint(); }
    const p2 = this.pg, bx = p2.box, was = this.empty(bx); this.last = b; this.put(b, bx); this.notesOf(b); const lim = () => p2.limit + box(p2.in).top;
    if (bottom(b) <= lim() + EPS || b._.thin) return;
    if (hints && this.squeeze(p2, bx, b, lim)) return;
    const alone = (b._.tries = (b._.tries || 0) + 1) > 3 || was && (p2.regions.length === 1 || p2.r.boxes.length > 1 && p2.i > 0); const rest = b._.k === 'p' ? splitPara(b, lim(), alone) : splitTable(b, lim(), alone);
    if (rest) { this.renote(b, rest); this.q.unshift(rest); this.next('auto'); return; }
    if (alone) return; // أكبر من صفحة كاملة: تبقى كما هي
    // لم يدخل منها شيء: تنتقل، ومعها ما يجب أن يبقى مع ما بعده
    const mv = [b]; let ch = [...bx.children].filter(x => x._ && !x._.frame); ch.pop(); while (ch.length > 1 || (ch.length && !was && (p2.regions.length > 1 || p2.i > 0))) { const a = ch[ch.length - 1]; if (a._.k === 'p' && a._.p.keepNext && !a._.open) { mv.unshift(a); ch.pop(); } else break; } if (!ch.length) mv.splice(0, mv.length - 1);
    for (const x of mv) { if (x._.floats) { x._.floats.forEach(f => f.remove()); x._.floats = null; } x.remove(); this.unnote(x); } this.q.unshift(...mv); this.next('auto');
  }
  /** علامات lastRenderedPageBreak: أين قسم Word الصفحات آخر مرة. تُتبع ما دامت الصفحة ممتلئة بقدر معقول. */
  trust(pg) { if (this.empty(pg.box)) return false; const used = pg.rel(this.end(pg.box)) - pg.top, room = pg.limit - pg.top, n = this.q.find(x => !x.brk); if (used >= room * .72 || !n) return true; if (n._.k === 't' || n.querySelector('.obj') || (n._.k === 'p' && (n._.p.keepNext || n._.p.keepLines || n._.p.pageBreakBefore))) return true; return !Fonts.exact && used >= room * .5; }
  dropHint() { const f = this.q[0]; if (f && f.brk === 'hint') this.q.shift(); }
  /** تجاوز بسيط قبل فاصل Word المعروف: تُضغط المسافات قليلًا بدل نقل أسطر إلى صفحة أخرى. */
  squeeze(pg, bx, b, lim) {
    if (pg.r.boxes.length > 1 || pg.regions.length > 1) return false; const i = this.q.findIndex(x => x.brk); if (i < 0 || i > 60 || this.q[i].brk !== 'hint' && this.q[i].brk !== 'page' || this.skip) return false; const extra = this.q.slice(0, i); if (extra.some(x => x._.p && (x._.p.frame || x._.p.pageBreakBefore) || x._.float)) return false;
    const room = pg.limit - pg.top, added = []; let ok = true; for (const x of extra) { this.put(x, bx); added.push(x); if (bottom(x) - lim() > room * .15) { ok = false; break; } }
    const end = () => bottom(added[added.length - 1] || b); if (ok && end() - lim() <= room * .15) { for (let k = .99; k >= .855; k -= .01) { bx.style.setProperty('--k', k.toFixed(2)); if (end() <= lim() + EPS) { this.q.splice(0, i); this.last = added[added.length - 1] || b; for (const x of added) this.notesOf(x); return true; } } }
    bx.style.removeProperty('--k'); for (const x of added) { if (x._.floats) { x._.floats.forEach(f => f.remove()); x._.floats = null; } x.remove(); } if (this.q[i].brk === 'hint') this.skip = 1; return false;
  }
  // ── الحواشي ──
  notesOf(b) { const pg = this.pg; for (const f of b.querySelectorAll('.fn')) { const n = f._note; if (!n || n.k !== 'notes' || n.pg) continue; n.pg = pg; if (!pg.notes) { pg.notes = el('div', 'f', { position: 'absolute', left: px(pg.s.g.l), width: px(pg.s.g.W - pg.s.g.l - pg.s.g.r), top: 0 }); pg.notes.append(el('div', 'sep', { width: '35%', height: '6px', background: '#000', margin: `${4 * K}px 0`, marginInlineStart: 0 })); pg.in.append(pg.notes); } const d = el('div', 'f'); d._id = n; const N = Doc.notes; stack(d, build(N.map[n.id], { rel: N.rel, fld: [], note: n.t, hf: true, w: pg.s.g.W - pg.s.g.l - pg.s.g.r })); if (d.firstElementChild && d.firstElementChild._.p.bidi) pg.notes.firstElementChild.style.marginInlineStart = '65%'; pg.notes.append(d); settle(d); pg.noteH = box(pg.notes).height; } }
  unnote(b) { const pg = this.pg; for (const f of b.querySelectorAll('.fn')) { const n = f._note; if (n && n.pg === pg) { n.pg = null; for (const d of [...pg.notes.children]) if (d._id === n) d.remove(); if (pg.notes.children.length < 2) { pg.notes.remove(); pg.notes = null; pg.noteH = 0; } else pg.noteH = box(pg.notes).height; } } }
  renote(a, rest) { this.unnote(rest); }
  // ── الإطارات والجداول العائمة ──
  frame(b) {
    const key = x => x._ && x._.p && x._.p.frame ? [...x._.p.frame.attributes].map(a => a.name + a.value).sort().join() : null, k = key(b), l = [b]; while (this.q.length && !this.q[0].brk && key(this.q[0]) === k) l.push(this.q.shift());
    const f = b._.p.frame, A = n => len(at(f, n)), w = A('w'), h = A('h') || 0, rule = at(f, 'hRule') || (h ? 'atLeast' : 'auto'), pg = this.pg; const n = el('div', 'f x', { width: w ? px(w) : 'max-content', maxWidth: px(pg.s.g.W) }); l.forEach(x => { x._.frame = true; }); n._tight = true; stack(n, l); if (rule === 'exact') { n.style.height = px(h); } else if (h) n.style.minHeight = px(h); pg.in.append(n); settle(n); const W = w || box(n).width, H = rule === 'exact' ? h : box(n).height; n.remove(); n.style.width = px(W);
    const vA = at(f, 'vAnchor') || 'text', hA = at(f, 'hAnchor') || 'text', wrap = at(f, 'wrap') || 'around', hs = A('hSpace') || 0, vs = A('vSpace') || 0; const o = { w: W, h: H, H: { rel: hA === 'text' ? 'column' : hA, off: A('x') || 0, al: at(f, 'xAlign') }, V: { rel: vA === 'text' ? 'paragraph' : vA, off: A('y') || 0, al: vA === 'text' ? null : at(f, 'yAlign') }, wrap: wrap === 'none' || (vA === 'page' && (pg.fr = (pg.fr || 0) + 1) > 4) ? 'wrapNone' : 'wrapSquare', dt: vs, db: vs, dl: hs, dr: hs, z: 1e9, n, clip: rule === 'exact' };
    this.pin(o, vA === 'text');
  }
  /** يعلّق غرضًا بالفقرة التالية له (أو بنهاية الصفحة إن لم توجد). */
  pin(o, text) { const nx = this.q.find(x => x._ && x._.k === 'p' && !x._.p.frame && !x._.float), a = anchor(o.n, o), at0 = this.q.findIndex(x => x.brk); if (nx && (at0 < 0 || this.q.indexOf(nx) < at0)) nx.firstElementChild.prepend(a); else { const h = el('div', 'p'); h._ = { k: 'p', p: {}, thin: true, frame: true, done: true, l: 0, r: 0 }; const q = el('div', 'q'); q.append(a); h.append(q); this.pg.box.append(h); if (text && o.wrap !== 'wrapNone') h.style.height = px(o.h); } }
  floatTable(b) {
    const f = b._.float, pg = this.pg, A = n => num(at(f, n)) * TW; b._.float = null; pg.in.append(b); b.style.width = px(b._.sum); b.querySelector('table').style.marginInlineStart = 0; settle(b); const h = box(b).height, w = b._.sum; b.remove(); if (h > (pg.limit - pg.top) * .9) { b.style.width = ''; return false; }
    const hA = at(f, 'horzAnchor') || 'column', vA = at(f, 'vertAnchor') || 'margin'; const o = { w, h, n: b, H: { rel: hA === 'text' ? 'column' : hA, off: A('tblpX'), al: at(f, 'tblpXSpec') }, V: { rel: vA === 'text' ? 'paragraph' : vA, off: A('tblpY'), al: at(f, 'tblpYSpec') }, wrap: 'wrapSquare', dt: A('topFromText'), db: A('bottomFromText'), dl: A('leftFromText'), dr: A('rightFromText'), z: 1 }; b.classList.add('x'); if (o.V.rel === 'paragraph' && o.V.off >= 0) { const y = pg.rel(this.end(pg.box)) + o.V.off + h; if (y > pg.limit) this.next('auto'); } this.pin(o, true); return true;
  }
}

// ───────────── المقاطع ─────────────
function section(e, prev, rel) {
  const L = (p, n, d) => { const v = len(at(kid(e, p), n)); return v == null ? d : v; }, side = (n, d) => { const v = L('pgSz', n, d); return v < 1440 * TW ? d : v; }, W = side('w', 12240 * TW), H = side('h', 15840 * TW), gut = L('pgMar', 'gutter', 0), c = kid(e, 'cols'), rtl = on(e, 'bidi');
  const g = { W, H, t: L('pgMar', 'top', 1440 * TW), b: L('pgMar', 'bottom', 1440 * TW), l: L('pgMar', 'left', 1800 * TW) + (on(e, 'rtlGutter') ? 0 : gut), r: L('pgMar', 'right', 1800 * TW) + (on(e, 'rtlGutter') ? gut : 0), hd: L('pgMar', 'header', 720 * TW), ft: L('pgMar', 'footer', 720 * TW) };
  // هوامش لا تترك مكانًا للنص: ملف تالف، وتُستبدل بهوامش عادية
  if (g.l + g.r > W - 360 * TW) g.l = g.r = Math.min(1440 * TW, W / 5); if (Math.abs(g.t) + Math.abs(g.b) > H - 360 * TW) g.t = g.b = Math.min(1440 * TW, H / 5); g.hd = lim(g.hd, 0, H / 2); g.ft = lim(g.ft, 0, H / 2);
  const s = { g, type: val(e, 'type') || 'nextPage', items: [], title: on(e, 'titlePg'), va: { center: 'center', bottom: 'bottom' }[val(e, 'vAlign')], hf: {}, h: {}, bdr: kid(e, 'pgBorders') }; const pn = kid(e, 'pgNumType'); s.start = pn && at(pn, 'start') != null ? num(at(pn, 'start')) : null; s.fmt = pn && at(pn, 'fmt') || 'decimal';
  const inner = W - g.l - g.r; let cs = kids(c, 'col').slice(0, 45).map(x => ({ w: Math.max(8 * K, len(at(x, 'w')) || 0), s: len(at(x, 'space')) || 0 })); const n = lim(count(at(c, 'num') || 1), 1, 45); if (at(c, 'equalWidth') !== '0' || !cs.length) { const sp = at(c, 'space') == null ? 720 * TW : len(at(c, 'space')); cs = Array.from({ length: n }, () => ({ w: Math.max(8 * K, (inner - sp * (n - 1)) / n), s: sp })); }
  let x = 0; s.cols = cs.map(q => { const o = { x: rtl ? inner - x - q.w : x, w: q.w }; x += q.w + q.s; return o; }); s.sep = at(c, 'sep') === '1' && cs.length > 1;
  for (const k of ['header', 'footer']) for (const t of ['default', 'first', 'even']) { const r = kids(e, k + 'Reference').find(q => (at(q, 'type') || 'default') === t), z = r && rel[at(r, 'id')]; s.hf[k + t] = z ? z.t : prev ? prev.hf[k + t] : null; }
  const kind = pg => s.title && pg.first ? 'first' : Doc.set.evenOdd && pg.no % 2 === 0 ? 'even' : 'default'; const high = (k, pg) => { const t = k + kind({ first: pg.first, no: pg.no || flow.no + 1 }); if (s.h[t] == null) { const n = s.make(k, t); if (!n) s.h[t] = 0; else { document.body.append(n); settle(n); s.h[t] = box(n).height; n.remove(); } } return s.h[t]; };
  s.make = (k, t) => { const p = s.hf[t]; if (!p || !Doc.hf[p]) return null; const n = el('div', 'f hf', { left: px(g.l), width: px(inner) }); n._tight = true; n._part = p; stack(n, build(Doc.hf[p].x, { rel: Doc.hf[p].rel, fld: [], hf: true, w: inner })); return n; };
  s.top = pg => g.t < 0 ? -g.t : Math.max(g.t, high('header', pg) ? Math.min(H * .6, g.hd + high('header', pg)) : 0); s.bottom = pg => g.b < 0 ? -g.b : Math.max(g.b, high('footer', pg) ? Math.min(H * .3, g.ft + high('footer', pg)) : 0); s.kind = kind; return s;
}
let flow = null;
/** الرأس والتذييل وحدود الصفحة، بعد معرفة عدد الصفحات. */
function finish(pg, total, inSect) {
  document.body.append(pg.el); const s = pg.s, g = s.g, k = s.kind(pg), ft = [];
  for (const h of ['header', 'footer']) { const n = s.make(h, h + k); if (!n) continue; pg.in.prepend(n); settle(n); for (const f of n.querySelectorAll('.fld')) { f.firstChild.data = fmt(f._fld === 'PAGE' ? pg.no : f._fld === 'NUMPAGES' ? total : inSect, f._fmt || (f._fld === 'PAGE' ? s.fmt : 'decimal')); } n.querySelectorAll('.p').forEach(tabs); n.style.top = px(h === 'header' ? g.hd : g.H - g.ft - box(n).height); n.style.zIndex = -2; n.style.isolation = 'auto'; for (const p of [...n.children]) if (p._ && p._.p && p._.p.frame && !p._.frame) hfFrame(pg, n, p); for (const a of n.querySelectorAll('.anc')) a._hf = true; hang(pg, n); }
  for (const f of pg.in.querySelectorAll('.fld')) if (f._fld !== 'PAGE' && !f.closest('.hf')) { f.firstChild.data = String(f._fld === 'NUMPAGES' ? total : inSect); tabs(f.closest('.p')); }
  for (const t of pg.in.querySelectorAll('div')) if (t._fit) { const r = box(t), sx = t._fit[0] / r.width, sy = t._fit[1] / r.height; t._late = `translate(-50%,-50%) scale(${sx},${sy})`; }
  for (const t of pg.in.querySelectorAll('div')) if (t._late) t.style.transform = t._late;
  if (s.bdr) { const e = edges(s.bdr), z = at(s.bdr, 'display'); if (!(z === 'firstPage' && !pg.first) && !(z === 'notFirstPage' && pg.first)) { const page = at(s.bdr, 'offsetFrom') === 'page', o = el('div', '', { position: 'absolute', zIndex: 3 }), S = b => b ? b.sp : 0, W = b => b ? b.w : 0; const L = page ? S(e.left) : g.l - S(e.left) - W(e.left), R = page ? S(e.right) : g.r - S(e.right) - W(e.right), T = page ? S(e.top) : g.t - S(e.top) - W(e.top), B = page ? S(e.bottom) : g.b - S(e.bottom) - W(e.bottom); Object.assign(o.style, { left: px(L), right: px(R), top: px(T), bottom: px(B) }); for (const [a, b] of [['Left', 'left'], ['Right', 'right'], ['Top', 'top'], ['Bottom', 'bottom']]) if (e[b]) o.style['border' + a] = css(e[b]); pg.in.append(o); } }
  for (const r of pg.regions) if (r.s.sep) { const y2 = Math.max(...r.boxes.map(b => box(b).bottom)) - box(pg.in).top; for (let i = 1; i < r.boxes.length; i++) { const a = box(r.boxes[i - 1]), b = box(r.boxes[i]), m = (a.right < b.left ? a.right + b.left : b.right + a.left) / 2 - box(pg.in).left; pg.in.append(el('div', '', { position: 'absolute', left: px(m), top: px(r.y), width: '4px', height: px(y2 - r.y), background: '#000' })); } }
  pg.el.remove();
}
function hfFrame(pg, n, p) { const f = p._.p.frame, w = len(at(f, 'w')), hA = at(f, 'hAnchor') || 'text', al = at(f, 'xAlign'), W = box(n).width, y = box(p).top - box(n).top; p._.frame = true; p.style.position = 'absolute'; p.style.width = w ? px(w) : 'max-content'; const pw = box(p).width, off = hA === 'page' ? -pg.s.g.l : 0, full = hA === 'page' ? pg.s.g.W : W; p.style.left = px(off + (al === 'center' ? (full - pw) / 2 : al === 'right' || al === 'outside' ? full - pw : al ? 0 : len(at(f, 'x')) || 0)); p.style.top = px(at(f, 'vAnchor') === 'page' ? (len(at(f, 'y')) || 0) - (box(n).top - box(pg.in).top) : y + (len(at(f, 'y')) || 0)); }

/** يفتح فواصل الصفحات والأعمدة داخل الفقرات. */
function explode(w) {
  if (w._.k === 't') { const o = []; let t = w; for (;;) { const rs = [...t.querySelector('table').tBodies[0].rows]; const i = rs.findIndex((r, j) => j > 0 && r._.hint && !(t._.cont && j < (t._.heads || 0))); if (rs[0]._.hint && !t._.cont) { o.push({ brk: 'hint' }); rs[0]._.hint = false; } if (i < 0 || busyAt(rs, i)) { if (i > 0) { rs[i]._.hint = false; continue; } o.push(t); return o; } rs[i]._.hint = false; const u = cutTable(t, i); o.push(t, { brk: 'hint' }); t = u; } }
  const o = []; let cur = w; for (;;) { const m = cur.querySelector('.brk'); if (!m) { o.push(cur); return o; } const t = m._t, r = document.createRange(), q = cur.firstElementChild; r.setStart(q, 0); r.setEndBefore(m); const pre = r.cloneContents(), had = pre.textContent || pre.querySelector('.obj,.tab,.anc,br'); r.setStartAfter(m); r.setEndAfter(q.lastChild); const pc = r.cloneContents(), post = pc.textContent || pc.querySelector('.obj,.tab,.anc,.brk,br');
    if (!had && t === 'hint') { m.remove(); o.push({ brk: 'hint' }); continue; } if (!post) { m.remove(); if (t === 'hint') { o.push(cur); return o; } if (!had) cur._.thin = true; o.push(cur, { brk: t }); if (Doc.set.split) { const e = shell(cur); e._.cont = true; o.push(e); } return o; }
    const s = m.nextSibling || m.parentNode.nextSibling || m, n = document.createRange(); n.setStartAfter(m); const mk = el('i'); n.insertNode(mk); m.remove(); const w2 = cutPara(cur, mk, -1, t === 'hint'); mk.remove(); if (!had) { cur._.thin = true; } cur._.hcut = t === 'hint'; o.push(cur, { brk: t }); cur = w2; }
}
const bridge = window.Khana || { step() { }, done(s) { window.__done = s; }, fail(k, w) { window.__done = JSON.stringify({ fail: k, why: w }); } };
let last = 0; const step = (a, b, i = 0, n = 1) => { const v = Math.floor(100 * (i + a / b) / n); if (v !== last) { last = v; bridge.step(v, 100); } };

async function main() {
  const root = await (await fetch('main')).text(), doc = await part(root); if (!doc || doc.localName !== 'document') return bridge.fail('broken', 'no document'); const rel = await rels(root), body = kid(doc, 'body'); if (!body) return bridge.fail('broken', 'no body');
  await loadStyles(rel); await Fonts.init(rel); const app = await part('docProps/app.xml'), by = app && kid(app, 'Application'); if (!by || /microsoft/i.test(by.textContent)) hints = doc.getElementsByTagNameNS('*', 'lastRenderedPageBreak').length;
  Doc.hf = {}; for (const r of Object.values(rel)) if ((r.type === 'header' || r.type === 'footer') && !r.ext) { const x = await part(r.t); if (x) Doc.hf[r.t] = { x, rel: await rels(r.t) }; }
  const has = e => !!e && (e.textContent.trim() || deep(e, 'drawing') || deep(e, 'pict') || deep(e, 'object') || deep(e, 'tbl') || deep(e, 'sym')); if (!has(body) && !Object.values(Doc.hf).some(h => has(h.x))) return bridge.fail('empty', '');
  document.head.append(Object.assign(document.createElement('style'), { textContent: CSS_ })); document.body.className = 'lay';
  // المقاطع، ثم كل كتلها عناصر جاهزة
  const list = blocks(body), end = kid(body, 'sectPr'), ss = []; let from = 0; const cut = (e, to) => { const s = section(e, ss[ss.length - 1], rel); s.src = list.slice(from, to); from = to; ss.push(s); }; list.forEach((b, i) => { const x = b.localName === 'p' && path(b, 'pPr', 'sectPr'); if (x) cut(x, i + 1); }); cut(end || document.createElement('sectPr'), list.length); if (ss.length > 1 && !ss[ss.length - 1].src.length) ss.pop();
  const env = { rel, fld: [] }; for (const s of ss) { const w = s.cols[0].w, nodes = s.src.map(b => b.localName === 'p' ? para(b, Object.assign(env, { w })) : table(b, Object.assign({}, env, { w }))); joinBorders(nodes); // فقرة لا تحمل إلا فاصل المقطع لا تأخذ سطرًا
    s.items = nodes.filter((n, i) => !(nodes.length > 1 && path(s.src[i], 'pPr', 'sectPr') && bare(n) && !n.querySelector('.anc,.brk'))).flatMap(explode); s.src = null; }
  if (Doc.endList) Doc.endBlocks = Doc.endList.flatMap(n => { const l = build(Doc.ends.map[n.id], { rel: Doc.ends.rel, fld: [], note: n.t, hf: true, w: ss[ss.length - 1].cols[0].w }); return l; });
  flow = new Flow(ss); for (const s of ss) for (const k in s.hf) if (s.hf[k]) s.make(k.slice(0, 6), k); for (const id in Doc.notes.map || {}) build(Doc.notes.map[id], { rel: Doc.notes.rel, fld: [], note: '1', hf: true, w: 1 });
  await Fonts.ready(); await Promise.all(pics); step(5, 100);
  flow.run(); const ps = flow.pages, cnt = new Map(); ps.forEach(p => cnt.set(p.s, (cnt.get(p.s) || 0) + 1)); ps.forEach(p => finish(p, ps.length, cnt.get(p.s))); await Fonts.ready(); await Promise.all(pics);
  document.body.className = 'out'; for (const p of ps) { p.el.style.width = px(p.s.g.W / K * 4 / 3); p.el.style.height = px(p.s.g.H / K * 4 / 3); document.body.append(p.el); }
  bridge.done(JSON.stringify({ pages: ps.map(p => [p.s.g.W / K, p.s.g.H / K]), replaced: [...Fonts.swaps].map(([a, b]) => [a, b.to]), lost: lost.size, hints }));
}
const CSS_ = `
@page{margin:0}
:root{color-scheme:only light} html,body{margin:0;padding:0;background:#fff} body{--k:1;text-rendering:geometricPrecision;font-kerning:auto;-webkit-text-size-adjust:none;text-size-adjust:none;-webkit-print-color-adjust:exact;print-color-adjust:exact}
.pg{position:relative;overflow:hidden;contain:strict;break-after:page;break-inside:avoid;background:#fff} .pg:last-child{break-after:auto}
.in{position:absolute;left:0;top:0;isolation:isolate} .out .in{transform:scale(${4 / 3 / K});transform-origin:0 0}
.box,.hf{position:absolute} .f{display:flow-root} .lay>.hf{left:0;top:0}
.p{font-size:0;line-height:0;margin:0} .q{position:relative;white-space:pre-wrap;overflow-wrap:break-word;word-break:normal} .t{text-decoration-skip-ink:none}
.w>table{table-layout:fixed;border-collapse:collapse;border-spacing:0} td{box-sizing:border-box;overflow-wrap:break-word;height:inherit}
.ld{position:absolute;inset-inline-end:0;bottom:0;white-space:pre} .tab,.obj{display:inline-block;position:relative;text-indent:0} .obj{vertical-align:baseline} .x{position:relative} .anc,.brk{display:none} a{color:inherit;text-decoration:none}
.anc{display:inline-block;width:0;height:0} .lab{white-space:pre;text-indent:0} img{max-width:none}`;
main().catch(e => bridge.fail('error', String(e && e.stack || e)));
