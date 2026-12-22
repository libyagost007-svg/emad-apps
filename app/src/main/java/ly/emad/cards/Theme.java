package ly.emad.cards;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** ألوان الواجهة حسب المصرف المختار: أساس محايد، واللون الرئيسي من شعار المصرف. */
final class Theme {
    final int deep, acc, light;

    private Theme(int deep, int acc, int light) { this.deep = deep; this.acc = acc; this.light = light; }

    static Theme of(String bankId) {
        if (bankId != null) switch (bankId) {
            case "wahda": return t("#041A33", "#0F4F94", "#7FB8F0");
            case "ncb": return t("#03200F", "#0E6A34", "#86D6A4");
            case "jumhouria": return t("#020F1F", "#20466F", "#A9C2DE");
            case "bcd": return t("#03200F", "#0B6A2E", "#F0C64A");
            case "nab": return t("#071E38", "#1A5799", "#F59A4A");
            case "sahara": return t("#021826", "#0B4767", "#D8AC48");
            case "seraj": return t("#170F29", "#553F8C", "#C3B2EE");
            case "nuran": return t("#031F2E", "#006F86", "#8FDCE6");
            case "aman": return t("#031426", "#245F9C", "#9CC6F0");
            case "yaqeen": return t("#02061A", "#1A2A6B", "#F59060");
            case "lib": return t("#1E160E", "#6E5438", "#DCC29A");
            case "waha": return t("#14110A", "#5C4A22", "#F0D890");
        }
        return t("#1B222B", "#8C7446", "#E6D6B0"); // جرافيت وشمبانيا
    }

    private static Theme t(String d, String a, String l) {
        return new Theme(Color.parseColor(d), Color.parseColor(a), Color.parseColor(l));
    }

    static int mix(int a, int b, float f) {
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * f);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * f);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f);
        return Color.rgb(r, g, bl);
    }

    static int alpha(int c, float a) { return (c & 0xFFFFFF) | ((int) (a * 255) << 24); }

    // ------------------------------------------------------------ تلوين الشاشة

    private static final int KIND = R.id.theme_kind, ROLE = R.id.theme_role;
    private static final int OLD_ACC = 0xFF94732F, OLD_GOLD = 0xFFC9A55B, OLD_GOLD_LIGHT = 0xFFEBD8A6;
    private Drawable.ConstantState[] known;
    private static final int[] KINDS = {R.drawable.banner, R.drawable.banner_icon, R.drawable.button,
            R.drawable.result, R.drawable.row, R.drawable.chip, R.drawable.tag_gold};

    void apply(View root) {
        Context c = root.getContext();
        known = new Drawable.ConstantState[KINDS.length];
        for (int i = 0; i < KINDS.length; i++) known[i] = c.getDrawable(KINDS[i]).getConstantState();
        walk(root, false);
    }

    private void walk(View v, boolean dark) {
        if (v.getId() == R.id.header) return; // البنر يتلوّن لوحده
        Object k = v.getTag(KIND);
        if (k == null) {
            int kind = 0;
            Object xt = v.getTag();
            if (xt instanceof String && ((String) xt).startsWith("th_")) {
                String name = ((String) xt).substring(3);
                for (int id : KINDS) if (v.getResources().getResourceEntryName(id).equals(name)) kind = id;
            }
            Drawable bg = v.getBackground();
            if (kind == 0 && bg != null && bg.getConstantState() != null) {
                for (int i = 0; i < known.length && kind == 0; i++) if (bg.getConstantState() == known[i]) kind = KINDS[i];
            }
            v.setTag(KIND, kind);
            k = kind;
        }
        int kind = (Integer) k;
        float d = v.getResources().getDisplayMetrics().density;
        if (kind == R.drawable.banner) {
            v.setBackground(ripple(alpha(light, .2f), grad(GradientDrawable.Orientation.TL_BR,
                    new int[]{deep, mix(deep, acc, .6f)}, 18 * d, 1 * d, alpha(light, .55f))));
            dark = true;
        } else if (kind == R.drawable.result) {
            v.setBackground(grad(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{mix(deep, acc, .45f), deep}, 20 * d, 1.5f * d, alpha(light, .7f)));
            dark = true;
        } else if (kind == R.drawable.banner_icon) {
            GradientDrawable o = new GradientDrawable();
            o.setShape(GradientDrawable.OVAL);
            o.setColor(Color.WHITE);
            v.setBackground(o);
            if (v instanceof TextView) ((TextView) v).setTextColor(acc);
        } else if (kind == R.drawable.button) {
            v.setBackground(ripple(0x55FFFFFF, grad(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{acc, mix(acc, Color.WHITE, .25f)}, 31 * d, 0, 0)));
            if (v instanceof TextView) ((TextView) v).setTextColor(Color.WHITE);
        } else if (kind == R.drawable.row || kind == R.drawable.chip) {
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_selected},
                    grad(null, new int[]{mix(Color.WHITE, acc, .08f)}, 16 * d, 2 * d, acc));
            s.addState(new int[]{}, grad(null, new int[]{v.getContext().getColor(R.color.card)}, 16 * d, 1 * d,
                    v.getContext().getColor(R.color.line)));
            v.setBackground(ripple(v.getContext().getColor(R.color.line), s));
        } else if (kind == R.drawable.tag_gold) {
            v.setBackground(grad(null, new int[]{acc}, 10 * d, 0, 0));
            if (v instanceof TextView) ((TextView) v).setTextColor(Color.WHITE);
        }
        if (v instanceof TextView && kind != R.drawable.banner_icon && kind != R.drawable.button
                && kind != R.drawable.tag_gold) {
            TextView t = (TextView) v;
            Object r = t.getTag(ROLE);
            if (r == null) {
                int col = t.getCurrentTextColor(), role = 0;
                if (col == OLD_ACC || col == 0xFF8C7446) role = 1;
                else if (col == OLD_GOLD || col == OLD_GOLD_LIGHT) role = 2;
                t.setTag(ROLE, role);
                r = role;
            }
            int role = (Integer) r;
            if (role == 1) t.setTextColor(dark ? light : acc);
            else if (role == 2) t.setTextColor(dark ? light : acc);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), dark);
        }
    }

    private static GradientDrawable grad(GradientDrawable.Orientation o, int[] cols, float r, float sw, int sc) {
        GradientDrawable g = cols.length > 1 ? new GradientDrawable(o, cols) : new GradientDrawable();
        if (cols.length == 1) g.setColor(cols[0]);
        g.setCornerRadius(r);
        if (sw > 0) g.setStroke((int) Math.max(1, sw), sc);
        return g;
    }

    private static Drawable ripple(int color, Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(color), content, null);
    }
}
