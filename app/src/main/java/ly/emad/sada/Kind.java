package ly.emad.sada;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;

import androidx.core.content.ContextCompat;

/** نوع المكالمة: لونها، اسمها، وأيقونتها (أيقونة التطبيق نفسه من الجوال لمكالمات التطبيقات). */
public final class Kind {
    private Kind() {}

    static String label(Rec r) {
        String s = r == null || r.source == null || r.source.isEmpty() ? "خط" : r.source;
        return s;
    }

    /**
     * نوع المكالمة مكتوب بوضوح تحت الاسم: «خط»، «مكالمة واتساب · العادي»، «مكالمة واتساب · المكرّر»،
     * «مكالمة واتساب · أعمال»، «مكالمة تيلجرام فيديو»... (كيوب وسامسونج يقعدوا باسمهم).
     */
    static String typeText(Rec r) {
        String s = label(r);
        if ("خط".equals(s) || "كيوب".equals(s) || "سامسونج".equals(s)) return s;
        StringBuilder b = new StringBuilder("مكالمة ").append(s);
        if (r.video) b.append(" فيديو");
        if (r.appVar != null && !r.appVar.isEmpty()) b.append(" · ").append(r.appVar);
        return b.toString();
    }

    static int color(String s) {
        if ("واتساب".equals(s)) return Color.parseColor("#3FBF7F");
        if ("تيلجرام".equals(s) || "تيليجرام".equals(s)) return Color.parseColor("#4BA3E3");
        if ("ماسنجر".equals(s)) return Color.parseColor("#8FA8FF");
        if ("فايبر".equals(s)) return Color.parseColor("#C49BF5");
        if ("كيوب".equals(s)) return Color.parseColor("#E0608A");
        if ("سامسونج".equals(s)) return Color.parseColor("#4B8FE3");
        if ("إيمو".equals(s)) return Color.parseColor("#3D9BE9");
        if ("سيجنال".equals(s)) return Color.parseColor("#5B8DEF");
        if ("بوتيم".equals(s)) return Color.parseColor("#2EC4B6");
        if ("زووم".equals(s)) return Color.parseColor("#2D8CFF");
        if ("قوقل ميت".equals(s)) return Color.parseColor("#34A853");
        return Color.parseColor("#D4AF6A");
    }

    static String[] packages(String s) {
        if ("واتساب".equals(s)) return new String[]{"com.whatsapp", "com.whatsapp.w4b"};
        if ("تيلجرام".equals(s) || "تيليجرام".equals(s)) return new String[]{"org.telegram.messenger", "org.telegram.messenger.web"};
        if ("ماسنجر".equals(s)) return new String[]{"com.facebook.orca"};
        if ("فايبر".equals(s)) return new String[]{"com.viber.voip"};
        if ("كيوب".equals(s)) return new String[]{"com.catalinagroup.callrecorder"};
        java.util.List<String> out = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, String> e : CallNotificationService.apps().entrySet())
            if (e.getValue().equals(s)) out.add(e.getKey());
        return out.toArray(new String[0]);
    }

    /** تطبيق الهاتف (لمكالمات الخط وتسجيلات سامسونج): الافتراضي في الجوال، وإلا هاتف سامسونج/قوقل. */
    private static String[] dialers(Context c) {
        String def = null;
        try {
            android.telecom.TelecomManager tm = (android.telecom.TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            if (tm != null) def = tm.getDefaultDialerPackage();
        } catch (Exception ignore) {}
        return def != null
                ? new String[]{def, "com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer"}
                : new String[]{"com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer"};
    }

    private static final java.util.Map<String, Drawable.ConstantState> ICONS = new java.util.HashMap<>();
    private static final java.util.Set<String> MISSING = new java.util.HashSet<>();

    /** أيقونة التطبيق الحقيقية مع ذاكرة صغيرة (القائمة تنعرض بسرعة). */
    private static Drawable appIcon(Context c, String pkg) {
        synchronized (ICONS) {
            Drawable.ConstantState cs = ICONS.get(pkg);
            if (cs != null) return cs.newDrawable(c.getResources()).mutate();
            if (MISSING.contains(pkg)) return null;
        }
        try {
            Drawable d = c.getPackageManager().getApplicationIcon(pkg);
            synchronized (ICONS) { if (d.getConstantState() != null) ICONS.put(pkg, d.getConstantState()); }
            return d;
        } catch (PackageManager.NameNotFoundException e) {
            synchronized (ICONS) { MISSING.add(pkg); }
            return null;
        }
    }

    /** يحط الأيقونة المناسبة في دائرة: أيقونة التطبيق الأصلية لو مثبت، وإلا رسمة بلون النوع. */
    static void bind(Context c, ImageView v, Rec r) {
        String s = label(r);
        int col = color(s);
        String[] pk = ("خط".equals(s) || "سامسونج".equals(s)) ? dialers(c) : packages(s);
        for (String pkg : pk) {
            if (pkg == null) continue;
            Drawable d = appIcon(c, pkg);
            if (d == null) continue;
            v.setImageDrawable(d);
            v.setImageTintList(null);
            v.setPadding(0, 0, 0, 0);
            v.setBackground(null);
            v.setContentDescription(s + "|app:" + pkg);
            return;
        }
        int res = "خط".equals(s) || "كيوب".equals(s) || "سامسونج".equals(s) ? R.drawable.ic_phone
                : ("تيلجرام".equals(s) || "تيليجرام".equals(s)) ? R.drawable.ic_plane : R.drawable.ic_chat;
        v.setImageResource(res);
        v.setImageTintList(android.content.res.ColorStateList.valueOf(col));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(40, Color.red(col), Color.green(col), Color.blue(col)));
        v.setBackground(bg);
        int p = (int) (11 * c.getResources().getDisplayMetrics().density);
        v.setPadding(p, p, p, p);
        v.setContentDescription(s);
    }

    /** أيقونة التطبيق الحقيقية لنوع مكالمة (للتبويبات الصغار)، أو null لو التطبيق مش مثبت. */
    static Drawable iconFor(Context c, String s) {
        String[] pk = ("خط".equals(s) || "سامسونج".equals(s)) ? dialers(c) : packages(s);
        for (String pkg : pk) {
            if (pkg == null) continue;
            Drawable d = appIcon(c, pkg);
            if (d != null) return d;
        }
        return null;
    }

    static int ink(Context c) { return ContextCompat.getColor(c, R.color.ink); }
}
