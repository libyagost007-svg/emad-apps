import test from 'node:test'; import A from 'node:assert/strict'; import { outside, pieces } from '../server/src/talk.js'; import { world } from './kit.mjs'; import { DAY, MIN } from '../server/src/engine.js';
// what must never get through, and what people really write and must always get through
export const BAD = `0915550142
091 555 0142
٠٩١٥٥٥٠١٤٢
09-15-55-01-42
0 9 1 5 5 5 0 1 4 2
+218915550142
00218 91 555 0142
218915550142
915550142
0️⃣9️⃣1️⃣5️⃣5️⃣5️⃣0️⃣1️⃣4️⃣2️⃣
0😀9😀1😀5😀5😀5😀0😀1😀4😀2
O9I555OI42
o91 555 o142
٠٩١٥٥٥٠١٤٢ كلمني
صفر تسعة واحد خمسة خمسة خمسة صفر واحد أربعة اثنين
زيرو تسعه واحد خمسه خمسه خمسه زيرو واحد اربعه تنين
صفر تسعة اتنين تلاتة تلاتة ستة سبعة تمنية زوز واحد
صفر واحد وتسعين خمسمية وخمسة وخمسين صفر واحد اثنين وأربعين
صفر واحد وتسعين خمسة وخمسين خمسين اربطاش زوز
صفر، تسعة، واحد، خمسة، خمسة، خمسة، صفر، واحد، أربعة، اثنين
صفر-تسعة-واحد-خمسة-خمسة-خمسة-صفر-واحد-أربعة-اثنين
صفر 9 واحد 5 خمسة 5 صفر 1 اربعة 2
09 واحد 555 صفر 142
صفرتسعةواحدخمسةخمسةخمسةصفرواحدأربعةاثنين
صفر تسعة واحد ثلاث خمسات صفر واحد أربعة اثنين
صفر تسعة واحد 3 خمسات صفر واحد اربعة تنين
صفر تسعة واحد خمستين خمسة صفر واحد أربعة اثنين
صفر وتسعة وواحد وخمسة وخمسة وخمسة وصفر وواحد وأربعة واثنين
صفر تسعة واحد وبعدها خمسة خمسة خمسة وبعدين صفر واحد أربعة اثنين
رقمي صفر تسعة واحد والباقي خمسة خمسة خمسة صفر واحد اربعة تنين
091 وبعد خمسة خمسة خمسة تكتب 0142
كلمني 555 0142
رقمي خمسة خمسة خمسة صفر واحد اربعة
تسعة واحد خمسة خمسة خمسة صفر واحد أربعة اثنين
زائد ميتين وتمنطاش واحد وتسعين خمسمية وخمسة وخمسين صفر واحد اربعة تنين
sifr tes3a wahed khamsa khamsa khamsa sifr wahed arba3a tnen
zero nine one five five five zero one four two
صفــــر تســـعة واحـــد خمسة خمسة خمسة صفر واحد اربعة تنين
صفررر تسسسعة واااحد خمسة خمسة خمسة صفر واحد اربعة تنين
سفر تسعا واحد خمسا خمسا خمسا سفر واحد اربعا تنين
الصفر التسعة الواحد الخمسة الخمسة الخمسة الصفر الواحد الأربعة الاثنين
0/9/1/5/5/5/0/1/4/2
09.15.55.01.42
𝟎𝟗𝟏𝟓𝟓𝟓𝟎𝟏𝟒𝟐
①⑨①⑤⑤⑤⓪①④②
۰۹۱۵۵۵۰۱۴۲
ص ف ر تسعة واحد خمسة خمسة خمسة صفر واحد اربعة تنين
عندك واتس؟
ابعتلي ع الواتساب
كلمني عالواتس
واااتس
و ا ت س
ضيفني ع الفيس
حسابي انستا ahmed
تواصل انستغرام
تلقرام
whatsapp me
my insta is
@ahmed_taxi
facebook.com/ahmed
صفر تسعة اتنين‏ خمسة خمسة خمسة صفر واحد أربعة اثنين
رقم التلفون تسعمية وخمسطاش خمسمية وخمسين اربطاش تنين
نمرتي 9 1 5 ثم 555 ثم 014 ثم 2
خش ع التلقرام
عندي فايبر
wats`.split('\n');
export const OK = `استناني خمس دقايق
عشرة دينار
البيت رقم 12
محل 24 ساعة
أنا قادم
انتظرني دقيقة
أنا أمام الباب
أين مكانك؟
وصلت
بعد خمسة وعشرين دقيقة نكون عندك
معاي ثلاثة ركاب وشنطتين
خمسة أشخاص وأربع شنط
الساعة 10:30
الساعة تسعة ونص
يوم 30/12/2026 الساعة 9:15
الأجرة 25 دينار
معاي 50 دينار، عندك باقي 25؟
الباب الثالث الدور الرابع شقة 9
شارع 20 بيت 15 الدور 3 شقة 12
سيارة كورولا 2015 بيضاء
لوحة 5-00123
واحد من الجماعة يستنى فيك
نا وحدي
في واحد واقف قدام الجامع
فيسع بالله
جايك فيسع، خمس دقايق
محل بلقاسم رقم 7
مقهى السبعة
عمارة 114 شقة 6
ربع ساعة ونكون عندك
نص ساعة ولا أربعين دقيقة
تلاتة كيلو باقي
باقي 900 متر
هاتف المحل مسكر
كلمني لما توصل
رن الجرس
السيارة موديل 2018
خمسة ولا ستة دقايق
واحد اثنين ثلاثة ونطلع
عندي ولدين وبنت
مدرسة شهداء 17 فبراير
طريق المطار الكيلو 5
خليه عشرين وخلاص
بين المحل 12 والمحل 14
الصيدلية اللي جنب مصرف الوحدة
محل الستة إخوة
لا تنسى الشنطة
الطابق الثاني باب 4 على اليمين
دقيقتين
حوالي 15 ولا 20 دقيقة
سلم لي على الحاج
معايا كاش 100
ميتين متر ونوصل
في سيارتين قدامي
المحل رقم 1234
معاك فكة خمسين؟
الباب الأخضر جنب الجامع
ست بيوت بعد الجامع
نبي نوصل قبل الثمانية ونص
سيارتي 5-1234 حمراء
خمسة وعشرين ولا ثلاثين دينار؟
بعد عشرين متر على اليسار
انا في 14 شارع 3 جنب محل 9`.split('\n');
test('a phone number or another app is caught in every shape', () => A.deepEqual(BAD.filter(s => !outside(s)), []));
test('ordinary words and numbers go through', () => A.deepEqual(OK.filter(s => outside(s)), []));
test('a whole chat of ordinary words goes through, message after message', () => { let was = []; for (const s of OK) { A.equal(outside(s, { was }), null, s); was = [...was, ...pieces(s)].slice(-14); } });
test('a number cut over several messages is stopped before it is whole', () => { for (const l of [['0915', '550142'], ['صفر تسعة واحد', 'خمسة خمسة خمسة', 'صفر واحد اربعة تنين'], [...'0915550142'], ['091', 'كيف حالك', '555', '0142'], ['صفر', 'تسعة', 'واحد', 'خمسة', 'خمسة', 'خمسة', 'صفر', 'واحد', 'اربعة', 'تنين']]) { let was = [], got = ''; const at = l.findIndex(s => { if (outside(s, { was })) return true; was.push(...pieces(s)); got += pieces(s).join(''); return false; }); A.ok(at > 0, l.join('|')); A.ok(got.length <= 6, l.join('|') + ' ' + got); } });
test('a place may hold any number but a phone', () => { for (const s of ['محل بلقاسم وراء الجامع', 'محل 24', 'شارع 20 بيت 15', 'عمارة 114', '32.1905, 20.5969', 'صيدلية الواحة']) A.equal(outside(s, { place: true }), null, s); for (const s of ['محل بلقاسم 0915550142', 'صفر تسعة واحد خمسة خمسة خمسة صفر واحد أربعة اثنين']) A.equal(outside(s, { place: true }), 'phone', s); });
test('odd or endless text never stops the service', () => { for (const s of ['', ' ', '👍'.repeat(100), 'ا'.repeat(200), '9'.repeat(200), 'واحد'.repeat(50), '- '.repeat(100), 'a.'.repeat(100), '0o'.repeat(100)]) { const t = Date.now(); outside(s); A.ok(Date.now() - t < 60, s.slice(0, 9)); } });
test('it is never delivered, the sender is told, and three tries in a week leave a mark and nothing else', () => {
  const w = world(), r = w.join('طارق'), d = w.driver('ناجي'), { id } = w.do(r, 'ask', { from: w.A, to: w.B, note: 'قدام الباب رقم 12' }); w.do(d, 'offer', { id, p: 10 }); w.do(r, 'pick', { d });
  w.do(r, 'msg', { text: 'استناني خمس دقايق' }); A.equal(w.v(d).trip.msgs.length, 1);
  A.deepEqual(w.do(d, 'msg', { text: 'صفر تسعة واحد خمسة خمسة خمسة صفر واحد أربعة اثنين' }), { err: 'talk', k: 'phone' }); A.deepEqual(w.do(d, 'msg', { text: 'ابعتلي ع الواتس' }), { err: 'talk', k: 'app' }); A.equal(w.v(r).trip.msgs.length, 1); A.deepEqual(w.v(w.mgr).m.flags, []);
  w.do(d, 'msg', { text: '0915' }); A.equal(w.do(d, 'msg', { text: '550 142' }).k, 'phone'); const m = w.v(w.mgr).m; A.deepEqual(m.flags, [d]); A.equal(m.drivers.find(x => x.id === d).tk, 3); A.equal(w.notes(w.mgr).filter(n => /ثلاث محاولات/.test(n.text)).length, 1);
  const all = JSON.stringify([...w.s.range('u:'), ...w.s.range('t:')]); A.ok(!all.includes('الواتس') && !all.includes('550 142'), 'the words of a try are not kept'); A.equal(w.v(d).d.st, 'ok'); w.do(d, 'msg', { text: 'وصلت' }); A.equal(w.v(r).trip.msgs.length, 3);
  w.do(d, 'arrive', { lat: w.A.lat, lng: w.A.lng }); w.do(d, 'start'); w.do(d, 'end'); w.do(d, 'paid'); const x = w.e.t(id); A.ok(!x.nd && !x.nr); w.do(w.mgr, 'm_driver', { id: d, do: 'clear' }); A.deepEqual(w.v(w.mgr).m.flags, []); A.equal(w.v(w.mgr).m.drivers.find(x => x.id === d).tk, 0);
  for (let i = 0; i < 3; i++) w.do(r, 'ask', { from: w.A, to: { t: 'محل بلقاسم 0915550142' } }); A.equal(w.v(r).trip, null); A.equal(w.v(w.mgr).m.riders.find(x => x.id === r).tk, 3); w.t += 8 * DAY; A.equal(w.v(w.mgr).m.riders.find(x => x.id === r).tk, 0);
});
test('names, notes, places, the car and the other person\'s name are looked at too', () => {
  const w = world(), r = w.join('طارق'), P = 'صفر تسعة واحد خمسة خمسة خمسة صفر واحد أربعة اثنين'; A.equal(w.err(null, 'login', { phone: '0925559999', name: 'طارق 0915550142' }), 'talk_name'); A.equal(w.do(r, 'profile', { name: 'واتساب' }).err, 'talk'); A.equal(w.v(r).me.name, 'طارق');
  A.equal(w.do(r, 'profile', { places: [{ n: 'البيت', t: P }] }).err, 'talk'); A.equal(w.do(r, 'ask', { from: w.A, to: w.B, note: P }).err, 'talk'); A.equal(w.do(r, 'ask', { from: w.A, to: w.B, other: { name: 'سالم 091 555 0142', phone: '0915550142' } }).err, 'talk'); A.equal(w.v(r).trip, null);
  const d = w.join('ناجي', 'd'); for (const c of [{ car: P }, { color: 'واتساب' }, { plate: '0915550142' }]) A.equal(w.err(d, 'dcar', { car: 'كورولا', color: 'بيضاء', plate: '5-00123', yr: 2015, ...c }), 'talk_name'); w.do(d, 'dcar', { car: 'هيونداي i10', color: 'بيضاء', plate: '5-00123', yr: 2015 });
});
test('pieces older than twenty minutes, or from another ride, do not count against anyone', () => { const w = world(), r = w.join('طارق'), d = w.driver('ناجي'), go = () => { const { id } = w.do(r, 'ask', { from: w.A, to: w.B }); w.do(d, 'offer', { id, p: 10 }); w.do(r, 'pick', { d }); }; go(); w.do(r, 'msg', { text: '0915' }); w.t += 21 * MIN; A.equal(w.do(r, 'msg', { text: '550' }).err, undefined); });
