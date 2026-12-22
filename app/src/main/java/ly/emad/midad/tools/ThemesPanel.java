package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Quick theme picker inside the keyboard. Lists every theme when the theme area exposes a list
 *  (KTheme.ids(Context) / KTheme.byId(Context,String), or ly.emad.midad.theme.Themes with the same methods);
 *  otherwise shows the themes used recently plus a button to the gallery. */
final class ThemesPanel {
    private ThemesPanel() { }

    static void open(Host h) {
        Context c = h.ctx(); KTheme t = h.theme();
        remember(c, t.id);
        List<String> ids = listIds(c);
        boolean full = ids != null && !ids.isEmpty();
        if (!full) ids = recent(c);
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 10), Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 2));
        TextView tt = Ui.text(c, t, full ? "اختر ثيماً" : "ثيماتك الأخيرة", 13, Ui.sub(t), true);
        top.addView(tt, Ui.lp(0, Ui.WC, 1));
        top.addView(Ui.chip(h, "معرض الثيمات", false, v -> h.openApp("home")), Ui.lp(Ui.WC, Ui.px(c, 30)));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 38)));
        Flow grid = new Flow(c, Ui.px(c, 8));
        grid.setPadding(Ui.px(c, 8), Ui.px(c, 2), Ui.px(c, 8), Ui.px(c, 8));
        int w = (c.getResources().getDisplayMetrics().widthPixels - Ui.px(c, 16 + 8 * 2)) / 3;
        for (String id : ids) {
            KTheme th = byId(c, id);
            if (th == null) continue;
            LinearLayout tile = Ui.col(c);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            Preview pv = new Preview(c, th, id.equals(t.id), t.accent);
            tile.addView(pv, Ui.lp(w, Math.round(w * 0.62f)));
            TextView n = Ui.text(c, t, th.name, 11.5f, id.equals(t.id) ? t.accent : t.text, id.equals(t.id));
            n.setSingleLine(true); n.setEllipsize(TextUtils.TruncateAt.END);
            n.setGravity(Gravity.CENTER);
            n.setPadding(0, Ui.px(c, 3), 0, 0);
            tile.addView(n, Ui.lp(w, Ui.WC));
            tile.setOnClickListener(v -> {
                Ui.tap(v);
                Prefs.put(c, "theme", id);
                remember(c, id);
                h.refresh();
                h.closePanel();
            });
            tile.setLayoutParams(new android.view.ViewGroup.LayoutParams(w, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
            grid.addView(tile);
        }
        if (!full) {
            TextView note = Ui.text(c, t, "تظهر هنا الثيمات التي استخدمتها. لاختيار ثيم جديد افتح معرض الثيمات.", 12, Ui.sub(t), false);
            note.setPadding(Ui.px(c, 12), Ui.px(c, 4), Ui.px(c, 12), 0);
            col.addView(note);
        }
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(grid);
        col.addView(sv, Ui.lp(Ui.MP, 0, 1));
        root.setContent(col);
        h.showPanel(root, "الثيمات");
    }

    @SuppressWarnings("unchecked")
    private static List<String> listIds(Context c) {
        for (String cls : new String[]{"ly.emad.midad.theme.KTheme", "ly.emad.midad.theme.Themes"}) {
            try {
                Method m = Class.forName(cls).getMethod("ids", Context.class);
                Object o = m.invoke(null, c);
                if (o instanceof String[]) return new ArrayList<>(Arrays.asList((String[]) o));
                if (o instanceof Collection) { List<String> l = new ArrayList<>(); for (Object x : (Collection<Object>) o) l.add(String.valueOf(x)); return l; }
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static KTheme byId(Context c, String id) {
        for (String cls : new String[]{"ly.emad.midad.theme.KTheme", "ly.emad.midad.theme.Themes"}) {
            try {
                Method m = Class.forName(cls).getMethod("byId", Context.class, String.class);
                Object o = m.invoke(null, c, id);
                if (o instanceof KTheme) return (KTheme) o;
            } catch (Throwable ignored) { }
        }
        KTheme cur = KTheme.current(c);
        return cur != null && id.equals(cur.id) ? cur : null;
    }

    private static List<String> recent(Context c) {
        List<String> l = new ArrayList<>();
        String s = Prefs.s(c, "tools_theme_recent", "");
        if (s != null) for (String x : s.split(",")) if (!x.isEmpty()) l.add(x);
        return l;
    }

    private static void remember(Context c, String id) {
        if (id == null) return;
        List<String> l = recent(c);
        l.remove(id); l.add(0, id);
        while (l.size() > 12) l.remove(l.size() - 1);
        Prefs.put(c, "tools_theme_recent", String.join(",", l));
    }

    /** Tiny keyboard preview drawn with the theme's own painters. */
    static final class Preview extends View {
        private final KTheme th; private final boolean sel; private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        Preview(Context c, KTheme th, boolean sel, int accent) {
            super(c); this.th = th; this.sel = sel;
            ring.setStyle(Paint.Style.STROKE); ring.setStrokeWidth(Ui.dp(c, 2.5f)); ring.setColor(accent);
            setClipToOutline(true);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(v.getContext(), 10)); }
            });
        }
        @Override protected void onDraw(Canvas cv) {
            RectF r = new RectF(0, 0, getWidth(), getHeight());
            Context c = getContext();
            th.drawBackground(c, cv, r, 0, 0);
            int rows = 3, cols = 6;
            float pad = Ui.dp(c, 5), gap = Ui.dp(c, 2.5f);
            float kw = (getWidth() - pad * 2) / cols, kh = (getHeight() - pad * 2) / rows;
            for (int i = 0; i < rows; i++) for (int j = 0; j < cols; j++) {
                int role = i == 2 && (j == 0 || j == cols - 1) ? KTheme.ROLE_FN : KTheme.ROLE_LETTER;
                RectF k = new RectF(pad + j * kw + gap, pad + i * kh + gap, pad + (j + 1) * kw - gap, pad + (i + 1) * kh - gap);
                th.drawKey(c, cv, k, role, 0, i, j);
            }
            if (sel) cv.drawRoundRect(new RectF(1, 1, getWidth() - 1, getHeight() - 1), Ui.dp(c, 10), Ui.dp(c, 10), ring);
        }
    }
}
