package ly.emad.roam;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

/** إعدادات زرّ واحد على الشاشة الرئيسية (ودجت)، محفوظة حسب رقم الودجت. */
final class WidgetCfg {
    // الأشكال
    static final int GEM = 0, ORB = 1, PILL = 2, SIM = 3, GLASS = 4, MINI = 5, NEON = 6, BAR = 7;
    static final String[] SHAPE_AR = {"جوهرة", "حلقة", "كبسولة", "شريحة", "زجاج", "مصغّر", "نيون", "شريط عريض"};
    // الأيقونات
    static final int I_POWER = 0, I_PLANE = 1, I_SIM = 2, I_SIM2 = 3, I_SIM3 = 4, I_CHIP = 5, I_BARS = 6, I_GLOBE = 7, I_SIGNAL = 8, I_LOCK = 9;
    static final String[] ICON_AR = {"تشغيل", "طائرة", "شريحة ١", "شريحة ٢", "شريحة ٣", "رقاقة", "إشارة", "كرة أرضية", "برج شبكة", "قفل"};
    // الخطوط
    static final int F_TAJAWAL = 0, F_CAIRO = 1, F_AMIRI = 2, F_REEM = 3, F_NASKH = 4;
    static final String[] FONT_AR = {"تجوال", "القاهرة", "أميري", "ريم كوفي", "نسخ"};
    // النص
    static final int L_BOTH = 0, L_NAME = 1, L_STATE = 2, L_NONE = 3;
    static final String[] LABEL_AR = {"الاسم + الحالة", "الاسم فقط", "الحالة فقط", "بدون نص"};
    // خلفية الزر: كاملة (حسب الشكل)، زجاج، أو بدون (الرمز بس)
    static final int BG_FULL = 0, BG_GLASS = 1, BG_NONE = 2;
    static final String[] BG_AR = {"كاملة", "زجاج", "بدون · الرمز فقط"};
    // لون الحالة المفعّلة
    static final int C_GOLD = 0, C_CUSTOM = -1;
    static final String[] COLOR_AR = {"ذهبي","أصفر","برتقالي","مرجاني","أحمر","وردي","ليلكي","بنفسجي","نيلي","أزرق","سماوي","فيروزي","أخضر","ليموني","زيتوني","خوخي","بيج","رمادي","فضي أزرق","فضي"};
    static final int[][] ON_COLORS = {
            {0xFFF7E3A6,0xFFA8772A},{0xFFFFD966,0xFFC79A0A},{0xFFFFB347,0xFFB5650A},{0xFFFF8A5C,0xFFB53D12},
            {0xFFFF6B7D,0xFFA3182C},{0xFFFF7EB6,0xFF99355A},{0xFFE08CFF,0xFF7A1FA3},{0xFFC2B2F5,0xFF534AB7},
            {0xFF9A8CFF,0xFF3F2FB0},{0xFF7FB4F0,0xFF185FA5},{0xFF6AD0FF,0xFF0A6B99},{0xFF5DE0D0,0xFF0F6E68},
            {0xFF6CE0A6,0xFF0F6E56},{0xFFA8E063,0xFF4B7A0A},{0xFFD4E157,0xFF7A7A0A},{0xFFFFD1A6,0xFFB57A3D},
            {0xFFD7CCC8,0xFF6D5548},{0xFFB0BEC5,0xFF455A64},{0xFFCFD8FF,0xFF5C6BC0},{0xFFF5F5F5,0xFF9E9E9E}};

    String line;          // اسم الخط المستهدف (null = الخط المستهدف الافتراضي)
    int shape = GEM, icon = I_POWER, font = F_TAJAWAL, label = L_BOTH, color = C_GOLD;
    int size = 72;        // قطر الزر بالـ dp (44–120)
    int textSize = 12;    // حجم الخط بالـ sp (9–20)
    int iconAlpha = 100;  // وضوح الأيقونة (10–100)
    int bgAlpha = 100;    // وضوح خلفية الزر (0–100)
    int bg = BG_FULL;     // نوع الخلفية
    boolean customOff;    // لون مخصّص لحالة المقفول
    boolean custom;       // استخدام ألوان مخصّصة
    int cOn1 = 0xFFF7E3A6, cOn2 = 0xFFA8772A, cOff1 = 0xFFFF6B7D, cOff2 = 0xFF7D0F20;
    boolean confirm;      // طلب تأكيد قبل التنفيذ

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("roam_widgets", Context.MODE_PRIVATE); }

    static WidgetCfg load(Context c, int id) {
        SharedPreferences s = p(c);
        WidgetCfg w = new WidgetCfg();
        String pre = id + ".";
        w.line = s.getString(pre + "line", null);
        w.shape = s.getInt(pre + "shape", GEM);
        w.icon = s.getInt(pre + "icon", I_POWER);
        w.font = s.getInt(pre + "font", F_TAJAWAL);
        w.label = s.getInt(pre + "label", L_BOTH);
        w.color = s.getInt(pre + "color", C_GOLD);
        w.size = s.getInt(pre + "size", 72);
        w.textSize = s.getInt(pre + "textSize", 12);
        w.iconAlpha = s.getInt(pre + "iconAlpha", 100);
        w.bgAlpha = s.getInt(pre + "bgAlpha", 100);
        w.custom = s.getBoolean(pre + "custom", false);
        w.cOn1 = s.getInt(pre + "cOn1", 0xFFF7E3A6);
        w.cOn2 = s.getInt(pre + "cOn2", 0xFFA8772A);
        w.cOff1 = s.getInt(pre + "cOff1", 0xFFFF6B7D);
        w.cOff2 = s.getInt(pre + "cOff2", 0xFF7D0F20);
        w.confirm = s.getBoolean(pre + "confirm", false);
        w.bg = s.getInt(pre + "bg", BG_FULL);
        w.customOff = s.getBoolean(pre + "customOff", false);
        return w;
    }

    void save(Context c, int id) {
        String pre = id + ".";
        SharedPreferences.Editor e = p(c).edit();
        if (line != null) e.putString(pre + "line", line); else e.remove(pre + "line");
        e.putInt(pre + "shape", shape).putInt(pre + "icon", icon).putInt(pre + "font", font)
                .putInt(pre + "label", label).putInt(pre + "color", color)
                .putInt(pre + "size", size).putInt(pre + "textSize", textSize)
                .putInt(pre + "iconAlpha", iconAlpha).putInt(pre + "bgAlpha", bgAlpha)
                .putBoolean(pre + "custom", custom)
                .putInt(pre + "cOn1", cOn1).putInt(pre + "cOn2", cOn2).putInt(pre + "cOff1", cOff1).putInt(pre + "cOff2", cOff2)
                .putBoolean(pre + "confirm", confirm)
                .putInt(pre + "bg", bg).putBoolean(pre + "customOff", customOff).apply();
    }

    static void remove(Context c, int id) {
        SharedPreferences.Editor e = p(c).edit();
        for (String k : new String[]{"line", "shape", "icon", "font", "label", "color", "size", "textSize", "iconAlpha", "bgAlpha", "custom", "cOn1", "cOn2", "cOff1", "cOff2", "confirm", "bg", "customOff"})
            e.remove(id + "." + k);
        e.apply();
    }

    int[] onColor() {
        if (custom) return new int[]{cOn1, cOn2};
        int i = color < 0 || color >= ON_COLORS.length ? 0 : color;
        return ON_COLORS[i];
    }

    int[] offColor() { return custom || customOff ? new int[]{cOff1, cOff2} : new int[]{WidgetRender.RED1, WidgetRender.RED2}; }

    void copyFrom(WidgetCfg o) {
        line = o.line; shape = o.shape; icon = o.icon; font = o.font; label = o.label; color = o.color;
        size = o.size; textSize = o.textSize; iconAlpha = o.iconAlpha; bgAlpha = o.bgAlpha; bg = o.bg;
        custom = o.custom; customOff = o.customOff; cOn1 = o.cOn1; cOn2 = o.cOn2; cOff1 = o.cOff1; cOff2 = o.cOff2;
        confirm = o.confirm;
    }

    /** هل للودجت إعدادات محفوظة (أي سبق ضبطه)؟ */
    static boolean exists(Context c, int id) { return p(c).contains(id + ".shape"); }

    Typeface typeface(Context c) {
        int[] res = {R.font.tajawal_bold, R.font.cairo_var, R.font.amiri_bold, R.font.reem_var, R.font.naskh_var};
        try { return c.getResources().getFont(res[font]); }
        catch (Throwable t) { return Ui.bold != null ? Ui.bold : Typeface.DEFAULT_BOLD; }
    }
}
