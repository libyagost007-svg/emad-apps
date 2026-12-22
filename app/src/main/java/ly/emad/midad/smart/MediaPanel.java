package ly.emad.midad.smart;

import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Stickers & GIF panel: tabs Recently used · My stickers · GIF, and "make new". */
public class MediaPanel extends FrameLayout {
    public static final int RECENT = 0, MINE = 1, GIF = 2;
    final Host h;
    final KTheme t;
    final Context c;
    int tab;
    FrameLayout body;
    LinearLayout tabs;

    public MediaPanel(Host h, int startTab) {
        super(h.ctx());
        this.h = h;
        this.c = h.ctx();
        this.t = h.theme();
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        tab = startTab == RECENT && Stickers.recents(c).isEmpty() ? MINE : startTab;
        LinearLayout col = PanelUi.col(c);
        body = new FrameLayout(c);
        col.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        tabs = PanelUi.row(c);
        tabs.setPadding(PanelUi.dp(c, 6), PanelUi.dp(c, 4), PanelUi.dp(c, 6), PanelUi.dp(c, 4));
        col.addView(tabs, PanelUi.lp(-1, -2));
        addView(col, new LayoutParams(-1, -1));
        render();
    }

    void render() {
        tabs.removeAllViews();
        int s = PanelUi.dp(c, 38);
        tabs.addView(PanelUi.iconButton(c, t, "keyboard", false, v -> h.closePanel()), PanelUi.lp(s, s));
        String[] names = {"الأخيرة", "ملصقاتي", "GIF"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            tabs.addView(PanelUi.chip(c, t, names[i], tab == i, v -> { tab = idx; render(); }), PanelUi.margins(PanelUi.lpw(1), c, 4, 0, 4, 0));
        }
        tabs.addView(PanelUi.iconButton(c, t, "plus", true, v -> make()), PanelUi.lp(s, s));
        body.removeAllViews();
        if (tab == RECENT) {
            List<File> l = Stickers.recents(c);
            if (l.isEmpty()) empty("لا توجد ملصقات مستخدمة مؤخراً", "اضغط مطولاً على ملصق لإزالته من هنا");
            else body.addView(grid(l, false));
        } else if (tab == MINE) {
            List<File> l = Stickers.mine(c);
            if (l.isEmpty()) {
                LinearLayout m = PanelUi.message(c, t, "لا توجد ملصقات بعد", "اصنع ملصقات وGIF من صورك وكلامك وفيديوهاتك.", "اصنع جديد", v -> make());
                body.addView(m, new LayoutParams(-1, -1));
            } else body.addView(grid(l, false));
        } else gifTab();
    }

    void empty(String title, String sub) { body.addView(PanelUi.message(c, t, title, sub, null, null), new LayoutParams(-1, -1)); }

    void gifTab() {
        LinearLayout col = PanelUi.col(c);
        col.setPadding(0, PanelUi.dp(c, 4), 0, 0);
        boolean history = Prefs.b(c, "gif_history", true);
        List<File> favs = Stickers.gifFavs(c), rec = history ? Stickers.gifRecents(c) : new ArrayList<>(), mine = Stickers.gifsMine(c);
        section(col, "المفضلة");
        if (favs.isEmpty()) col.addView(hint("لا توجد GIF مفضلة بعد. اضغط مطولاً على GIF لإضافته"));
        else col.addView(gridView(favs, true));
        if (history) {
            section(col, "المستخدمة مؤخراً");
            if (rec.isEmpty()) col.addView(hint("لا توجد GIF مستخدمة مؤخراً"));
            else col.addView(gridView(rec, true));
        }
        section(col, "صنعتها");
        if (mine.isEmpty()) col.addView(hint("اصنع GIF من فيديو من زر +"));
        else col.addView(gridView(mine, true));
        TextView toggle = PanelUi.chip(c, t, history ? "إيقاف سجل GIF" : "تفعيل سجل GIF", false, v -> {
            Prefs.put(c, "gif_history", !Prefs.b(c, "gif_history", true));
            if (!Prefs.b(c, "gif_history", true)) Prefs.put(c, "gif_recents", "[]");
            render();
        });
        LinearLayout tr = PanelUi.row(c);
        tr.setGravity(Gravity.CENTER);
        tr.addView(toggle);
        col.addView(tr, PanelUi.margins(PanelUi.lp(-1, -2), c, 0, 8, 0, 8));
        body.addView(PanelUi.vscroll(c, col), new LayoutParams(-1, -1));
    }

    void section(LinearLayout col, String s) {
        TextView v = PanelUi.text(c, t, s, 13, t.hint, true);
        v.setPadding(PanelUi.dp(c, 12), PanelUi.dp(c, 8), PanelUi.dp(c, 12), PanelUi.dp(c, 2));
        col.addView(v);
    }

    TextView hint(String s) {
        TextView v = PanelUi.text(c, t, s, 12.5f, PanelUi.a(t.hint, 0.85f), false);
        v.setPadding(PanelUi.dp(c, 12), PanelUi.dp(c, 4), PanelUi.dp(c, 12), PanelUi.dp(c, 4));
        return v;
    }

    View grid(List<File> files, boolean gif) { return PanelUi.vscroll(c, gridView(files, gif)); }

    GridLayout gridView(List<File> files, boolean gif) {
        GridLayout g = new GridLayout(c);
        int cols = gif ? 3 : 4;
        g.setColumnCount(cols);
        g.setPadding(PanelUi.dp(c, 4), 0, PanelUi.dp(c, 4), 0);
        int gap = PanelUi.dp(c, 3);
        int cell = (c.getResources().getDisplayMetrics().widthPixels - PanelUi.dp(c, 8)) / cols - 2 * gap;
        for (File f : files) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(Stickers.isGif(f) ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
            iv.setPadding(Stickers.isGif(f) ? 0 : PanelUi.dp(c, 6), Stickers.isGif(f) ? 0 : PanelUi.dp(c, 6), Stickers.isGif(f) ? 0 : PanelUi.dp(c, 6), Stickers.isGif(f) ? 0 : PanelUi.dp(c, 6));
            iv.setBackground(PanelUi.round(c, PanelUi.a(t.key, 0.55f), 12));
            iv.setClipToOutline(true);
            Stickers.into(iv, f, cell);
            iv.setOnClickListener(v -> { if (Stickers.send(h, f) && tab == RECENT) { /* keep order until reopened */ } });
            iv.setOnLongClickListener(v -> { menu(f); return true; });
            PanelUi.press(iv);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = Stickers.isGif(f) ? cell * 3 / 4 : cell;
            lp.setMargins(gap, gap, gap, gap);
            g.addView(iv, lp);
        }
        return g;
    }

    /** Long-press menu over the panel. */
    void menu(File f) {
        FrameLayout dim = new FrameLayout(c);
        dim.setBackgroundColor(PanelUi.a(0xFF000000, 0.35f));
        dim.setOnClickListener(v -> removeView(dim));
        LinearLayout card = PanelUi.col(c);
        card.setPadding(PanelUi.dp(c, 8), PanelUi.dp(c, 8), PanelUi.dp(c, 8), PanelUi.dp(c, 8));
        card.setBackground(PanelUi.round(c, t.key, 18));
        card.setClickable(true);
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (Stickers.isGif(f)) {
            labels.add("إرسال GIF"); acts.add(() -> Stickers.send(h, f));
            boolean fav = Stickers.isFav(c, f);
            labels.add(fav ? "إزالة من المفضلة" : "إضافة إلى المفضلة"); acts.add(() -> Stickers.setFav(c, f, !fav));
            labels.add("تحويل إلى ملصق"); acts.add(() -> { File s = Stickers.gifToSticker(c, f); h.toast(s != null ? "حُفظ في «ملصقاتي»" : "تعذّر التحويل"); });
            if (Stickers.gifRecents(c).contains(f)) { labels.add("إزالة من سجل الاستخدام"); acts.add(() -> Stickers.removeGifRecent(c, f)); }
        } else {
            labels.add("إرسال"); acts.add(() -> Stickers.send(h, f));
            if (tab == RECENT) { labels.add("إزالة من الأخيرة"); acts.add(() -> Stickers.removeRecent(c, f)); }
        }
        if (tab == MINE || Stickers.isGif(f) && f.getName().startsWith("g_")) {
            labels.add("حذف"); acts.add(() -> { Stickers.delete(c, f); h.toast("حُذف"); });
        }
        for (int i = 0; i < labels.size(); i++) {
            final Runnable r = acts.get(i);
            TextView row = PanelUi.text(c, t, labels.get(i), 15, labels.get(i).equals("حذف") ? 0xFFE5484D : t.text, false);
            row.setPadding(PanelUi.dp(c, 16), PanelUi.dp(c, 11), PanelUi.dp(c, 16), PanelUi.dp(c, 11));
            row.setOnClickListener(v -> { removeView(dim); r.run(); render(); });
            card.addView(row, PanelUi.lp(-1, -2));
        }
        dim.addView(card, new LayoutParams(PanelUi.dp(c, 240), -2, Gravity.CENTER));
        addView(dim, new LayoutParams(-1, -1));
    }

    void make() {
        Intent i = new Intent(c, StickerMakerActivity.class);
        h.startActivity(i, true);
    }
}
