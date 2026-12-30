// An amount in written Arabic, as it stands on a receipt: 150 is «مئة وخمسون دينارًا ليبيًا». Money is in thousandths, and a thousandth is a dirham.
const U = ['', 'واحد', 'اثنان', 'ثلاثة', 'أربعة', 'خمسة', 'ستة', 'سبعة', 'ثمانية', 'تسعة', 'عشرة', 'أحد عشر', 'اثنا عشر', 'ثلاثة عشر', 'أربعة عشر', 'خمسة عشر', 'ستة عشر', 'سبعة عشر', 'ثمانية عشر', 'تسعة عشر'];
const T = ['', '', 'عشرون', 'ثلاثون', 'أربعون', 'خمسون', 'ستون', 'سبعون', 'ثمانون', 'تسعون'], H = ['', 'مئة', 'مئتان', 'ثلاثمئة', 'أربعمئة', 'خمسمئة', 'ستمئة', 'سبعمئة', 'ثمانمئة', 'تسعمئة'];
const two = n => n < 20 ? U[n] : (n % 10 ? U[n % 10] + ' و' : '') + T[Math.floor(n / 10)];
/** n things: `f` gives one, two, the plural after 3 to 10, the form after 11 to 99, and the form after a round hundred or thousand */
function count(n, f) {
  const th = Math.floor(n / 1000), h = Math.floor(n % 1000 / 100), r = n % 100, last = !r, p = [];
  if (th) p.push(th === 1 ? 'ألف' : th === 2 ? (n % 1000 ? 'ألفان' : 'ألفا') : th % 100 >= 3 && th % 100 <= 10 ? count0(th) + ' آلاف' : count0(th, true) + (th % 100 === 0 || !(n % 1000) ? ' ألف' : ' ألفًا'));
  if (h) p.push(h === 2 && last ? 'مئتا' : H[h]);
  if (!r) return p.join(' و') + ' ' + f.round; if (r === 1) return [...p, f.one].join(' و'); if (r === 2) return [...p, f.two].join(' و');
  return [...p, two(r)].join(' و') + ' ' + (r <= 10 ? f.few : f.many);
}
const count0 = (n, before) => { const h = Math.floor(n / 100), r = n % 100; return [h ? (h === 2 && !r && before ? 'مئتا' : H[h]) : '', r ? two(r) : ''].filter(Boolean).join(' و'); };
const DIN = { one: 'دينار ليبي واحد', two: 'ديناران ليبيان', few: 'دنانير ليبية', many: 'دينارًا ليبيًا', round: 'دينار ليبي' }, DIR = { one: 'درهم واحد', two: 'درهمان', few: 'دراهم', many: 'درهمًا', round: 'درهم' };
export function words(m) { m = Math.round(m); const d = Math.floor(m / 1000), r = m % 1000; if (!m) return 'صفر دينار ليبي'; return [d ? count(d, DIN) : '', r ? count(r, DIR) : ''].filter(Boolean).join(' و'); }
