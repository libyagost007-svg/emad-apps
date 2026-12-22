package ly.emad.midad.app;

import android.app.Activity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Settings search, like the original: a fixed index of option titles, each pointing at the page that holds it, with search
 *  words in Arabic and English. The pages themselves come first (title + subtitle). A query matches when every word of it is
 *  found in the entry's title, words or page title (letters normalised: hamza forms, ة/ه, ى/ي, tashkeel and tatweel ignored).
 *  Result rows: page icon, option title, and as subtitle the page title (or the page subtitle when the option is the page).
 *  Owner: app. */
final class SettingsIndex {
    private SettingsIndex() { }

    /** Pages in the original's order (their own entries come first in the results). */
    static final String[] PAGE_ORDER = {"app_language", "appearance", "motion", "fonts", "emoji_style", "my_stickers", "languages", "key_order",
            "typing", "bank_apps", "hw_shortcuts", "translate", "gestures", "feedback", "clipboard", "ai", "passwords", "shortcuts", "decorate",
            "dictionary", "sync", "backup", "requests"};

    /** {option title, page id, search words}. */
    static final String[][] OPTIONS = {
            {"جدولة الثيم التلقائي", "appearance", "جدول وقت ساعة ليلي نهاري داكن فاتح تلقائي مظهر theme automatic schedule dark light night day time"},
            {"صورة الخلفية", "appearance", "خلفية صورة background image wallpaper"},
            {"أرقام إنجليزية في خانات الأرقام والأكواد", "languages", "ارقام انجليزية عربية مشرقية خانة كود رمز بطاقة otp digits english arabic numbers field card code"},
            {"مشاركة الثيمات كروابط", "appearance", "رابط روابط ثيم ارسال مشاركة تصميم theme link send share"},
            {"إرفاق صورة الثيم عند المشاركة", "appearance", "صورة ثيم رابط مشاركة واتساب theme picture image share whatsapp"},
            {"إظهار الباركود في الصورة", "appearance", "باركود كيو ار رمز مسح صورة qr code barcode scan"},
            {"إيموجي بالضغط المطوّل على Enter", "emoji_style", "ايموجي زر الادخال انتر ضغط مطول اخيرة enter long press emoji"},
            {"مسافة ذكية مع علامات الترقيم", "typing", "مسافة نقطة فاصلة علامة استفهام ترقيم تلقائي smart punctuation space period comma"},
            {"اقتراحات أثناء الترجمة", "translate", "ترجمة اقتراحات مربع translate suggestions"},
            {"اقتراح الأدوات", "typing", "اقتراح ادوات كلمة اختصار فتح المساعد ai ترجمة حافظة tool suggestion trigger word open"},
            {"إخفاء زر التراجع عن الحذف", "appearance", "رجوع استرجاع استعادة الكلمة المحذوفة النص المحذوف شريط الادوات undo delete restore backspace toolbar"},
            {"عكس اتجاه شريط الأدوات", "appearance", "عكس اتجاه محاذاة الشريط الادوات يمين يسار mirror flip toolbar direction left right"},
            {"اقتراح الأذكار بأسمائها", "typing", "اذكار الصباح المساء النوم دعاء اية الكرسي حصن المسلم athkar adhkar dua"},
            {"اقتراح الإيميلات والروابط والأرقام", "typing", "ايميل بريد رابط روابط ارقام رقم هاتف جوال اقتراح كامل email link url phone number suggest"},
            {"ترجمة فورية بالضغط المطوّل على زر الإدخال", "translate", "ترجمة فورية زر الادخال انتر ارسال ضغط مطول translate instant enter return long press"},
            {"خط أحمر تحت الكلمات الخاطئة", "typing", "تدقيق املائي خط احمر خطا كلمات خاطئة تصحيح spell check red underline misspelled"},
            {"إخفاء الخط تحت الكلمة أثناء كتابتها", "typing", "خط ابيض تحت الكلمة سطر تسطير انستا انستغرام underline composing word line instagram"},
            {"إرجاع كل الإعدادات للافتراضي", "backup", "اعادة تعيين ضبط المصنع الافتراضي حذف الاعدادات ارجاع reset default factory settings"},
            {"الكتابة بالصوت داخل الكيبورد", "typing", "صوت مايك ميكروفون تحويل الكلام الى نص املاء voice typing speech to text mic dictation marmalade"},
            {"الكتابة بالصوت بالذكاء الاصطناعي", "typing", "صوت مايك ذكاء اصطناعي ويسبر جيميني جروك تفريغ تحويل الكلام الى نص لهجات ai whisper groq openai gemini voice typing speech to text transcribe dictation"},
            {"إبقاء الأزرار أثناء الكتابة بالصوت", "typing", "صوت مايك الحروف لا تختفي الازرار ظاهره تعديل النص اثناء الكلام سامسونج keep keys visible voice dictation edit samsung"},
            {"الإيموجي الأخيرة فوق الرموز", "emoji_style", "ايموجي اخيرة مؤخرا رموز ارقام شريط recent emoji symbols page bar"},
            {"زر التشكيل بجانب النقطة", "languages", "تشكيل حركات فتحة ضمة كسرة سكون شدة تنوين زر نقطة tashkeel harakat diacritics marks key"},
            {"إبقاء الاقتراحات والشريط مخفي", "appearance", "اخفاء الشريط الادوات الاقتراحات كلمات مقترحة hide toolbar keep suggestions"},
            {"عرض المسافة", "key_order", "مسافة سبيس عرض الصف السفلي حذف تحريك زر space bar width bottom row move delete"},
            {"ثيم من صورة", "appearance", "ألوان من الصورة الوان تلقائي استخراج تلوين خلفية theme from photo image colors palette auto"},
            {"ثيم من لقطة كيبورد", "appearance", "لقطة شاشة سكرين شوت كيبورد ثيم نسخ ألوان كيبورد اخر screenshot keyboard theme copy colors"},
            {"أزرار زجاجية مضببة", "appearance", "زجاج ضبابي blur glass"},
            {"زجاج سائل", "appearance", "زجاج زجاجي سائل تموج موج ليكويد لانشر glass liquid refraction"},
            {"خلفية شفافة مع بلور", "appearance", "شفاف زجاج زجاجي بلور ايفون ليكويد glass liquid blur transparent see through"},
            {"إضافة كلمات كثيرة", "dictionary", "استيراد كلمات لهجه قاموس chatgpt ذكاء اصطناعي ملف لصق import words dialect"},
            {"الإضاءة", "motion", "توهج موجة ضوء ماء مياه تموج light glow water ripple"},
            {"زر الإيموجي بجانب الاقتراحات", "appearance", "ايموجي شريط اقتراحات emoji button suggestions bar"},
            {"تصحيح اختصارات الإنجليزية", "typing", "اختصارات فاصلة عليا contractions apostrophe cant dont"},
            {"فصل الكلمات الملزوقة", "typing", "ملزوقه مسافه فصل كلمتين joined words split space"},
            {"حركة الزر عند الضغط", "motion", "حركه هزه هز اهتزاز نطه جيلي لفه تكبير press motion shake bounce animation"},
            {"خلفية الأزرار", "appearance", "شكل الازرار key background"},
            {"درجة الانحناء", "appearance", "انحناء دائري زوايا round corners"},
            {"إطار حول الأزرار", "appearance", "حدود اطار outline border"},
            {"زر حذف بحجم زر عادي", "appearance", "حذف مسح صغير delete backspace small"},
            {"المسافة بين الأزرار بالعرض", "appearance", "مسافة مسافات تباعد عرض الازرار المفاتيح الحروف key gap spacing horizontal width"},
            {"أعلى معدل تحديث للشاشة", "motion", "ريفريش ريت معدل التحديث هرتز 90 120 144 سلاسة نعومة refresh rate hz smooth fps"},
            {"تأثير زجاجي على الأزرار", "appearance", "زجاج زجاجي كريستال لمعان لامع حواف حافة مضيئة glass crystal shine edge"},
            {"شفافية الأزرار", "appearance", "شفاف شفافة وضوح الازرار المفاتيح key opacity transparency transparent"},
            {"مسافة زر الحذف عن الحروف", "appearance", "حذف مسح delete gap"},
            {"أزرار ثلاثية الأبعاد (3D)", "appearance", "ثلاثي ابعاد بارز 3d"},
            {"حجم الأحرف", "appearance", "حجم الخط تكبير تصغير الحرف text size font size"},
            {"حجم خاص لكل لغة", "appearance", "حجم الخط الاحرف لغة عربي انجليزي text size font size per language"},
            {"معاينة المفتاح عند الضغط", "motion", "معاينة فقاعة popup preview"},
            {"سرعة ظهور الحرف", "motion", "سرعة فقاعة انبثاق ظهور الحرف بطيء سريع فوري حركة preview popup speed animation fast slow"},
            {"حركة شريط الاختصارات", "motion", "انميشن انيميشن ظهور اختفاء تلاشي ادوات اقتراحات toolbar shortcuts fade animation"},
            {"حركة لوحات الكيبورد", "motion", "انميشن انتقال فتح لوحة الحافظة الايموجي panel transition animation"},
            {"تأثير تبديل اللغة والأرقام", "motion", "انتقال تبديل اللغة الأرقام الرموز السحب انميشن المسافة language numbers symbols space swipe transition animation"},
            {"أشكال تتطاير من الزر", "motion", "حركة تأثير جسيمات قلوب نجوم particles typing effects"},
            {"تلاشي الحروف عند تحريك المؤشر", "motion", "اخفاء حروف تحريك مؤشر مسافة تراك باد cursor trackpad space labels fade"},
            {"إظهار أثر السحب", "motion", "مسار رسم خط الكتابة بالسحب gesture typing trail glide"},
            {"شاشة البداية", "motion", "حركة شعار افتتاح التطبيق سبلاتش splash opening intro"},
            {"الأرقام والرموز على المفاتيح", "appearance", "تلميح hints"},
            {"رموز على الحروف", "appearance", "رموز فوق الحروف سامسونج اختصار الرموز symbols on letters samsung"},
            {"ارتفاع المفاتيح", "appearance", "ارتفاع الكيبورد حجم الكيبورد ارتفاع الازرار تكبير تصغير طول height size resize"},
            {"المسافة بين صفوف المفاتيح", "appearance", "المساحة الفارغة فراغ التباعد بين الصفوف المسافة بين الازرار بالطول row gap vertical spacing"},
            {"الفراغ فوق أول صف", "appearance", "مسافة اعلى الكيبورد فراغ فوق المفاتيح الصف العلوي top padding"},
            {"الفراغ تحت آخر صف", "appearance", "مسافة اسفل الكيبورد فراغ تحت المفاتيح الصف السفلي bottom padding"},
            {"المسافة من أسفل الشاشة", "appearance", "مسافة تحت ملتصق اسفل bottom gap padding"},
            {"مكان زر إخفاء الكيبورد", "appearance", "اخفاء اخفي سهم زر يمين يسار شريط التنقل hide keyboard button arrow left right"},
            {"المسافة من الجوانب", "appearance", "مسافة جانب يمين يسار بادينج هوامش side padding margin"},
            {"انحناء الزاويتين العلويتين", "appearance", "زوايا corners"},
            {"صف الأرقام", "appearance", "ارقام number row digits"},
            {"وضع اليد الواحدة", "appearance", "يد واحدة one hand"},
            {"الكيبورد المقسوم", "appearance", "مقسوم تقسيم نصفين طي تابلت split fold foldable tablet"},
            {"الكيبورد العائم", "appearance", "عائم تحريك نقل floating move"},
            {"إخفاء الشريط", "appearance", "شريط الادوات اخفاء toolbar hide"},
            {"إطار حول أزرار الشريط", "appearance", "شريط الادوات toolbar"},
            {"شريط الأدوات", "appearance", "ازرار الشريط ترجمة حافظة toolbar buttons"},
            {"لوحة اللمس", "appearance", "تحريك المؤشر ماوس فأرة تراك باد سهم trackpad touchpad cursor mouse"},
            {"ترجمة أدق عبر الإنترنت", "translate", "ترجمة جوجل translate google"},
            {"لغات الترجمة بدون إنترنت", "translate", "ترجمة تنزيل لغة لغات حزمة بدون انترنت اوفلاين على الجهاز حذف translate offline download language pack"},
            {"الترجمة", "translate", "ترجمة ترجم مترجم translate translation translator"},
            {"ترجمة الكيبورد عبر الإنترنت", "translate", "ترجمة مباشرة سيرفر جوجل كلاود مفتاح Google Cloud Translation API"},
            {"زر عائم للترجمة عند النسخ", "translate", "ترجمة نسخ منسوخ زر عائم فقاعة translate copy copied floating bubble"},
            {"ترجمة في قائمة تحديد النص", "translate", "ترجمة تحديد قائمة نسخ لصق translate select selection menu"},
            {"الترجمة بالذكاء الاصطناعي", "translate", "ترجمة ذكاء اصطناعي مساعد مفتاح translate ai assistant key"},
            {"خط واحد للعربي والإنجليزي", "fonts", "خط عربي انجليزي منفصل font arabic english"},
            {"الخط العربي", "fonts", "خط font"},
            {"الإيموجي", "emoji_style", "ايموجي نمط ايفون emoji style iphone"},
            {"صفحة إيموجي خاصة", "emoji_style", "ايموجي صفحتي خاصة مفضلة اختياري تصميم صفحة my emoji page favorite custom"},
            {"صفحة لكل فئة", "emoji_style", "ترتيب الايموجي سامسونج صفحات سحب فئات emoji pages samsung swipe categories layout"},
            {"زر ABC", "emoji_style", "ايموجي اخفاء abc emoji button hide"},
            {"زر حذف صغير", "emoji_style", "ايموجي حذف صغير emoji delete small backspace"},
            {"إرسال الإيموجي كملصق بالضغط المطوّل", "emoji_style", "ايموجي ملصق ارسال ضغط مطول emoji sticker send long press"},
            {"ملصقاتي", "my_stickers", "ملصق ملصقات صنع تصميم صورة خلفية رسم كلام دمج ايموجي gif جيف فيديو متحرك sticker maker create video emoji"},
            {"تأثير الدولاب عند التمرير", "motion", "ايموجي دولاب عجلة تمرير انحناء ثلاثي الابعاد حركة emoji wheel drum scroll 3d curve effect"},
            {"سطر الإجراءات السريعة", "appearance", "سطر اختصارات نسخ لصق تحديد الكل حذف الكل تراجع اعادة quick actions row copy paste select all undo redo"},
            {"تكرار الإيموجي", "emoji_style", "ايموجي تكرار ×3 ×5 ×7 emoji repeat"},
            {"اقرأ النص", "appearance", "قراءة صوت نطق تحويل النص الى كلام اقرأ read aloud text to speech tts voice"},
            {"AI Keyboard", "ai", "مساعد الكتابة ذكاء اصطناعي مساعد تصحيح اعادة صياغة ترجمة رد ذكي مفتاح جيميني ai gemini groq openai chatgpt rewrite grammar api key"},
            {"أدوات المساعد", "ai", "ادوات المساعد اخفاء اظهار طلب برومبت تعديل اداة جديدة ai tools prompt hide show custom"},
            {"الاستهلاك", "ai", "استهلاك حد مسموح توكن رموز طلبات المفتاح المجاني usage tokens limit quota rate requests free key"},
            {"ارتفاع الصفوف", "key_order", "ارتفاع طول الصف صفوف اطول اقصر الصف السفلي صف الارقام row height taller shorter bottom row"},
            {"لوحة أرقام بالوضع الأفقي", "languages", "ارقام افقي عرضي حاسبة كمبيوتر يمين numpad number pad landscape right"},
            {"ارتفاع المفاتيح في الوضع الأفقي", "appearance", "ارتفاع الكيبورد بالوضع الافقي افقي عرضي تدوير الشاشة ارتفاع حجم الكيبورد landscape horizontal rotate height"},
            {"تلوين كل الأزرار", "appearance", "تلوين الازرار كلها جميع الازرار تتلون عند الضغط اضاءة انتشار الوان color all keys press light rainbow"},
            {"إعدادات منفصلة للوضع الأفقي", "appearance", "افقي عمودي عرضي طولي تدوير منفصل فصل عائم يد واحدة تقسيم landscape portrait separate floating one hand split"},
            {"أحرف كبيرة", "appearance", "احرف كبيرة تكبير الحروف مسافة بين الازرار ص ض س ش big letters larger keys gap"},
            {"حجم الإيموجي", "emoji_style", "ايموجي حجم تكبير تصغير كبير صغير emoji size bigger smaller"},
            {"لغات الكتابة", "languages", "لغة اضافة كردي فارسي تركي فرنسي الماني روسي بنغالي اوردو بورمي بورمية ميانمار မြန်မာ روماني رومانية language add kurdish persian bengali bangla russian burmese myanmar myanmar3 romanian română"},
            {"تخطيط آيفون", "languages", "ايفون iphone ios layout"},
            {"شريط آيفون تحت الكيبورد", "languages", "ايفون مايك كرة صوت iphone mic globe"},
            {"زر الإيموجي في الصف السفلي", "languages", "ايموجي اخفاء emoji key hide"},
            {"زر تغيير اللغة بدل الإيموجي", "languages", "كرة كرة ارضية لغة تبديل ايموجي رموز ضغط مطول globe language switch emoji symbols"},
            {"أرقام عربية مشرقية (١٢٣)", "languages", "ارقام هندية عربية arabic digits"},
            {"ترتيب الحروف", "languages", "ترتيب الحروف تخطيط فرنسي الماني تركي qwerty azerty qwertz colemak layout french german turkish f keyboard"},
            {"زر تبديل الأرقام في صف الأرقام", "languages", "تبديل تغيير الارقام عربية انجليزية هندية صف الارقام زر switch digits arabic english number row"},
            {"زر ?123 يفتح", "languages", "لوحة ارقام حاسبة آلة حاسبة رموز 123 ٤×٣ 4x3 3x4 هاتف calculator numpad dial pad symbols"},
            {"صفحة الأرقام والرموز الجديدة", "languages", "ارقام رموز صفحة جديدة حاسبة 789 وسط numbers symbols page new layout"},
            {"ترتيب الأزرار", "key_order", "ترتيب نقل حرف رمز اخفاء حذف زر اضافة ضغط مطول تصميم move hide key long press symbols layout صانع الكيبورد سحب ايموجي امر keys cafe maker drag"},
            {"تخطيطات جاهزة", "key_order", "تخطيط ايفون آيفون افتراضي جاهز iphone ios preset layout default"},
            {"العربية 2 (PC)", "key_order", "العربيه 2 سامسونج ايفون بي سي تخطيط حروف arabic 2 pc samsung ios layout"},
            {"الكمبيوتر", "key_order", "كمبيوتر كومبيوتر حاسوب لابتوب ويندوز تخطيط حروف لا ئ pc computer windows desktop layout"},
            {"إظهار الاقتراحات", "typing", "اقتراحات كلمات suggestions"},
            {"معاينة الاقتراحات المقتطعة", "typing", "كلمة طويلة جزئية نص كامل قبل الإدراج شريط suggested word truncated preview"},
            {"تطبيقات البنوك", "bank_apps", "بنك بنوك مصرف الراجحي كيبورد الهاتف تبديل الكيبورد فتح آمن bank banking rajhi switch keyboard safe open"},
            {"التاريخ والوقت", "typing", "تاريخ هجري وقت ساعة اليوم شكل التاريخ date hijri time clock format"},
            {"اختصارات التاريخ والوقت", "typing", "ايقاف اخفاء ضغط مطول تاريخ هجري وقت ت ه و date time shortcut long press off"},
            {"التصحيح التلقائي", "typing", "تصحيح اخطاء املاء autocorrect spelling"},
            {"لغات التصحيح التلقائي", "typing", "تصحيح لغة لغات انجليزي عربي ايقاف تشغيل لكل لغة autocorrect language per english arabic"},
            {"اللهجات العربية", "typing", "لهجة لهجات شامي سوري لبناني مصري خليجي سعودي عراقي عامية قاموس كلمات dialect levantine egyptian gulf saudi iraqi"},
            {"مدقق الهمزات والتاء المربوطة", "typing", "همزة همزات تاء مربوطة ة ه الف مقصورة ى املاء hamza spelling"},
            {"توقع الكلمة التالية", "typing", "توقع الكلمة التالية جمل عبارات prediction next word"},
            {"اقتراح الإيموجي", "typing", "ايموجي emoji"},
            {"الكتابة بخط اليد", "typing", "الكتابة بالقلم رسم نص stylus handwriting pen"},
            {"الكيبورد الخارجي يتبع لغة الكتابة", "typing", "لوحة مفاتيح فعلية خارجية تخطيط عربي إنجليزي بلوتوث physical hardware keyboard layout language"},
            {"العربيزي (فرانكو)", "typing", "فرانكو عربيزي arabizi franco"},
            {"الآلة الحاسبة", "typing", "حساب calculator"},
            {"تعلّم كلماتي", "typing", "تعلم learn"},
            {"الملء التلقائي في الشريط", "typing", "سامسونج باس كلمة مرور كلمات السر حساب ملء تلقائي بطاقات الدفع رقم البطاقة samsung pass password autofill credit card"},
            {"نقطة بمسافتين", "typing", "نقطة مسافة period space"},
            {"i وحدها تصير I", "typing", "حرف كبير تكبير الانجليزية انا capital i uppercase lone i english auto capitalize"},
            {"الأقواس كما تظهر في النص العربي", "typing", "قوس اقواس معكوس مقلوب فتح اغلاق bracket parenthesis mirrored reversed rtl"},
            {"عدسة المؤشر", "gestures", "عدسة زوم تكبير مكبر المؤشر المسافة حروف ايفون magnifier lens zoom cursor loupe space bar iphone"},
            {"تفعيل الاختصارات", "shortcuts", "اختصارات ايقاف تعطيل اطفاء تشغيل مؤقتا بدون حذف shortcuts turn off disable pause text expansion"},
            {"زر الإيموجي مع زر اللغة", "languages", "ايموجي زر اللغة الكرة معا الصف السفلي emoji key globe language both bottom row"},
            {"اللمس الذكي", "typing", "لمس ذكي دقة الضغط اخطاء الحروف الزر المجاور توقع الحرف smart touch tap accuracy key prediction typos neighbour key"},
            {"شريط الأدوات", "appearance", "استخراج نص كاميرا صورة مسح ضوئي قراءة النص من الصورة ocr scan text camera extract text photo"},
            {"دمج اللغات", "languages", "دمج لغات معا كيبورد واحد بدون تبديل انجليزي اسباني الماني اقتراحات multilingual merged languages swiftkey english spanish german one keyboard"},
            {"الكتابة بالسحب", "gestures", "سحب swipe gesture glide"},
            {"الحذف حرفاً حرفاً بعد السحب", "gestures", "سحب تمرير حذف حرف اخير الكلمة كاملة مسح swipe glide delete backspace last letter whole word"},
            {"الحذف بالسحب", "gestures", "حذف سحب delete swipe"},
            {"الحرف أولاً في الضغط المطوّل", "gestures", "ضغط مطول حرف همزة الف ا أ ى ئ رمز مباشر long press letter hamza direct"},
            {"السحب بإصبع واحد", "gestures", "ايماءات اصبع سحب بلاك بيري حذف كلمة one finger swipe gesture blackberry delete word"},
            {"الكلمات المقترحة فوق الأزرار", "gestures", "اقتراحات كلمات فوق المفاتيح سحب لفوق بلاك بيري suggestions over keys flick up blackberry"},
            {"الإدخال الصوتي", "typing", "صوت مايك ميكروفون كتابة بالصوت قوقل جوجل سامسونج voice mic google samsung dictation"},
            {"حجم الشريط", "appearance", "حجم شريط الادوات صغير كبير تصغير تكبير ارتفاع toolbar bar size height small big"},
            {"أزرار الشريط", "appearance", "شريط الادوات ازرار اخفاء اخفي حذف ادوات مخفية hide remove tools toolbar buttons"},
            {"شكل أزرار الشريط", "appearance", "شريط الادوات ازرار شكل دائرية مربعة لون toolbar buttons shape round"},
            {"صف الإيموجي", "emoji_style", "صف ايموجي الاكثر استخداما المفضلة اختياري نصف top row favorite emoji"},
            {"دمج حرف معه", "key_order", "دمج حرفين زر واحد و ؤ merge letters one key"},
            {"رموز التحقق من الرسائل", "typing", "رمز تحقق رسائل sms otp كود code verification إذن السماح مرة واحدة"},
            {"عدد الاقتراحات", "typing", "اقتراحات 3 5 7 9 20 تمرير اكثر suggestions count more"},
            {"لون الاقتراحات", "typing", "لون كلمات اسود اسود داكن ثيم suggestions text color"},
            {"لون الاقتراحات المميّزة", "typing", "لون تصحيح اختصار تمييز highlight suggestions color"},
            {"حجم خط الاقتراحات", "typing", "تكبير تصغير خط كلمات suggestions font size"},
            {"تحسين تباين الاقتراحات", "typing", "وضوح لون قراءة الاقتراحات contrast readability suggestions"},
            {"الإخفاء مع لوحة مفاتيح فعلية", "typing", "لوحة مفاتيح فعلية خارجية بلوتوث اخفاء لابتوب كمبيوتر محاكي الشريط فقط اقتراحات physical hardware keyboard bluetooth hide laptop emulator bar only suggestions"},
            {"اختصارات الكيبورد الخارجي", "hw_shortcuts", "اختصارات لوحة مفاتيح فعلية خارجية بلوتوث مايك املاء alt d ctrl usb physical hardware keyboard shortcuts bluetooth dictation"},
            {"أرقام على حروف الصف الأول", "appearance", "ارقام الحروف اخفاء حذف تكرار digits letters hide number hints"},
            {"استيراد اختصارات", "shortcuts", "استيراد اختصارات سامسونج جيبورد قاموس import shortcuts samsung gboard dictionary"},
            {"الحذف السريع", "gestures", "حذف سريع كلمات ضغط مطول fast delete words hold backspace"},
            {"مدة الضغط المطوّل", "gestures", "ضغط مطول long press delay"},
            {"الاهتزاز", "feedback", "هزاز اهتزاز vibration haptic"},
            {"مدة الاهتزاز", "feedback", "اهتزاز مدة vibration duration"},
            {"متى يهتز", "feedback", "اهتزاز صامت دائما silent vibration always"},
            {"صوت عند الضغط", "feedback", "صوت sound click"},
            {"اختيار مِداد للملء التلقائي", "passwords", "ملء تلقائي تعبئة تلقائية خدمة الملء كلمات المرور autofill service passwords samsung pass google"},
            {"اقتراح الحسابات وبطاقات الدفع", "passwords", "خزنة كلمات المرور كلمة سر حسابات آيبان هوية عنوان بصمة بطاقات الدفع تاريخ الانتهاء vault password passwords iban id fingerprint samsung pass credit card"},
            {"حفظ سجل الحافظة", "clipboard", "حافظة نسخ لصق clipboard copy paste"},
            {"تفعيل مجلدات الحافظة", "clipboard", "حافظة تنظيم مجلدات clipboard folders organize"},
            {"قوالب الرد", "shortcuts", "قالب متغير اختصار نصي template reply placeholder"},
            {"تحديد الكلمة", "appearance", "نسخ قص كلمة مؤشر سطر الاجراءات السريعة select copy cut word cursor"},
            {"فصل المثبّتة عن الأحدث", "clipboard", "حافظة مثبت اقسام الاحدث clipboard pinned recent sections"},
            {"ترتيب المقاطع", "clipboard", "حافظة ترتيب الاحدث الاقدم clipboard order newest oldest"},
            {"نسخ لقطات الشاشة", "clipboard", "لقطة شاشة سكرين شوت screenshot"},
            {"عرض آخر نص منسوخ", "clipboard", "منسوخ لصق الشريط كامل جزئي جيبورد paste toolbar full gboard"},
            {"تأكيد قبل مسح الحافظة", "clipboard", "حذف مسح الحافظة بالغلط تأكيد clear clipboard confirm"},
            {"الاختصارات", "shortcuts", "اختصار عبارات shortcuts text expander"},
            {"الزخرفة", "decorate", "زخرفة خطوط مزخرفة fancy decoration"},
            {"القاموس الشخصي", "dictionary", "قاموس كلمات حذف كلمة dictionary words"},
            {"مزامنة الأجهزة", "sync", "مزامنة جوجل درايف جهاز اخر نقل الثيم والاعدادات sync drive devices"},
            {"الطلبات والاقتراحات", "requests", "طلب ميزة بلاغ مشكلة اقتراح شكوى تواصل دعم مراسلة المطور feature request bug report problem suggestion feedback support contact"},
            {"النسخ الاحتياطي", "backup", "نسخ احتياطي استعادة backup restore"},
            {"لغة التطبيق", "app_language", "لغة الواجهة app language"},
    };

    static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toLowerCase().toCharArray()) {
            if ((ch >= '\u064B' && ch <= '\u065F') || ch == '\u0670' || ch == '\u0640') continue;
            switch (ch) {
                case 'أ': case 'إ': case 'آ': case 'ٱ': ch = 'ا'; break;
                case 'ة': ch = 'ه'; break;
                case 'ى': ch = 'ي'; break;
                case 'ؤ': ch = 'و'; break;
                case 'ئ': ch = 'ي'; break;
                case '\u2019': ch = '\''; break;
                default:
            }
            b.append(ch);
        }
        return b.toString();
    }

    /** Subtitle of a page in the settings tree (the language name for «لغة التطبيق»). */
    static String pageSub(Activity a, String id) {
        if ("app_language".equals(id)) return a instanceof MainActivity ? SettingsTab.langName(a) : "";
        if ("ai".equals(id)) return "صحّح وأعد الصياغة وترجم بمفتاح ذكاء اصطناعي مجاني منك";
        for (Object[] g : AppPages.GROUPS) for (String[] r : (String[][]) g[1]) if (r[0].equals(id)) return r[2];
        return "";
    }

    static String pageTitle(String id) {
        if ("app_language".equals(id)) return "لغة التطبيق";
        if ("ai".equals(id)) return "AI Keyboard";
        return Pages.title(id);
    }

    /** Entries: {title, subtitle shown under it, page id, normalised haystack}. */
    static synchronized List<String[]> entries(Activity a) {
        List<String[]> out = new ArrayList<>();
        for (String id : PAGE_ORDER) {
            String t = pageTitle(id), sub = pageSub(a, id);
            out.add(new String[]{t, sub, id, norm(t + " " + sub + " " + t)});
        }
        for (String[] o : OPTIONS) {
            String pt = pageTitle(o[1]);
            String sub = o[0].equals(pt) ? pageSub(a, o[1]) : pt;
            out.add(new String[]{o[0], sub, o[1], norm(o[0] + " " + o[2] + " " + pt)});
        }
        return out;
    }

    static List<String[]> search(Activity a, String q) {
        List<String[]> res = new ArrayList<>();
        String n = norm(q.trim());
        if (n.isEmpty()) return res;
        String[] tokens = n.split("\\s+");
        Set<String> seen = new HashSet<>();
        for (String[] e : entries(a)) {
            boolean all = true;
            for (String t : tokens) if (!t.isEmpty() && !e[3].contains(t)) { all = false; break; }
            if (!all || !seen.add(e[0] + "|" + e[2])) continue;
            res.add(e);
        }
        return res;
    }
}
