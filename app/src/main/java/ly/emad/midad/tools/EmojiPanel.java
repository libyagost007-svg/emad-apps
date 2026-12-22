package ly.emad.midad.tools;

import android.content.Context;
import android.graphics.Color;
import android.icu.text.BreakIterator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Emoji panel: categories, recents, my page, tones, ×N repeat, Arabic/English search. */
final class EmojiPanel {
    private static final String[] CAT_ICONS = {"cat_recent", "cat_smileys", "cat_hearts", "cat_people", "cat_nature", "cat_food", "cat_activities",
            "cat_travel", "cat_objects", "cat_symbols", "cat_flags"};

    private final Host h;
    private final Context c;
    private final KTheme t;
    private final Ui.PanelRoot root;
    private EmojiGrid grid;
    private LinearLayout tabs;
    private final List<String> cats = new ArrayList<>();
    private int current;
    private LinearLayout repeatRow;
    private boolean pageMode, editMine;
    private LinkedHashSet<String> mineEdit;

    static void open(Host h) {
        EmojiPanel p = new EmojiPanel(h);
        h.showPanel(p.root, "الإيموجي");
    }

    private EmojiPanel(Host h) {
        this.h = h; c = h.ctx(); t = h.theme();
        root = new Ui.PanelRoot(h);
        EmojiData.load(c);
        pageMode = Prefs.b(c, "emoji_pages", false);
        // «صفحة إيموجي خاصة»: shown when it has emoji, before or after the recents (my_emoji_first, default before)
        boolean mineFirst = Prefs.b(c, "my_emoji_first", true);
        boolean hasMine = !EmojiData.mine(c).isEmpty();
        if (mineFirst && hasMine) cats.add("mine");
        for (String k : EmojiData.CATS) { cats.add(k); if (k.equals("recent") && !mineFirst && hasMine) cats.add("mine"); }
        root.setContent(build());
        List<String> rec = EmojiData.recents(c);
        // the panel opens on its first page (my page when it comes first, else the recents when there are some)
        int start = mineFirst && hasMine ? 0 : cats.indexOf(rec.isEmpty() ? "smileys" : "recent");
        final int s0 = start;
        grid.post(() -> select(s0, false));
    }

    private View build() {
        LinearLayout col = Ui.col(c);
        // ---- top row: search pill + repeat
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 2));
        LinearLayout search = Ui.row(c);
        search.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 16)));
        search.setPadding(Ui.px(c, 10), 0, Ui.px(c, 10), 0);
        search.addView(new Ui.IconView(c, "search", Ui.sub(t), 16), Ui.lp(Ui.px(c, 20), Ui.px(c, 20)));
        TextView hint = Ui.text(c, t, "ابحث عن إيموجي", 13.5f, Ui.sub(t), false);
        hint.setPadding(Ui.px(c, 6), 0, 0, 0);
        search.addView(hint, Ui.lp(0, Ui.WC, 1));
        search.setOnClickListener(v -> { Ui.tap(v); openSearch(); });
        top.addView(search, Ui.lp(0, Ui.px(c, 32), 1));
        // «تكرار الإيموجي»: after an emoji is typed, ×3 ×5 ×7 of it (emoji_repeat)
        repeatRow = Ui.row(c);
        repeatRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams rlp = Ui.lp(Ui.WC, Ui.px(c, 32));
        rlp.setMarginStart(Ui.px(c, 6));
        top.addView(repeatRow, rlp);
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 38)));

        // ---- grid
        grid = new EmojiGrid(c, t);
        grid.setPageMode(pageMode);
        grid.setListener(new EmojiGrid.Listener() {
            @Override public void onTap(String e, float x, float y) { tapped(e); }
            @Override public void onLongPress(String e, float x, float y) { longPressed(e, x, y); }
            @Override public void onSection(int i) { if (!pageMode && !editMine) highlight(i); }
            @Override public void onSwipePage(int dir) {
                if (editMine) return;
                int n = Math.max(0, Math.min(cats.size() - 1, current + dir));
                if (n != current) select(n, true);
            }
        });
        col.addView(grid, Ui.lp(Ui.MP, 0, 1));

        // ---- bottom strip: ABC | categories | delete
        LinearLayout bottom = Ui.row(c);
        bottom.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bottom.setPadding(Ui.px(c, 4), 0, Ui.px(c, 4), 0);
        if (Prefs.b(c, "emoji_abc", true)) {
            TextView abc = Ui.text(c, t, "en".equals(h.lang()) ? "ABC" : "أبج", 14, t.text, true);
            abc.setGravity(Gravity.CENTER);
            abc.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 9)));
            abc.setOnClickListener(v -> { Ui.tap(v); h.closePanel(); });
            bottom.addView(abc, Ui.lpm(Ui.px(c, 50), Ui.px(c, 32), 0, 0, Ui.px(c, 4), 0));
        }
        tabs = Ui.row(c);
        tabs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (int i = 0; i < cats.size(); i++) {
            final int k = i;
            String cat = cats.get(i);
            String icon = cat.equals("mine") ? "cat_mine" : CAT_ICONS[indexOf(EmojiData.CATS, cat)];
            Ui.IconView iv = new Ui.IconView(c, icon, Ui.sub(t), 19);
            iv.setContentDescription(cat.equals("mine") ? EmojiData.mineName(c) : EmojiData.CAT_NAMES[indexOf(EmojiData.CATS, cat)]);
            iv.setBackground(Ui.press(0, Ui.alpha(t.text, 0.10f), Ui.dp(c, 15)));
            iv.setOnClickListener(v -> { Ui.tap(v); if (editMine) finishEdit(); select(k, true); });
            tabs.addView(iv, Ui.lp(Ui.px(c, 32), Ui.px(c, 30)));
        }
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setFillViewport(true);
        FrameLayout fl = new FrameLayout(c);
        fl.addView(tabs, new FrameLayout.LayoutParams(Ui.WC, Ui.MP, Gravity.CENTER));
        hs.addView(fl, new FrameLayout.LayoutParams(Ui.MP, Ui.MP));
        bottom.addView(hs, Ui.lp(0, Ui.MP, 1));
        View del = deleteKey();
        bottom.addView(del, Ui.lpm(Ui.px(c, Prefs.b(c, "emoji_small_delete", false) ? 40 : 50), Ui.px(c, 32), Ui.px(c, 4), 0, 0, 0));
        col.addView(bottom, Ui.lp(Ui.MP, Ui.px(c, 40)));
        return col;
    }

    private static int indexOf(String[] a, String s) { for (int i = 0; i < a.length; i++) if (a[i].equals(s)) return i; return 0; }

    private View deleteKey() {
        Ui.IconView del = new Ui.IconView(c, "backspace", t.textFn, 20);
        del.setBackground(Ui.press(t.keyFn == 0 ? Ui.card(t) : t.keyFn, Ui.cardPressed(t), Ui.dp(c, 9)));
        del.setContentDescription("حذف");
        final Runnable[] rep = new Runnable[1];
        rep[0] = () -> { deleteOne(); del.postDelayed(rep[0], 70); };
        del.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: v.setPressed(true); Ui.tap(v); deleteOne(); v.postDelayed(rep[0], 400); return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: v.setPressed(false); v.removeCallbacks(rep[0]); return true;
            }
            return true;
        });
        return del;
    }

    private void deleteOne() {
        String before = h.textBefore(24);
        if (h.selected() != null && !h.selected().isEmpty()) { h.ic().commitText("", 1); return; }
        if (before == null || before.isEmpty()) { h.sendKey(android.view.KeyEvent.KEYCODE_DEL); return; }
        BreakIterator bi = BreakIterator.getCharacterInstance();
        bi.setText(before);
        int end = bi.last();
        int prev = bi.previous();
        int n = prev == BreakIterator.DONE ? 1 : end - prev;
        h.deleteBefore(Math.max(1, n));
    }

    /** Shows ×3 ×5 ×7 of the emoji just typed, or hides them. */
    private void updateRepeat() {
        if (repeatRow == null) return;
        repeatRow.removeAllViews();
        String e = EmojiBar.repeatable(h);
        if (e == null) { repeatRow.setVisibility(View.GONE); return; }
        for (int n : EmojiBar.REPEATS) {
            TextView chip = Ui.chip(h, e + " ×" + n, false, v -> { EmojiBar.repeat(h, e, n); updateRepeat(); });
            LinearLayout.LayoutParams lp = Ui.lp(Ui.WC, Ui.px(c, 32));
            lp.setMarginStart(Ui.px(c, 4));
            repeatRow.addView(chip, lp);
        }
        repeatRow.setVisibility(View.VISIBLE);
    }

    private List<EmojiGrid.Section> sections() {
        List<EmojiGrid.Section> l = new ArrayList<>();
        for (String cat : cats) l.add(section(cat));
        return l;
    }

    private EmojiGrid.Section section(String cat) {
        if (cat.equals("mine"))
            return new EmojiGrid.Section(EmojiData.mineName(c), toned(EmojiData.mine(c)), "صمّم صفحتك من الإعدادات ← الإيموجي ← صفحة إيموجي خاصة");
        int i = indexOf(EmojiData.CATS, cat);
        String empty = cat.equals("recent") ? "الإيموجي التي تستخدمها ستظهر هنا" : "";
        List<String> items = EmojiData.category(c, cat);
        return new EmojiGrid.Section(EmojiData.CAT_NAMES[i], cat.equals("recent") ? items : toned(items), empty);
    }

    private List<String> toned(List<String> l) {
        List<String> out = new ArrayList<>(l.size());
        for (String s : l) out.add(EmojiData.withTone(c, s));
        return out;
    }

    private void select(int i, boolean smooth) {
        current = i;
        if (editMine) return;
        if (pageMode) {
            List<EmojiGrid.Section> one = new ArrayList<>();
            one.add(section(cats.get(i)));
            grid.setSections(one);
            grid.scrollToSection(0, false);
            grid.setAlpha(0.4f); grid.animate().alpha(1f).setDuration(150).start();
        } else {
            if (!gridLoaded) { grid.setSections(sections()); gridLoaded = true; }
            grid.scrollToSection(i, smooth);
        }
        highlight(i);
        // long-press ⭐ opens my page editor
        View star = tabs.getChildAt(cats.indexOf("mine"));
        if (star != null) star.setOnLongClickListener(v -> { startEdit(); return true; });
    }
    private boolean gridLoaded;

    private void highlight(int i) {
        current = i;
        for (int k = 0; k < tabs.getChildCount(); k++) {
            Ui.IconView iv = (Ui.IconView) tabs.getChildAt(k);
            boolean on = k == i;
            iv.set(iv.name, on ? t.accent : Ui.sub(t));
            iv.setBackground(Ui.press(on ? Ui.alpha(t.accent, 0.16f) : 0, Ui.alpha(t.text, 0.10f), Ui.dp(c, 15)));
        }
    }

    private void tapped(String e) {
        if (editMine) {
            String b = EmojiData.base(c, e);
            if (mineEdit.contains(e)) mineEdit.remove(e);
            else if (mineEdit.contains(b)) mineEdit.remove(b);
            else if (mineEdit.size() >= EmojiData.MAX_MINE) { h.toast("وصلت إلى " + EmojiData.MAX_MINE + " إيموجي، احذف واحدة لتضيف غيرها"); return; }
            else mineEdit.add(e);
            grid.setMarked(mineEdit);
            editTitle.setText("اختر إيموجي صفحتك (" + mineEdit.size() + ")");
            return;
        }
        commit(e);
    }

    private void commit(String e) {
        h.commit(e);
        if (!h.incognito()) EmojiData.record(c, e);
        EmojiBar.typed(c, e);
        updateRepeat();
    }

    private void longPressed(String e, float x, float y) {
        if (editMine) return;
        String base = EmojiData.base(c, e);
        String[] tones = EmojiData.tones(c, base);
        if (tones == null) {
            // «إرسال الإيموجي كملصق بالضغط المطوّل»
            if (Prefs.b(c, "emoji_sticker_long_press", true)) { sendSticker(e); return; }
            if (cats.get(current).equals("recent")) {
                // remove from recents
                root.showOverlay(Ui.menu(h, root, e, new String[]{"إدراج", "حذف من المستخدمة مؤخراً"}, new String[]{"insert", "trash"}, k -> {
                    if (k == 0) commit(e);
                    else { List<String> r = EmojiData.recents(c); r.remove(e); Prefs.put(c, "recent_emoji", String.join(" ", r)); refreshGrid(); }
                }), true);
            }
            return;
        }
        showTones(base, tones, x, y);
    }

    /** Draws the emoji (in the chosen emoji style) on a 512 px transparent picture and sends it as a sticker. */
    private void sendSticker(String e) {
        try {
            int size = 512;
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(b);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            try { android.graphics.Typeface tf = ly.emad.midad.theme.EmojiStyles.typeface(c); if (tf != null) p.setTypeface(tf); } catch (Throwable ignored) { }
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            p.setTextSize(size * 0.78f);
            android.graphics.Rect bounds = new android.graphics.Rect();
            p.getTextBounds(e, 0, e.length(), bounds);
            float w = Math.max(1, bounds.width()), hh = Math.max(1, bounds.height());
            float scale = Math.min(1f, size * 0.9f / Math.max(w, hh));
            p.setTextSize(p.getTextSize() * scale);
            p.getTextBounds(e, 0, e.length(), bounds);
            cv.drawText(e, size / 2f, size / 2f - bounds.exactCenterY(), p);
            java.io.File sent = new java.io.File(ly.emad.midad.smart.Stickers.dir(c), "tmp_emoji_" + (System.currentTimeMillis() % 4) + ".png");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(sent)) { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
            if (ly.emad.midad.smart.Stickers.send(h, sent)) {
                ly.emad.midad.smart.Stickers.removeRecent(c, sent);
                if (!h.incognito()) EmojiData.record(c, e);
            }
        } catch (Throwable ex) { h.toast("تعذّر إرسال الملصق"); }
    }

    private void showTones(String base, String[] tones, float x, float y) {
        LinearLayout box = Ui.row(c);
        box.setBackground(Ui.round(t.dark ? 0xFF3A3A3C : 0xFFFFFFFF, Ui.dp(c, 14)));
        box.setElevation(Ui.dp(c, 8));
        box.setPadding(Ui.px(c, 4), Ui.px(c, 4), Ui.px(c, 4), Ui.px(c, 4));
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        String[] all = new String[tones.length + 1];
        all[0] = base; System.arraycopy(tones, 0, all, 1, tones.length);
        String chosen = EmojiData.withTone(c, base);
        for (String s : all) {
            TextView tv = Ui.text(c, t, s, 26, t.text, false);
            tv.setGravity(Gravity.CENTER);
            tv.setBackground(Ui.press(s.equals(chosen) ? Ui.alpha(t.accent, 0.2f) : 0, Ui.alpha(t.text, 0.12f), Ui.dp(c, 10)));
            tv.setOnClickListener(v -> {
                Ui.tap(v);
                EmojiData.setTone(c, base, s);
                root.closeOverlay();
                commit(s);
                refreshGrid();
            });
            box.addView(tv, Ui.lp(Ui.px(c, 44), Ui.px(c, 46)));
        }
        int w = Ui.px(c, 44 * all.length + 8);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, Ui.WC);
        int gx = (int) x, gy = (int) y + Ui.px(c, 38);
        lp.leftMargin = Math.max(Ui.px(c, 4), Math.min(root.getWidth() - w - Ui.px(c, 4), gx - w / 2));
        lp.topMargin = Math.max(Ui.px(c, 2), gy - Ui.px(c, 64));
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        box.setLayoutParams(lp);
        root.showOverlay(box, false);
    }

    private void refreshGrid() {
        if (pageMode) select(current, false);
        else { float keep = current; grid.setSections(sections()); grid.scrollToSection((int) keep, false); }
    }

    // ------------------------------------------------------------- my page editor
    private TextView editTitle;
    private void startEdit() {
        editMine = true;
        mineEdit = new LinkedHashSet<>(EmojiData.mine(c));
        LinearLayout bar = Ui.row(c);
        bar.setPadding(Ui.px(c, 10), 0, Ui.px(c, 8), 0);
        bar.setBackgroundColor(Ui.sheetBg(t));
        editTitle = Ui.text(c, t, "اختر إيموجي صفحتك (" + mineEdit.size() + ")", 14, t.text, true);
        bar.addView(editTitle, Ui.lp(0, Ui.WC, 1));
        bar.addView(Ui.button(h, "تم", true, v -> finishEdit()), Ui.lp(Ui.WC, Ui.px(c, 30)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.MP, Ui.px(c, 38), Gravity.TOP);
        bar.setLayoutParams(lp);
        root.showOverlay(bar, false);
        root.overlay.setOnClickListener(null);
        root.overlay.setClickable(false);
        List<EmojiGrid.Section> l = new ArrayList<>();
        for (String cat : EmojiData.CATS) if (!cat.equals("recent")) l.add(section(cat));
        grid.setSections(l);
        grid.setMarked(mineEdit);
        grid.scrollToSection(0, false);
        h.toast("اضغط على الإيموجي لإضافتها إلى صفحتك أو إزالتها");
    }

    private void finishEdit() {
        editMine = false;
        EmojiData.setMine(c, new ArrayList<>(mineEdit));
        root.closeOverlay();
        grid.setMarked(new java.util.HashSet<>());
        gridLoaded = false;
        select(cats.indexOf("mine"), false);
    }

    // ------------------------------------------------------------- search
    private void openSearch() {
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 6), Ui.px(c, 4), Ui.px(c, 6), Ui.px(c, 2));
        top.addView(Ui.iconBtn(h, "back~", 34, 20, "رجوع", v -> root.closeOverlay()));
        Field f = new Field(h, "ابحث عن إيموجي", false);
        top.addView(f, Ui.lp(0, Ui.px(c, 34), 1));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 42)));
        LinearLayout results = Ui.row(c);
        HorizontalScrollView hs = Ui.chipStrip(c, results);
        col.addView(hs, Ui.lp(Ui.MP, Ui.px(c, 48)));
        MiniKeys keys = new MiniKeys(h);
        keys.setTarget(f);
        keys.setListener("بحث", () -> { });
        f.onChange = () -> {
            results.removeAllViews();
            String q = f.value();
            List<String> r = q.trim().isEmpty() ? EmojiData.recents(c) : EmojiData.search(c, q);
            if (r.isEmpty() && !q.trim().isEmpty()) {
                TextView e = Ui.text(c, t, "لا توجد نتائج لـ «" + q.trim() + "»", 13, Ui.sub(t), false);
                results.addView(e);
                return;
            }
            for (String s : r) {
                TextView tv = Ui.text(c, t, s, 27, t.text, false);
                tv.setGravity(Gravity.CENTER);
                tv.setBackground(Ui.press(0, Ui.alpha(t.text, 0.12f), Ui.dp(c, 10)));
                tv.setOnClickListener(v -> { Ui.tap(v); commit(s); });
                results.addView(tv, Ui.lp(Ui.px(c, 46), Ui.px(c, 46)));
            }
            Ui.scrollStart(hs);
        };
        f.onChange.run();
        col.addView(keys, Ui.lp(Ui.MP, 0, 1));
        root.showSheet(col);
    }
}
