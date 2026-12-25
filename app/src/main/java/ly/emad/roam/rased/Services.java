package ly.emad.roam.rased;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * خدمات ليبيانا والمدار بأكوادها وأرقامها، من مواقعهم الرسمية بس (libyana.ly و almadar.ly و customercare.almadar.ly، 23 ديسمبر 2026)، واللي ما لقيناهش فيهم معلّم unsure.
 * كل خدمة: استعلام (يقرا بس)، ولا فيه فلوس (يشترك، يشري، يحوّل، يشحن)، ولا يغيّر (مجاني بس يغيّر في الخط ولا يوصل لحد ثاني).
 * اللي مش استعلام ما ينبعتش إلا بعد شاشة تأكيد.
 * الخانات: NUMBER رقم هاتف، AMOUNT_DH قيمة بالدينار تنبعت بالدرهم (×1000)، PRICE سعر باقة بالدينار، PIN رقم كرت.
 * مش داخلين: *626# ماكس (صفحتها انشالت)، *020# (عرض يوم واحد في 2024)، أرقام «الدفع عبر رصيد ليبيانا» (تدفع من موقع الخدمة نفسها)،
 * وتنبيهات المصارف (الاشتراك من فرع المصرف).
 */
final class Services {
    private Services() { }

    static final int INQ = 0, MONEY = 1, ACT = 2;
    static final int USSD = 0, CALL = 1, SMS = 2, CHARGE = 3;
    static final int G_INQ = 0, G_NET = 1, G_OFFER = 2, G_BAL = 3, G_CMD = 4, G_SMS = 5;
    static final String[] GROUPS = {"استعلام", "إنترنت وباقات", "عروض", "رصيد وتحويل", "أوامر", "خدمات برسالة"};

    static final class Svc {
        final int op, group, kind, form;
        final String name, code, note;
        String smsTo = "", smsBody = "";
        /** ما لقيناهش في موقع الشركة: يبان «غير مؤكد» وما ينبعتش إلا بتأكيد. */
        boolean unsure;

        Svc(int op, int group, String name, String code, int kind, int form, String note) {
            this.op = op; this.group = group; this.name = name; this.code = code; this.kind = kind; this.form = form; this.note = note == null ? "" : note;
        }

        /** يلزمه تأكيد: فيه فلوس ولا يغيّر حاجة. */
        boolean money() { return kind != INQ; }

        String badge() { return unsure ? "غير مؤكد" : kind == INQ ? "استعلام" : kind == MONEY ? "مدفوع" : "تغيير"; }

        /** الخانات اللي لازم تتعبى قبل ما ينبعت (بالترتيب اللي في الكود). */
        List<String> fields() {
            List<String> out = new ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("NUMBER|AMOUNT_DH|PRICE|PIN").matcher(code);
            while (m.find()) out.add(m.group());
            return out;
        }

        String key() { return op + ":" + code + ":" + smsTo + ":" + smsBody + ":" + name; }
    }

    private static final List<Svc> ALL = new ArrayList<>();

    private static Svc add(int op, int g, String name, String code, int kind, int form, String note) {
        Svc s = new Svc(op, g, name, code, kind, form, note);
        ALL.add(s);
        return s;
    }

    /** رسالة: body فاضي = الموقع ما كتبش النص، وانت تكتبه. */
    private static Svc sms(int op, int g, String name, String to, String body, int kind, String note) {
        Svc s = add(op, g, name, "SMS", kind, SMS, note);
        s.smsTo = to; s.smsBody = body == null ? "" : body;
        return s;
    }

    private static void call(int op, int g, String name, String number, int kind, String note) {
        add(op, g, name, number, kind, CALL, note);
    }

    static {
        int L = Codes.LIBYANA, M = Codes.MADAR;
        int I = G_INQ, N = G_NET, O = G_OFFER, B = G_BAL, C = G_CMD, S = G_SMS;

        // ================================================================ ليبيانا (libyana.ly)
        add(L, I, "الرصيد والصلاحية", "*121#", INQ, USSD, "قائمة: الرصيد والصلاحية، الإنترنت، خدمات أخرى، اللغة");
        add(L, I, "باقاتي وحصتها", "*222#", INQ, USSD, "الحصة المتبقية: نت للكل، الصدارة، نت بلس، طالب+، قسطها");
        add(L, I, "كل الباقات المشترك فيها", "*222*1#", INQ, USSD, null);
        add(L, I, "باقات نت بلس وستارز بلاي سبورت", "*222*4#", INQ, USSD, "يعرض كل باقاتك أيضًا");
        add(L, I, "الدقائق والرسائل والرصيد الإضافي", "*131#", INQ, USSD, null);
        add(L, I, "نقاطي", "*303#", INQ, USSD, "قائمة: رصيد النقاط، الباقات المتاحة، الاستبدال");
        add(L, I, "حالة تحويل كل المكالمات", "*#21#", INQ, USSD, null);
        add(L, I, "حالة التحويل عندما يكون الخط مقفلًا", "*#62#", INQ, USSD, null);
        add(L, I, "حالة التحويل عندما يكون الخط مشغولًا", "*#67#", INQ, USSD, null);
        add(L, I, "حالة التحويل عند عدم الرد", "*#61#", INQ, USSD, null);
        add(L, I, "حالة التحويل عند تعذّر الوصول إلى الخط", "*#004#", INQ, USSD, null);
        add(L, I, "حالة انتظار المكالمات", "*#43#", INQ, USSD, null);
        // من فيديو 25 ديسمبر، وما لقيناهمش في libyana.ly
        add(L, I, "رقمك ورصيدك", "*121*1*1#", INQ, USSD, "لم يذكره موقع ليبيانا").unsure = true;
        sms(L, I, "هل تدعم الشريحة 4G؟", "130", "4", INQ, "لم يذكره موقع ليبيانا، والتكلفة غير معلومة").unsure = true;
        call(L, I, "مركز التواصل", "150", INQ, "مجاني");
        call(L, I, "الخدمة الصوتية", "121", INQ, "1 ثم 1 للشحن بالبطاقة");

        add(L, N, "الاشتراك في باقات الإنترنت", "*555#", MONEY, USSD, "نت للكل، لامحدودة، طالب+، نتواصل، اكسترا");
        add(L, N, "اشتراك مباشر بسعر الباقة", "*777*PRICE#", MONEY, USSD, "اكتب سعر باقة نت للكل بالدينار");
        add(L, N, "نت للصبح (من 3 إلى 10 صباحًا)", "*555*2#", MONEY, USSD, "يومي 1 و2، أسبوعي 10 و20، شهري 30 و40 د.ل");
        add(L, N, "نت للكل اكسترا", "*555*4#", MONEY, USSD, "سوشيال وستريم، تحتاج إلى باقة أساسية (يذكر الموقع *555# أيضًا)");
        add(L, N, "نت بلس (المودم)", "*234#", MONEY, USSD, null);
        add(L, N, "باقات خط نتواصل", "*121*2#", MONEY, USSD, null);
        add(L, N, "إنترنت التجوال", "*444#", MONEY, USSD, "تونس وتركيا ومصر: اشتراك أو حصة");

        add(L, O, "عروض انتو الصدارة", "*555*5#", MONEY, USSD, "30 يوم: 30، 40، 75، 150 د.ل");
        add(L, O, "نت وديدة (هدية لرقم آخر)", "*555*3#", MONEY, USSD, null);
        add(L, O, "ماتوقفش (طوارئ)", "*505#", MONEY, USSD, "1، 2، 4 د.ل");
        add(L, O, "ستارز بلاي", "*141#", MONEY, USSD, "Ultimate أو SPORTS");
        add(L, O, "استبدال النقاط بباقة", "*303#", ACT, USSD, "من قائمة نقاطي");

        add(L, B, "شحن بطاقة", "120PIN", MONEY, CHARGE, "120 والرقم السري ثم اتصال");
        add(L, B, "تحويل رصيد", "*122*NUMBER*AMOUNT_DH#", MONEY, USSD, "من 1 إلى 50 د.ل، والرسوم 50 درهمًا");
        add(L, B, "سلفني", "*121*1*6#", MONEY, USSD, "تُخصم مع الشحن التالي");
        add(L, B, "تمديد الصلاحية", "*121*1*5#", MONEY, USSD, "18 شهرًا 40، 24 شهرًا 50، 36 شهرًا 75 د.ل");
        add(L, B, "خالص (عداد الكهرباء)", "*200#", MONEY, USSD, "13 و23 د.ل");

        add(L, C, "كلمني", "*135*NUMBER#", ACT, USSD, "مجاني: يصله طلب ليتصل بك");
        add(L, C, "على حسابك", "*125*NUMBER#", ACT, USSD, "المكالمة على حساب من تتصل به، 0.06 د.ل للدقيقة");
        call(L, C, "على حسابك (القائمة الصوتية)", "125", MONEY, "0.06 د.ل للدقيقة");
        add(L, C, "كلمة سر جديدة للخدمة الصوتية", "*126#", ACT, USSD, null);
        add(L, C, "كلمة سر جديدة لرابط الخدمة", "*127#", ACT, USSD, null);
        add(L, C, "تحويل كل المكالمات إلى رقم", "*21*NUMBER#", MONEY, USSD, "0.06 د.ل للدقيقة");
        add(L, C, "تحويل عندما يكون الخط مقفلًا", "*62*NUMBER#", MONEY, USSD, "0.09 د.ل للدقيقة");
        add(L, C, "تحويل عندما يكون الخط مشغولًا", "*67*NUMBER#", MONEY, USSD, "0.09 د.ل للدقيقة");
        add(L, C, "تحويل عند عدم الرد", "*61*NUMBER#", MONEY, USSD, null);
        add(L, C, "تحويل عند تعذّر الوصول إلى الخط", "*004*NUMBER#", MONEY, USSD, null);
        add(L, C, "إلغاء تحويل كل المكالمات", "#21#", ACT, USSD, null);
        add(L, C, "إلغاء كل التحويلات", "##21#", ACT, USSD, null);
        add(L, C, "تشغيل انتظار المكالمات", "*43#", ACT, USSD, "مجاني");
        add(L, C, "إيقاف انتظار المكالمات", "#43#", ACT, USSD, "مجاني");
        add(L, C, "تفعيل تنبيه المكالمات الفائتة", "*121*3*3*1*1*1*#", MONEY, USSD, "0.050 د.ل");
        add(L, C, "قائمة تنبيه المكالمات الفائتة", "*121*3*3#", MONEY, USSD, "0.050 د.ل");
        // libyana.ly/missed-calls-alert: تحت 1 نوعا التنبيه، وتحت 2 «أنا متاح الآن»
        add(L, C, "نوع تنبيه المكالمات الفائتة", "*121*3*3*1#", MONEY, USSD, "عند إغلاق الخط، أو إغلاقه وانشغاله، 0.050 د.ل");
        add(L, C, "أنا متاح الآن", "*121*3*3*2#", MONEY, USSD, "رسالة لمن اتصل بك بأن خطك عاد متاحًا، 0.050 د.ل");
        sms(L, C, "إلغاء تنبيه المكالمات الفائتة", "133", "0", ACT, null);
        add(L, C, "تفعيل VoLTE", "*121*3*5#", ACT, USSD, "مجاني للأجهزة المدعومة");
        call(L, C, "اشتراك البريد الصوتي", "123", MONEY, "1 للاشتراك، 0.06 د.ل للدقيقة");
        sms(L, C, "إلغاء البريد الصوتي", "123", "0", ACT, null);
        add(L, C, "تحديث البيانات والرقم الوطني", "*700#", ACT, USSD, null);
        call(L, C, "هلابيانا (رنات الانتظار)", "128", MONEY, "اشتراك أسبوعي");

        sms(L, S, "أنغامي يومي", "10700", "1", MONEY, "0.750 د.ل");
        sms(L, S, "أنغامي أسبوعي", "10700", "2", MONEY, "5 د.ل");
        sms(L, S, "أنغامي شهري", "10700", "3", MONEY, "15 د.ل");
        sms(L, S, "إلغاء أنغامي", "10700", "0", ACT, null);
        sms(L, S, "WATCH IT شهري", "96741", "1", MONEY, "40 د.ل");
        sms(L, S, "إلغاء WATCH IT", "96741", "0", ACT, null);
        sms(L, S, "إسلامي يومي", "10800", "1", MONEY, "0.300 د.ل");
        sms(L, S, "إسلامي أسبوعي", "10800", "2", MONEY, "3 د.ل");
        sms(L, S, "إسلامي شهري", "10800", "3", MONEY, "7.500 د.ل");
        sms(L, S, "إلغاء إسلامي", "10800", "0", ACT, null);
        sms(L, S, "للسيدات فقط", "22022", "1", MONEY, "0.250 د.ل، أول يوم مجاني");
        sms(L, S, "إلغاء للسيدات فقط", "22022", "0", ACT, null);
        sms(L, S, "بكم (أسعار السوق)", "16017", "1", MONEY, "3 أيام مجانًا ثم 0.250 د.ل في اليوم");
        sms(L, S, "إلغاء بكم", "16017", "0", ACT, null);
        sms(L, S, "اعرف أكثر اربح أكثر", "22222", "1", MONEY, "0.250 د.ل في اليوم");
        sms(L, S, "إلغاء اعرف أكثر", "22222", "0", ACT, null);
        sms(L, S, "سعر الدولار", "80350", "USD", MONEY, "0.50 د.ل للرسالة، والعنوان في الموقع 50350");
        sms(L, S, "سعر اليورو", "80350", "EUR", MONEY, "0.50 د.ل");
        sms(L, S, "سعر الذهب", "80350", "GOLD", MONEY, "0.50 د.ل");
        sms(L, S, "اسمك في دعاء", "77166", "", MONEY, "اكتب اسمك، 0.750 د.ل");
        sms(L, S, "الاستعلام عن رقم مميز", "57777", "", MONEY, "اكتب الرقم 092 أو 094، 0.5 د.ل");
        sms(L, S, "الاشتراك في طالب+", "808", "", MONEY, "رقم القيد*رمز الجامعة، جامعة طرابلس، 0.05 د.ل");
        sms(L, S, "قبول دعوة فاميليا", "707", "", ACT, "رقم صاحب الباقة و#1");
        String[][] vas = {
                {"14014", "فريق الجبل"}, {"13113", "الليبية الدولية"}, {"13013", "الليبية الدولية 2"}, {"25125", "الأيقونة"},
                {"12012", "نبضة"}, {"10111", "فرست نت"}, {"75071", "الإذاعة الصحية"}, {"15500", "ميزا"},
                {"91092", "تلفزيون السلام"}, {"45103", "راديو إجدابيا"}, {"33322", "نصائح منزلية"},
                {"93333", "ليبيا الأولى سحوبات"}, {"73333", "ليبيا الأولى إهداءات"}, {"99400", "تلفزيون الوسط"},
                {"90700", "تلفزيون الوسط 2"}, {"80800", "راديو الشبابية"}, {"61061", "راديو التضامن"}, {"96196", "راديو Ly"},
                {"99123", "الموازنة"}, {"55055", "طيران البراق"}, {"14000", "بنكي"}, {"30130", "ترجملي"},
                {"60400", "الرسائل الجاهزة"}, {"16012", "بيانات المستهلكين"}, {"95095", "راديو المدينة"},
                {"80680", "راديو ليبيا FM"}, {"80280", "راديو وعد"}, {"60360", "راديو أوال"}, {"58058", "راديو الشروق"},
                {"77123", "زيّن اسمك في بيت شعر"}, {"61001", "راديو ليبيانا هيتس"}, {"70170", "راديو المدينة 2"},
                {"95096", "راديو جوك"}, {"13434", "الريادة"},
        };
        for (String[] v : vas) sms(L, S, v[1], v[0], "", MONEY, "لم يذكر الموقع نص الاشتراك، فاكتبه بنفسك");

        // ================================================================ المدار (almadar.ly و customercare.almadar.ly)
        add(M, I, "الرصيد", "*111#", INQ, USSD, "الرصيد والدين");
        add(M, I, "قائمة الإنترنت", "*000#", INQ, USSD, "اختر 0: الحصة الحالية");
        add(M, I, "الخدمة الذاتية", "*140#", INQ, USSD, "4 الرصيد ثم 2 قيمة الرصيد");
        add(M, I, "تفاصيل نت مايتمش", "*999*0#", INQ, USSD, null);
        add(M, I, "دعم 4G و5G وeSIM", "*444#", INQ, USSD, "الشريحة والجهاز والمكان");
        add(M, I, "صلاحية بطاقة قبل الكشط", "*142#", INQ, USSD, "بالرقم التسلسلي");
        add(M, I, "قيمة الفاتورة", "*170#", INQ, USSD, null);
        add(M, I, "كل الأكواد برسالة", "*091#", INQ, USSD, null);
        add(M, I, "ألو ليبيا (الاستعلام)", "*777#", INQ, USSD, "قائمة: الاستعلام عن الحالي");
        call(M, I, "الخدمة الصوتية", "120", INQ, "مجاني: 2 للرصيد");
        call(M, I, "الرصيد بمكالمة", "1214", INQ, null);
        call(M, I, "خدمة المشتركين", "1213", INQ, "مجاني، لا يعمل أثناء التجوال");
        call(M, I, "خدمة المشتركين 2", "1211", INQ, null);
        sms(M, I, "مساعد المدار (العروض والباقات)", "122", "000", INQ, "مجاني، ويُرد برقم الخيار");

        add(M, N, "الاشتراك في باقات الإنترنت", "*000#", MONEY, USSD, "شهرية، VoLTE، إيليت، الساعة، سوشيال، 4G، 5G، بجوك، نت لغيرك");
        add(M, N, "باقة ساعة", "*000*1*4*1#", MONEY, USSD, "2 د.ل، حصة غير محدودة");
        add(M, N, "باقة ساعتين", "*000*1*4*2#", MONEY, USSD, "3 د.ل");
        add(M, N, "حصتي معاك (باقة العائلة)", "*001#", MONEY, USSD, "90، 120، 160، 250 د.ل");
        add(M, N, "إنترنت التجوال المحلي", "*606#", MONEY, USSD, null);
        sms(M, N, "إعدادات الإنترنت", "8888", "1", ACT, "مجاني");

        add(M, O, "قائمة العروض", "*999#", MONEY, USSD, "نت مايتمش، ما تحسبهاش، صبّح، الهدية");
        add(M, O, "المدار سكور", "*888#", MONEY, USSD, "النقاط: 10 نقاط بدينار");
        add(M, O, "ألو ليبيا (من الخارج)", "*777#", MONEY, USSD, "10، 30، 50، 80 د.ل");

        add(M, B, "شحن بطاقة", "*112*PIN#", MONEY, CHARGE, null);
        add(M, B, "عبي لغيرك", "*140*4*4#", MONEY, USSD, "رقمه والرقم السري للبطاقة");
        add(M, B, "الشحن أثناء التجوال", "*140*4#", MONEY, USSD, null);
        add(M, B, "تحويل رصيد", "*140#", MONEY, USSD, "4 الرصيد ثم 1 تحويل، أقصى تحويل 20 د.ل");
        add(M, B, "رصيد في وقته", "*140*5#", MONEY, USSD, "سلفة 1، 3، 5 د.ل لمدة 48 ساعة");
        add(M, B, "مني ليك (للفوترة)", "*313#", MONEY, USSD, "5 أو 10 د.ل");
        add(M, B, "سداد (المحفظة)", "*666#", MONEY, USSD, null);
        call(M, B, "مركز سداد", "1216", INQ, "مجاني");

        add(M, C, "تحويل المكالمات للبريد الصوتي", "*21*122#", ACT, USSD, null);
        add(M, C, "إلغاء تحويل كل المكالمات", "#21#", ACT, USSD, null);
        add(M, C, "البريد الصوتي عند عدم الرد", "*61*122#", ACT, USSD, null);
        add(M, C, "إلغاء التحويل عند عدم الرد", "#61#", ACT, USSD, null);
        add(M, C, "البريد الصوتي عندما يكون الخط مشغولًا", "*67*122#", ACT, USSD, null);
        add(M, C, "إلغاء التحويل عند انشغال الخط", "#67#", ACT, USSD, null);
        add(M, C, "البريد الصوتي عندما يكون الخط مقفلًا", "*62*122#", ACT, USSD, null);
        add(M, C, "إلغاء التحويل عند قفل الخط", "#62#", ACT, USSD, null);
        add(M, C, "تحويل كل المكالمات إلى رقم", "*21*NUMBER#", MONEY, USSD, null);
        call(M, C, "الاستماع للبريد الصوتي", "123", MONEY, "100 درهم للدقيقة");
        add(M, C, "رنات", "*128#", MONEY, USSD, "0.5 د.ل في الأسبوع");
        add(M, C, "ريح بالك (منع المتصلين)", "*149#", MONEY, USSD, "شهر 5، 3 أشهر 12، 6 أشهر 25 د.ل");
        add(M, C, "فعّل شفرتك", "*180#", MONEY, USSD, "10 د.ل");
        add(M, C, "ربط الرقم الوطني", "*700#", ACT, USSD, null);
        add(M, C, "بنك الدم", "*191#", ACT, USSD, "مجاني");

        sms(M, S, "بالتفصيل", "95100", "A", MONEY, "1 د.ل في الشهر بعد شهر مجاني");
        sms(M, S, "إلغاء بالتفصيل", "95100", "D", ACT, null);
        sms(M, S, "المكالمات الفائتة", "126", "1", MONEY, "500 درهم في الأسبوع");
    }

    static List<Svc> of(int op, int group) {
        List<Svc> out = new ArrayList<>();
        for (Svc s : ALL) if (s.op == op && (group < 0 || s.group == group)) out.add(s);
        return out;
    }

    /** خدمة بالكود اللي انكتب (للكود المكتوب باليد). */
    static Svc byCode(int op, String code) {
        Svc inq = null;
        for (Svc s : ALL) if (s.op == op && s.code.equals(code)) { if (s.money()) return s; inq = s; }
        return inq;
    }

    // ------------------------------------------------------------------ الخانات
    static String fieldLabel(String f) {
        switch (f) {
            case "NUMBER": return "الرقم";
            case "AMOUNT_DH": return "القيمة بالدينار";
            case "PRICE": return "سعر الباقة بالدينار";
            case "PIN": return "الرقم السري للبطاقة";
            default: return f;
        }
    }

    /** null لو القيمة صحيحة، ولا سبب الرفض. */
    static String check(String f, String v) {
        String d = v == null ? "" : Parser.digits(v).replaceAll("[\\s\\-]", "");
        switch (f) {
            case "NUMBER":
                if (!d.matches("(\\+?218|00218)?0?9[1-5]\\d{7}")) return "اكتب رقمًا ليبيًا صحيحًا (09x و7 أرقام)";
                return null;
            case "AMOUNT_DH": {
                if (!d.matches("\\d+(\\.\\d{1,3})?")) return "اكتب القيمة بالدينار";
                double x = Double.parseDouble(d);
                if (x < 1 || x > 50) return "التحويل من 1 إلى 50 د.ل";
                return null;
            }
            case "PRICE":
                return d.matches("\\d{1,3}") && Integer.parseInt(d) > 0 ? null : "اكتب سعر الباقة بالدينار";
            case "PIN":
                return d.matches("\\d{13}") ? null : "الرقم السري 13 رقمًا";
            default:
                return null;
        }
    }

    /** يعبّي الكود: الرقم بصيغة 09x، والقيمة بالدرهم. */
    static String fill(String code, Map<String, String> v) {
        String out = code;
        for (Map.Entry<String, String> e : v.entrySet()) {
            String d = Parser.digits(e.getValue()).replaceAll("[\\s\\-]", "");
            String put;
            switch (e.getKey()) {
                case "NUMBER": put = local(d); break;
                case "AMOUNT_DH": put = String.valueOf(Math.round(Double.parseDouble(d) * 1000)); break;
                default: put = d;
            }
            out = out.replace(e.getKey(), put);
        }
        return out;
    }

    static String local(String d) {
        if (d.startsWith("+")) d = d.substring(1);
        if (d.startsWith("00218")) d = d.substring(5);
        if (d.startsWith("218")) d = d.substring(3);
        if (!d.startsWith("0")) d = "0" + d;
        return d;
    }

    /** كود مكتوب باليد: USSD بس (* ولا # في الأول، # في الآخر). */
    static boolean validTyped(String code) {
        if (code == null) return false;
        String c = Parser.digits(code).trim();
        return c.matches("[*#]{1,2}[0-9*#]*\\d[0-9*]*#");
    }

    // ------------------------------------------------------------------ الجلسة
    private static final String[] MONEY_CUE = {"د.ل", "دينار", "درهم", "LYD", "تأكيد", "للتأكيد", "اشتراك", "اشترك", "تفعيل",
            "تحويل", "شراء", "خصم", "سيتم", "بسعر", "بقيمة", "سعر", "تجديد", "إلغاء الاشتراك", "confirm", "subscribe", "price"};

    /** الرد فيه سعر ولا طلب تأكيد ولا اشتراك؟ */
    static boolean moneyCue(String reply) {
        if (reply == null) return false;
        String s = Parser.digits(reply).toLowerCase(Locale.ROOT);
        for (String w : MONEY_CUE) if (s.contains(w.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** قائمة للاستفسار بس (زي *222#: «للاستفسار عن: 1.نت للكل…»)، ولا خيار فيها فيه فلوس. */
    static boolean inquiryMenu(String reply) {
        if (reply == null) return false;
        String s = Parser.digits(reply);
        List<Menu.Opt> opts = Menu.options(s);
        if (opts.size() < 2) return false;
        String head = s.split("\n")[0];
        boolean ask = head.contains("استفسار") || head.contains("استعلام") || head.contains("للاستعلام") || head.toLowerCase(Locale.ROOT).contains("inquiry");
        if (!ask) return false;
        for (Menu.Opt o : opts) if (Menu.blocked(o.label)) return false;
        return !moneyCue(s.replace(head, ""));
    }

    /**
     * يلزم شاشة تأكيد قبل ما نبعتوا هالخطوة؟
     * firstStep: أول كود في الجلسة. label: اسم الخيار المختار (لو فيه). reply: رد الشركة اللي اخترنا منه.
     */
    static boolean needsConfirm(Svc svc, boolean firstStep, String label, String reply) {
        if (svc == null) return true;                                   // كود مش معروف عندنا
        if (svc.money() || svc.unsure) return true;
        if (firstStep) return false;
        if (label != null && Menu.blocked(label)) return true;
        return moneyCue(reply) && !inquiryMenu(reply);
    }

    /** السعر كما قالته الشركة («10 د.ل»)، ولا null. */
    static String priceIn(String text) {
        if (text == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(د\\s*\\.?\\s*ل|دينار|درهم|LYD)").matcher(Parser.digits(text));
        return m.find() ? m.group(1) + " " + m.group(2) : null;
    }

    /** باقة مش مشترك فيها: «لا يوجد لديك اشتراك»، «غير مشترك»… */
    static boolean notSubscribed(String reply) {
        if (reply == null) return true;
        String s = Parser.digits(reply);
        return s.matches("(?s).*(لا يوجد|لايوجد|غير مشترك|لست مشترك|ليس لديك|لا تملك|ما عندك|not subscribed|no active|no bundle).*");
    }

    private static final java.util.regex.Pattern NO_NET = java.util.regex.Pattern.compile(
            "(ليس (لديك|لديكم|لك|عندك)|لا ?يوجد|لا توجد|لا (تملك|تمتلك)|ما (عندك|عندكش|فيش)|لم (تشترك|يتم الاشتراك)|غير مشترك|لست مشترك)"
            + "|not subscribed|(do not|don t|no) (have )?(an |any )?(active |current |valid )*(internet |data )?(subscription|bundle|package|plan)");
    private static final java.util.regex.Pattern NET_WORD = java.util.regex.Pattern.compile("اشتراك|مشترك|تشترك|باقه|باقات|حصه|subscri|bundle|package|plan");
    private static final java.util.regex.Pattern NOT_ANSWER = java.util.regex.Pattern.compile("كاف|كافي|اتصال|خطا|رصيدك غير|حاول|connection|enough|sufficient|try again");

    /** نص بلا فروق كتابة: الهمزات والتاء المربوطة والتشكيل والتطويل والعلامات. */
    static String plain(String s) {
        return Parser.digits(s == null ? "" : s).toLowerCase(Locale.ROOT)
                .replaceAll("[\\u064B-\\u0652\\u0670\\u0640]", "")
                .replaceAll("[أإآٱ]", "ا").replace('ة', 'ه').replace('ى', 'ي')
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /**
     * «عذرا, ليس لديك اشتراك انترنت» (رد المدار على «الحصة الحالية») وأخواتها: إجابة صحيحة، ما فيش باقة على الخط.
     * قائمة، ولا رد فيه رقم حصة، ولا «رصيدك غير كافٍ» ولا «لا يوجد اتصال»: مش هي.
     */
    static boolean noNet(String reply) {
        if (reply == null || reply.trim().isEmpty()) return false;
        Parser.Reading r = Parser.parse(reply);
        if (r.menu || r.dataMb != null) return false;
        String t = plain(reply);
        return NO_NET.matcher(t).find() && NET_WORD.matcher(t).find() && !NOT_ANSWER.matcher(t).find();
    }

    /** باقة لامحدودة مشترك فيها (ما فيها ميقات). */
    static boolean unlimited(String label, String reply) {
        String s = (label + " " + (reply == null ? "" : reply)).toLowerCase(Locale.ROOT);
        return s.contains("لامحدود") || s.contains("لا محدود") || s.contains("غير محدود") || s.contains("unlimited");
    }
}
