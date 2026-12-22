package ly.emad.cards;

import android.content.Context;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * قاعدة تفعيل «الإعدادات المقيّدة» حسب واجهة النظام ونسختها (مش حسب الموديل — الكلمات
 * تتبع الواجهة لا الجهاز). يكتشف جسر الواجهة من خصائص النظام ويعرض خطوات جهاز المستخدم.
 * المصادر: مسار جوجل الرسمي، وثائق سامسونج Auto Blocker، وثائق شاومي/أوبو/فيفو.
 */
public final class DeviceGuide {

    public enum Family { SAMSUNG, XIAOMI, OPPO, VIVO, TRANSSION, HUAWEI, STOCK }

    /** أيقونة الخطوة (تُرسم في شاشة الدليل). */
    public enum Icon { CLOSE, TOGGLE, APPINFO, MENU, CONFIRM, GRANT }

    public static final class Step {
        public final Icon icon;
        public final String text;
        Step(Icon icon, String text) { this.icon = icon; this.text = text; }
    }

    public final Family family;
    public final String osLabel;   // مثل: HyperOS 2 · أندرويد ١٥
    public final String deviceName; // مثل: Redmi Note 13
    public final String intro;
    public final List<Step> steps;

    private DeviceGuide(Family f, String os, String dev, String intro, List<Step> steps) {
        this.family = f; this.osLabel = os; this.deviceName = dev; this.intro = intro; this.steps = steps;
    }

    interface Prop { String get(String key); }

    /** للاكتشاف الحقيقي على الجهاز. */
    public static DeviceGuide detect(Context c) {
        Prop p = DeviceGuide::sysProp;
        Family f = familyOf(Build.MANUFACTURER, Build.BRAND, p);
        String dev = model();
        String os = osLabel(f, p);
        return new DeviceGuide(f, os, dev, intro(f), steps(f));
    }

    static Family familyOf(String manufacturer, String brand, Prop p) {
        String m = low(manufacturer), b = low(brand);
        if (has(m, "samsung") || has(b, "samsung")) return Family.SAMSUNG;
        if (nb(p.get("ro.miui.ui.version.name")) || nb(p.get("ro.mi.os.version.name"))
                || in(m, "xiaomi", "redmi", "poco") || in(b, "xiaomi", "redmi", "poco")) return Family.XIAOMI;
        if (nb(p.get("ro.build.version.oplusrom")) || nb(p.get("ro.build.version.opporom"))
                || in(m, "oppo", "realme", "oneplus") || in(b, "oppo", "realme", "oneplus")) return Family.OPPO;
        if (nb(p.get("ro.vivo.os.name")) || nb(p.get("ro.vivo.os.version"))
                || in(m, "vivo", "iqoo") || in(b, "vivo", "iqoo")) return Family.VIVO;
        if (nb(p.get("ro.tranos.version")) || in(m, "tecno", "infinix", "itel", "transsion")
                || in(b, "tecno", "infinix", "itel")) return Family.TRANSSION;
        if (nb(p.get("ro.build.version.emui")) || nb(p.get("hw_sc.build.platform.version"))
                || nb(p.get("ro.build.version.magic")) || in(m, "huawei", "honor") || in(b, "huawei", "honor"))
            return Family.HUAWEI;
        return Family.STOCK;
    }

    static String osLabel(Family f, Prop p) {
        String and = "أندرويد " + ar(Build.VERSION.RELEASE);
        String skin = null;
        switch (f) {
            case XIAOMI:
                String hyper = p.get("ro.mi.os.version.name");
                if (nb(hyper)) skin = "HyperOS " + ar(clean(hyper));
                else { String v = p.get("ro.miui.ui.version.name"); skin = "MIUI " + (nb(v) ? ar(clean(v)) : ""); }
                break;
            case SAMSUNG:
                String ou = p.get("ro.build.version.oneui");
                if (nb(ou)) {
                    try { skin = "One UI " + ar(String.valueOf(Integer.parseInt(ou.trim()) / 10000)); }
                    catch (Exception e) { skin = "One UI"; }
                } else skin = "One UI";
                break;
            case OPPO:
                String cr = p.get("ro.build.version.oplusrom");
                if (!nb(cr)) cr = p.get("ro.build.version.opporom");
                skin = "ColorOS" + (nb(cr) ? " " + ar(clean(cr)) : "");
                break;
            case VIVO: skin = nb(p.get("ro.vivo.os.name")) ? clean(p.get("ro.vivo.os.name")) : "Funtouch/OriginOS"; break;
            case TRANSSION: skin = "HiOS/XOS"; break;
            case HUAWEI:
                String em = p.get("ro.build.version.emui");
                skin = nb(em) ? clean(em) : nb(p.get("ro.build.version.magic")) ? "MagicOS" : "EMUI/HarmonyOS";
                break;
            default: skin = null;
        }
        return skin == null ? and : and + " · " + skin;
    }

    // تحذير عام لكل الأنظمة (أندرويد 16/17): الحماية المتقدمة تمنع التثبيت من خارج المتجر كليًا
    private static final String ADV = " ملاحظة: لو مفعّل «الحماية المتقدمة» (الإعدادات ← الأمان والخصوصية ← الحماية المتقدمة) فهو يمنع التثبيت من خارج المتجر كليًا — أطفئه مؤقتًا.";

    static String intro(Family f) {
        // شرح مختصر: السبب في سطر واحد، والتفاصيل في الخطوات تحت
        return "جسر يحتاج إذن الرسائل مرة وحدة ليرسل طلبك ويقرأ الكود تلقائيًا. فعّله بالخطوتين تحت 👇";
    }

    static List<Step> steps(Family f) {
        // مختصرة: خطوتان لفك المقيّد + تأكيد. تفعيل إذن الرسائل يجي في المرحلة ② بشاشة الدليل.
        List<Step> s = new ArrayList<>();
        switch (f) {
            case SAMSUNG:
                s.add(new Step(Icon.APPINFO, "اضغط «إغلاق» على نافذة المنع — جسر يفتحلك صفحة «معلومات التطبيق»."));
                s.add(new Step(Icon.MENU, "فوق اضغط «مزيد» (⋮) ← «السماح بالإعدادات المقيّدة». لو ما ظهرش، انزل لتحت، أو ارجع واضغط «شراء» مرة ثم افتح الإعدادات من جديد."));
                break;
            case XIAOMI:
            case VIVO:
                s.add(new Step(Icon.APPINFO, "اضغط «إغلاق» — جسر يفتحلك «معلومات التطبيق» (أو: الإعدادات ← التطبيقات ← جسر)."));
                s.add(new Step(Icon.MENU, "فوق اضغط ⋮ ← «السماح بالإعدادات المقيّدة»."));
                break;
            case OPPO:
                s.add(new Step(Icon.APPINFO, "اضغط «إغلاق» — جسر يفتحلك «معلومات التطبيق» (أو: الإعدادات ← التطبيقات ← جسر)."));
                s.add(new Step(Icon.MENU, "فوق اضغط ⋮ ← «السماح بالإعدادات المقيّدة» (أو انزل لتحت تلقاه). في ون بلس ثبّت عن طريق SAI."));
                break;
            case HUAWEI:
                s.add(new Step(Icon.APPINFO, "افتح: الإعدادات ← التطبيقات ← جسر ← الأذونات."));
                s.add(new Step(Icon.MENU, "فعّل «الرسائل القصيرة» مباشرة (هواوي غالبًا بلا «إعدادات مقيّدة»)."));
                break;
            default:
                s.add(new Step(Icon.APPINFO, "اضغط «إغلاق» — جسر يفتحلك صفحة «معلومات التطبيق»."));
                s.add(new Step(Icon.MENU, "فوق اضغط «مزيد» (More) أو ⋮ ← «السماح بالإعدادات المقيّدة». لو ما ظهرش، ارجع واضغط «شراء» مرة ثم افتح الإعدادات من جديد."));
        }
        s.add(new Step(Icon.CONFIRM, "أكّد ببصمتك أو رمز قفل الشاشة."));
        return s;
    }

    // أدوات
    private static String model() {
        String ma = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        String mo = Build.MODEL == null ? "" : Build.MODEL;
        if (low(mo).startsWith(low(ma)) || ma.isEmpty()) return mo;
        return cap(ma) + " " + mo;
    }

    private static boolean nb(String s) { return s != null && !s.trim().isEmpty(); }
    private static String low(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
    private static boolean has(String s, String sub) { return s != null && s.contains(sub); }
    private static boolean in(String s, String... opts) { for (String o : opts) if (o.equals(s)) return true; return false; }
    private static String clean(String s) { return s == null ? "" : s.replaceAll("(?i)EmotionUI_|^V", "").trim(); }
    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    /** يحوّل أرقام النسخة اللاتينية لعربية-هندية للعرض. */
    private static String ar(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        String d = "٠١٢٣٤٥٦٧٨٩";
        for (char ch : s.toCharArray()) b.append(ch >= '0' && ch <= '9' ? d.charAt(ch - '0') : ch);
        return b.toString();
    }

    private static String sysProp(String key) {
        try {
            @SuppressWarnings("rawtypes")
            Class sp = Class.forName("android.os.SystemProperties");
            return (String) sp.getMethod("get", String.class).invoke(null, key);
        } catch (Throwable t) { return null; }
    }
}
