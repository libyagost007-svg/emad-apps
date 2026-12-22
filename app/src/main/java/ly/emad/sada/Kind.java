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

    static int color(String s) {
        if ("واتساب".equals(s)) return Color.parseColor("#3FBF7F");
        if ("تيلجرام".equals(s) || "تيليجرام".equals(s)) return Color.parseColor("#4BA3E3");
        if ("ماسنجر".equals(s)) return Color.parseColor("#8FA8FF");
        if ("فايبر".equals(s)) return Color.parseColor("#C49BF5");
        if ("كيوب".equals(s)) return Color.parseColor("#E0608A");
        if ("سامسونج".equals(s)) return Color.parseColor("#4B8FE3");
        return Color.parseColor("#D4AF6A");
    }

    static String[] packages(String s) {
        if ("واتساب".equals(s)) return new String[]{"com.whatsapp", "com.whatsapp.w4b"};
        if ("تيلجرام".equals(s) || "تيليجرام".equals(s)) return new String[]{"org.telegram.messenger", "org.telegram.messenger.web"};
        if ("ماسنجر".equals(s)) return new String[]{"com.facebook.orca"};
        if ("فايبر".equals(s)) return new String[]{"com.viber.voip"};
        return new String[0];
    }

    /** يحط الأيقونة المناسبة في دائرة: أيقونة التطبيق الأصلية لو مثبت، وإلا رسمة بلون النوع. */
    static void bind(Context c, ImageView v, Rec r) {
        String s = label(r);
        int col = color(s);
        for (String pkg : packages(s)) {
            try {
                Drawable d = c.getPackageManager().getApplicationIcon(pkg);
                v.setImageDrawable(d);
                v.setImageTintList(null);
                v.setPadding(0, 0, 0, 0);
                v.setBackground(null);
                v.setContentDescription(s);
                return;
            } catch (PackageManager.NameNotFoundException ignore) {}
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

    static int ink(Context c) { return ContextCompat.getColor(c, R.color.ink); }
}
