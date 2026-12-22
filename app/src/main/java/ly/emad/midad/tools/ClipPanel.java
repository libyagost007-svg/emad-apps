package ly.emad.midad.tools;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Clipboard panel: recent and pinned clips, folders, search, preview, edit, smart actions. */
final class ClipPanel {
    private static int savedScroll;
    private static long savedFolder = -1;

    private final Host h;
    private final Context c;
    private final KTheme t;
    private final TDb db;
    private final Ui.PanelRoot root;
    private LinearLayout body, folderRow;
    private ScrollView scroll;
    private boolean expandedRecent;
    private long folder; // -1 = all
    private Ui.IconView sortIcon, viewIcon;
    /** Pinned clips that can be dragged into a new order (in their shown order) and their card views. */
    private final List<TDb.Clip> dragOrder = new ArrayList<>();
    private final java.util.Map<Long, View> dragViews = new java.util.HashMap<>();

    static void open(Host h, boolean folders) {
        ClipPanel p = new ClipPanel(h, folders);
        h.showPanel(p.root, folders ? "مجلدات الحافظة" : "الحافظة");
    }

    private ClipPanel(Host h, boolean folders) {
        this.h = h; c = h.ctx(); t = h.theme(); db = TDb.get(c);
        if (folders && !Prefs.b(c, "clip_folders_enabled", false)) Prefs.put(c, "clip_folders_enabled", true);
        folder = Prefs.b(c, "clip_show_all", true) ? -1 : savedFolder;
        if (folders && folder < 0) {
            List<TDb.Folder> fs = db.folders();
            if (!fs.isEmpty()) folder = fs.get(0).id;
        }
        captureSystemClip();
        ClipImages.watchScreenshots(c);
        db.purgeOld(); // «مدة بقاء المنسوخ» (clip_keep)
        db.trimToMax(); // «أقصى عدد للمقاطع» (clip_max), after a smaller choice in settings
        ClipImages.trim(c);
        root = new Ui.PanelRoot(h);
        root.setContent(build());
        render();
        scroll.post(() -> scroll.scrollTo(0, savedScroll));
    }

    /** Fallback: the latest system clip may have been copied while the keyboard was closed. */
    private void captureSystemClip() {
        if (h.incognito() || !Prefs.b(c, "clip_history", true)) return;
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return;
            ClipDescription d = cm.getPrimaryClipDescription();
            if (d != null && d.getExtras() != null && d.getExtras().getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) return;
            long ts = d != null ? d.getTimestamp() : 0;
            if (ts != 0 && ts <= Prefs.get(c).getLong("tools_clip_seen", 0)) return;
            if (d != null && d.hasMimeType("image/*")) { ClipImages.fromClipboard(c); Prefs.put(c, "tools_clip_seen", ts); return; }
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return;
            CharSequence s = cd.getItemAt(0).getText();
            TDb.Clip last = db.latest();
            // already the newest (the keyboard saw the copy): adding it again would bring a pasted clip back on top
            if (s != null && s.toString().trim().length() > 0 && (last == null || !last.text.equals(s.toString()))) db.addClip(s.toString());
            Prefs.put(c, "tools_clip_seen", ts);
        } catch (Exception ignored) { }
    }

    private View build() {
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 6), Ui.px(c, 2));
        LinearLayout search = Ui.row(c);
        search.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 16)));
        search.setPadding(Ui.px(c, 10), 0, Ui.px(c, 10), 0);
        search.addView(new Ui.IconView(c, "search", Ui.sub(t), 16), Ui.lp(Ui.px(c, 20), Ui.px(c, 20)));
        TextView hint = Ui.text(c, t, "ابحث في الحافظة…", 13.5f, Ui.sub(t), false);
        hint.setPadding(Ui.px(c, 6), 0, 0, 0);
        search.addView(hint, Ui.lp(0, Ui.WC, 1));
        search.setOnClickListener(v -> { Ui.tap(v); openSearch(); });
        top.addView(search, Ui.lp(0, Ui.px(c, 32), 1));
        sortIcon = (Ui.IconView) Ui.iconBtn(h, "sort", 34, 19, "الترتيب", v -> {
            boolean old = !Prefs.b(c, "clip_oldest_first", false);
            Prefs.put(c, "clip_oldest_first", old);
            h.toast(old ? "الأقدم أولاً" : "الأحدث أولاً");
            render();
        });
        viewIcon = (Ui.IconView) Ui.iconBtn(h, Prefs.b(c, "clip_list", false) ? "grid" : "list", 34, 19, "طريقة العرض", v -> {
            boolean l = !Prefs.b(c, "clip_list", false);
            Prefs.put(c, "clip_list", l);
            viewIcon.set(l ? "grid" : "list", t.toolbarIcon);
            render();
        });
        View fold = Ui.iconBtn(h, "folder", 34, 19, "المجلدات", v -> {
            boolean on = !Prefs.b(c, "clip_folders_enabled", false);
            Prefs.put(c, "clip_folders_enabled", on);
            if (!on) { folder = -1; Prefs.put(c, "clip_show_all", true); }
            h.toast(on ? "مجلدات الحافظة مفعّلة" : "أُوقفت مجلدات الحافظة");
            render();
        });
        View clear = Ui.iconBtn(h, "trash", 34, 19, "مسح", v -> askClear());
        top.addView(sortIcon); top.addView(viewIcon); top.addView(fold); top.addView(clear);
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 38)));

        folderRow = Ui.row(c);
        HorizontalScrollView fs = Ui.chipStrip(c, folderRow);
        fs.setTag("folders");
        col.addView(fs, Ui.lp(Ui.MP, Ui.px(c, 40)));

        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        body = Ui.col(c);
        body.setPadding(Ui.px(c, 6), Ui.px(c, 2), Ui.px(c, 6), Ui.px(c, 8));
        scroll.addView(body);
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> savedScroll = y);
        col.addView(scroll, Ui.lp(Ui.MP, 0, 1));
        return col;
    }

    private void renderFolders() {
        folderRow.removeAllViews();
        View strip = (View) folderRow.getParent();
        boolean on = Prefs.b(c, "clip_folders_enabled", false);
        strip.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) return;
        addChip("الكل", folder < 0, v -> { folder = -1; Prefs.put(c, "clip_show_all", true); render(); }, null);
        for (TDb.Folder f : db.folders()) {
            addChip(f.name, folder == f.id, v -> {
                folder = f.id; savedFolder = f.id; Prefs.put(c, "clip_show_all", false); render();
            }, v -> { folderMenu(f); return true; });
        }
        addChip("＋ مجلد جديد", false, v -> newFolder(null), null);
    }

    private void addChip(String label, boolean sel, View.OnClickListener l, View.OnLongClickListener ll) {
        TextView ch = Ui.chip(h, label, sel, l);
        if (ll != null) ch.setOnLongClickListener(ll);
        LinearLayout.LayoutParams p = Ui.lp(Ui.WC, Ui.px(c, 30));
        p.setMarginEnd(Ui.px(c, 6));
        folderRow.addView(ch, p);
    }

    private void folderMenu(TDb.Folder f) {
        root.showOverlay(Ui.menu(h, root, f.name, new String[]{"إعادة تسمية", "حذف المجلد"}, new String[]{"edit", "trash"}, k -> {
            if (k == 0) newFolder(f);
            else Sheets.confirm(h, root, "حذف المجلد", "تبقى مقاطعه في الحافظة بدون مجلد.", "حذف", true, () -> {
                db.deleteFolder(f.id); if (folder == f.id) folder = -1; render();
            });
        }), true);
    }

    private void newFolder(TDb.Folder f) {
        Sheets.editor(h, root, f == null ? "مجلد جديد" : "إعادة تسمية", "اسم المجلد", f == null ? "" : f.name, false, "حفظ", name -> {
            if (name.trim().isEmpty()) return;
            boolean ok = f == null ? db.addFolder(name) >= 0 : db.renameFolder(f.id, name);
            if (!ok) h.toast("اسم المجلد مستخدم");
            render();
        });
    }

    private List<TDb.Clip> visible() {
        List<TDb.Clip> all = db.clips();
        List<TDb.Clip> out = new ArrayList<>();
        boolean foldersOn = Prefs.b(c, "clip_folders_enabled", false);
        for (TDb.Clip x : all) if (!foldersOn || folder < 0 || x.folder == folder) out.add(x);
        boolean oldest = Prefs.b(c, "clip_oldest_first", false);
        if (oldest) java.util.Collections.reverse(out);
        return out;
    }

    private void render() {
        renderFolders();
        body.removeAllViews();
        dragViews.clear(); dragOrder.clear();
        body.setClipChildren(false);
        List<TDb.Clip> list = visible();
        // «آخر نسخ»: the latest copy, until it is pasted or a newer one comes, sits above everything (pinned too)
        TDb.Clip top = db.top();
        if (top != null) {
            boolean in = false;
            for (int i = 0; i < list.size(); i++) if (list.get(i).id == top.id) { list.remove(i); in = true; break; }
            if (!in) top = null; // another folder is shown
        }
        List<TDb.Clip> pinned = new ArrayList<>(), recent = new ArrayList<>();
        for (TDb.Clip x : list) (x.pinned ? pinned : recent).add(x);
        pinned.sort((a, b) -> a.pos != b.pos ? Integer.compare(a.pos, b.pos) : Long.compare(b.at, a.at));
        if (list.isEmpty() && top == null) {
            body.addView(Sheets.empty(h, "الحافظة فارغة", "انسخ أي نص أو صورة وستظهر هنا. ثبّت المقاطع المهمة لتبقى دائماً."), Ui.lp(Ui.MP, Ui.px(c, 150)));
            return;
        }
        if (top != null) latestSection(top);
        if (Prefs.b(c, "clip_sections", true)) {
            dragOrder.addAll(pinned);
            boolean pinnedTop = Prefs.b(c, "clip_pinned_on_top", false);
            if (pinnedTop) { section("المثبّتة", pinned, false); section("الأحدث", recent, true); }
            else { section("الأحدث", recent, true); section("المثبّتة", pinned, false); }
        } else {
            List<TDb.Clip> one = new ArrayList<>();
            if (Prefs.b(c, "clip_pinned_first", true)) { one.addAll(pinned); one.addAll(recent); dragOrder.addAll(pinned); }
            else one.addAll(list);
            cards(one);
        }
    }

    /** The «آخر نسخ» card: one wide card with an accent edge and the time it was copied. */
    private void latestSection(TDb.Clip x) {
        LinearLayout head = Ui.row(c);
        head.setPadding(Ui.px(c, 6), Ui.px(c, 6), Ui.px(c, 6), Ui.px(c, 4));
        TextView tt = Ui.text(c, t, "آخر نسخ", 12.5f, t.accent, true);
        tt.setContentDescription("آخر نسخ");
        head.addView(tt, Ui.lp(0, Ui.WC, 1));
        head.addView(Ui.text(c, t, ago(x.at), 12f, Ui.sub(t), false));
        body.addView(head);
        View card = card(x, true);
        android.graphics.drawable.GradientDrawable edge = new android.graphics.drawable.GradientDrawable();
        edge.setCornerRadius(Ui.dp(c, 12));
        edge.setStroke(Ui.px(c, 1.5f), Ui.alpha(t.accent, 0.85f));
        card.setForeground(edge);
        card.setTag("clip_latest");
        body.addView(card, Ui.lpm(Ui.MP, Ui.WC, 0, 0, 0, Ui.px(c, 6)));
    }

    static String ago(long at) {
        long m = Math.max(0, (System.currentTimeMillis() - at) / 60_000L);
        if (m < 1) return "توا";
        if (m < 2) return "قبل دقيقة";
        if (m < 60) return "قبل " + m + (m <= 10 ? " دقائق" : " دقيقة");
        long hr = m / 60;
        if (hr < 2) return "قبل ساعة";
        if (hr < 24) return "قبل " + hr + (hr <= 10 ? " ساعات" : " ساعة");
        long d = hr / 24;
        return d < 2 ? "أمس" : "قبل " + d + (d <= 10 ? " أيام" : " يوم");
    }

    /** Pastes a clip and, when it was the «آخر نسخ» one, lets it drop into its normal place. */
    private void paste(TDb.Clip x) {
        TDb.Clip top = db.top();
        if (ClipImages.isImage(x.text)) ClipImages.paste(h, ClipImages.file(c, x.text)); else h.commit(x.text);
        db.pasted(x.id);
        if (top != null && top.id == x.id) render();
    }

    private void section(String title, List<TDb.Clip> items, boolean collapsible) {
        if (items.isEmpty()) return;
        LinearLayout head = Ui.row(c);
        head.setPadding(Ui.px(c, 6), Ui.px(c, 6), Ui.px(c, 6), Ui.px(c, 4));
        TextView tt = Ui.text(c, t, title + "  " + items.size(), 12.5f, Ui.sub(t), true);
        head.addView(tt, Ui.lp(0, Ui.WC, 1));
        if (!collapsible && items.size() > 1 && !dragOrder.isEmpty())
            head.addView(Ui.text(c, t, "اسحب ≡ باش ترتّب", 11.5f, Ui.sub(t), false));
        int limit = Prefs.b(c, "clip_list", false) ? 5 : 6;
        boolean more = collapsible && items.size() > limit;
        if (more) {
            TextView m = Ui.text(c, t, expandedRecent ? "عرض أقل" : "عرض المزيد", 12.5f, t.accent, false);
            m.setPadding(Ui.px(c, 8), Ui.px(c, 2), Ui.px(c, 8), Ui.px(c, 2));
            m.setOnClickListener(v -> { Ui.tap(v); expandedRecent = !expandedRecent; render(); });
            head.addView(m);
        }
        body.addView(head);
        cards(more && !expandedRecent ? items.subList(0, limit) : items);
    }

    private void cards(List<TDb.Clip> items) {
        boolean list = Prefs.b(c, "clip_list", false);
        if (list) {
            for (TDb.Clip x : items) body.addView(card(x, true), Ui.lpm(Ui.MP, Ui.WC, 0, 0, 0, Ui.px(c, 6)));
            return;
        }
        for (int i = 0; i < items.size(); i += 2) {
            LinearLayout r = Ui.row(c);
            r.setBaselineAligned(false);
            r.setClipChildren(false);
            r.addView(card(items.get(i), false), Ui.lpm(0, Ui.px(c, 76), 0, 0, Ui.px(c, 3), 0));
            ((LinearLayout.LayoutParams) r.getChildAt(0).getLayoutParams()).weight = 1;
            if (i + 1 < items.size()) {
                View b = card(items.get(i + 1), false);
                LinearLayout.LayoutParams p = Ui.lpm(0, Ui.px(c, 76), Ui.px(c, 3), 0, 0, 0); p.weight = 1;
                r.addView(b, p);
            } else {
                View sp = new View(c);
                LinearLayout.LayoutParams p = Ui.lpm(0, 1, Ui.px(c, 3), 0, 0, 0); p.weight = 1;
                r.addView(sp, p);
            }
            body.addView(r, Ui.lpm(Ui.MP, Ui.WC, 0, 0, 0, Ui.px(c, 6)));
        }
    }

    private View imageCard(TDb.Clip x, boolean list) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 12)));
        f.setClipToOutline(true);
        android.widget.ImageView iv = new android.widget.ImageView(c);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        iv.setContentDescription("صورة منسوخة");
        java.io.File file = ClipImages.file(c, x.text);
        int px = Ui.px(c, 120);
        new Thread(() -> { android.graphics.Bitmap b = ClipImages.thumb(file, px); if (b != null) iv.post(() -> iv.setImageBitmap(b)); }).start();
        f.addView(iv, new FrameLayout.LayoutParams(Ui.MP, list ? Ui.px(c, 70) : Ui.MP));
        if (x.pinned) {
            Ui.IconView pin = new Ui.IconView(c, "pin", t.accent, 13);
            f.addView(pin, new FrameLayout.LayoutParams(Ui.px(c, 20), Ui.px(c, 20), Gravity.TOP | Gravity.START));
        }
        f.setOnClickListener(v -> { Ui.tap(v); paste(x); });
        f.setOnLongClickListener(v -> { Ui.tap(v); imageMenu(x, file); return true; });
        draggable(f, x, list, () -> imageMenu(x, file));
        return f;
    }

    private void imageMenu(TDb.Clip x, java.io.File file) {
        List<String> labels = new ArrayList<>(), icons = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add("لصق"); icons.add("paste"); acts.add(() -> paste(x));
        labels.add(x.pinned ? "إلغاء التثبيت" : "تثبيت"); icons.add(x.pinned ? "pin_off" : "pin"); acts.add(() -> { db.pin(x.id, !x.pinned); render(); });
        if (Prefs.b(c, "clip_folders_enabled", false)) { labels.add("نقل إلى مجلد"); icons.add("folder"); acts.add(() -> moveToFolder(x)); }
        labels.add("حذف"); icons.add("trash"); acts.add(() -> { db.deleteClip(x.id); ClipImages.trim(c); render(); });
        root.showOverlay(Ui.menu(h, root, "صورة منسوخة", labels.toArray(new String[0]), icons.toArray(new String[0]), k -> acts.get(k).run()), true);
    }

    private View card(TDb.Clip x, boolean list) {
        if (ClipImages.isImage(x.text)) return imageCard(x, list);
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 12)));
        String shown = x.text.length() > 400 ? x.text.substring(0, 400) : x.text;
        TextView tv = Ui.text(c, t, list ? shown.replace('\n', ' ') : shown, 13.5f, t.text, false);
        tv.setMaxLines(list ? 2 : 3);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setLineSpacing(0, 1.04f);
        tv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        tv.setPaddingRelative(Ui.px(c, x.pinned ? 24 : 11), Ui.px(c, 9), Ui.px(c, canDrag(x) ? 28 : 11), Ui.px(c, 9));
        f.addView(tv, new FrameLayout.LayoutParams(Ui.MP, list ? Ui.WC : Ui.MP));
        if (list) f.setMinimumHeight(Ui.px(c, 44));
        if (x.pinned) {
            Ui.IconView pin = new Ui.IconView(c, "pin", t.accent, 13);
            f.addView(pin, new FrameLayout.LayoutParams(Ui.px(c, 20), Ui.px(c, 20), Gravity.TOP | Gravity.START));
        }
        f.setOnClickListener(v -> { Ui.tap(v); paste(x); });
        f.setOnLongClickListener(v -> { Ui.tap(v); menu(x); return true; });
        draggable(f, x, list, () -> menu(x));
        return f;
    }

    // ================================================================= reordering pinned clips by drag
    private boolean canDrag(TDb.Clip x) {
        if (!x.pinned || dragOrder.size() < 2) return false;
        for (TDb.Clip y : dragOrder) if (y.id == x.id) return true;
        return false;
    }

    /** Pinned cards: hold then drag (or drag the ≡ handle at once) to move the clip; the new order is saved on release.
     *  A hold without moving opens the menu as before; a tap pastes. */
    private void draggable(FrameLayout f, TDb.Clip x, boolean list, Runnable menu) {
        if (!canDrag(x)) return;
        dragViews.put(x.id, f);
        Ui.IconView handle = new Ui.IconView(c, "drag", Ui.sub(t), 16);
        handle.setContentDescription("اسحب لترتيب المثبّتة");
        f.addView(handle, new FrameLayout.LayoutParams(Ui.px(c, 26), Ui.px(c, 30), Gravity.CENTER_VERTICAL | Gravity.END));
        Drag d = new Drag(f, x, menu);
        f.setOnTouchListener(d.on(false));
        handle.setOnTouchListener(d.on(true));
    }

    private final class Drag {
        final FrameLayout card; final TDb.Clip clip; final Runnable menu;
        final int slop, holdMs = android.view.ViewConfiguration.getLongPressTimeout();
        final android.os.Handler hd = new android.os.Handler(android.os.Looper.getMainLooper());
        float downX, downY; int downScroll; boolean armed, dragging, moved; long target = -1;
        final Runnable hold;

        Drag(FrameLayout card, TDb.Clip clip, Runnable menu) {
            this.card = card; this.clip = clip; this.menu = menu;
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
            hold = () -> { arm(); Ui.tap(card); };
        }

        View.OnTouchListener on(boolean handle) {
            return (v, e) -> {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY(); downScroll = scroll.getScrollY();
                        armed = dragging = moved = false; target = -1;
                        if (handle) arm();
                        else { card.setPressed(true); hd.postDelayed(hold, holdMs); }
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        boolean far = Math.abs(dx) > slop || Math.abs(dy) > slop;
                        if (!armed) {
                            if (far) { moved = true; hd.removeCallbacks(hold); card.setPressed(false); }
                            return true;
                        }
                        if (far) dragging = true;
                        if (dragging) follow(e.getRawX(), e.getRawY());
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_UP: {
                        hd.removeCallbacks(hold);
                        card.setPressed(false);
                        if (dragging) drop();
                        else {
                            lift(false);
                            if (armed && !handle) menu.run();
                            else if (!armed && !moved) card.performClick();
                        }
                        armed = dragging = false;
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_CANCEL:
                        hd.removeCallbacks(hold);
                        card.setPressed(false);
                        armed = dragging = false;
                        lift(false); mark(-1);
                        return true;
                }
                return false;
            };
        }

        void arm() {
            armed = true;
            card.setPressed(false);
            if (card.getParent() != null) card.getParent().requestDisallowInterceptTouchEvent(true); // the panel stops scrolling
            lift(true);
        }

        void lift(boolean up) {
            View row = (View) card.getParent();
            float z = up ? Ui.dp(c, 8) : 0;
            card.setTranslationZ(z);
            if (row != null && row != body) row.setTranslationZ(z);
            card.animate().scaleX(up ? 1.04f : 1f).scaleY(up ? 1.04f : 1f).alpha(up ? 0.92f : 1f).setDuration(120).start();
            if (!up) { card.setTranslationX(0); card.setTranslationY(0); }
        }

        void follow(float rx, float ry) {
            // keep the panel scrolling while the finger is near its top or bottom edge
            int[] sl = new int[2]; scroll.getLocationOnScreen(sl);
            int edge = Ui.px(c, 36);
            if (ry < sl[1] + edge) scroll.scrollBy(0, -Ui.px(c, 10));
            else if (ry > sl[1] + scroll.getHeight() - edge) scroll.scrollBy(0, Ui.px(c, 10));
            card.setTranslationX(rx - downX);
            card.setTranslationY(ry - downY + (scroll.getScrollY() - downScroll));
            long best = -1; double bd = Double.MAX_VALUE;
            int[] p = new int[2];
            for (java.util.Map.Entry<Long, View> en : dragViews.entrySet()) {
                if (en.getKey() == clip.id) continue;
                View o = en.getValue();
                o.getLocationOnScreen(p);
                double cx = p[0] + o.getWidth() / 2.0, cy = p[1] + o.getHeight() / 2.0;
                boolean inside = rx >= p[0] && rx <= p[0] + o.getWidth() && ry >= p[1] && ry <= p[1] + o.getHeight();
                double dd = inside ? -1 : Math.hypot(rx - cx, ry - cy);
                if (dd < bd) { bd = dd; best = en.getKey(); }
            }
            // only snap to a card the finger is on or close to
            mark(bd <= Ui.px(c, 60) ? best : -1);
        }

        void mark(long id) {
            if (id == target) return;
            View old = dragViews.get(target);
            if (old != null) old.setForeground(null);
            target = id;
            View n = dragViews.get(id);
            if (n != null) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setCornerRadius(Ui.dp(c, 12));
                g.setStroke(Ui.px(c, 2), t.accent);
                g.setColor(Ui.alpha(t.accent, 0.12f));
                n.setForeground(g);
            }
        }

        void drop() {
            long to = target;
            mark(-1);
            lift(false);
            if (to < 0) return;
            List<Long> shown = new ArrayList<>();
            for (TDb.Clip y : dragOrder) shown.add(y.id);
            int from = shown.indexOf(clip.id), at = shown.indexOf(to);
            if (from < 0 || at < 0 || from == at) return;
            List<Long> moved = new ArrayList<>(shown);
            moved.remove(from);
            moved.add(at, clip.id);
            db.setPinnedOrder(mergeOrder(shown, moved));
            Ui.tap(card);
            render();
        }
    }

    /** The full pinned order with the shown ones (maybe one folder's) replaced in their own places by their new order. */
    private List<Long> mergeOrder(List<Long> shown, List<Long> moved) {
        List<TDb.Clip> all = new ArrayList<>();
        for (TDb.Clip y : db.clips()) if (y.pinned) all.add(y);
        all.sort((a, b) -> a.pos != b.pos ? Integer.compare(a.pos, b.pos) : Long.compare(b.at, a.at));
        java.util.Set<Long> set = new java.util.HashSet<>(shown);
        List<Long> out = new ArrayList<>();
        int k = 0;
        for (TDb.Clip y : all) out.add(set.contains(y.id) ? moved.get(k++) : y.id);
        return out;
    }

    private void menu(TDb.Clip x) {
        List<String> labels = new ArrayList<>(), icons = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add("لصق"); icons.add("paste"); acts.add(() -> paste(x));
        labels.add("معاينة"); icons.add("eye"); acts.add(() -> preview(x));
        labels.add(x.pinned ? "إلغاء التثبيت" : "تثبيت"); icons.add(x.pinned ? "pin_off" : "pin"); acts.add(() -> { db.pin(x.id, !x.pinned); render(); });
        if (x.pinned) {
            labels.add("نقل للأعلى"); icons.add("up"); acts.add(() -> { db.movePinned(x.id, -1); render(); });
            labels.add("نقل للأسفل"); icons.add("down"); acts.add(() -> { db.movePinned(x.id, 1); render(); });
        }
        labels.add("تعديل"); icons.add("edit"); acts.add(() -> Sheets.editor(h, root, "تعديل المقطع", "اكتب نص المقطع…", x.text, true, "حفظ", s -> {
            if (!s.trim().isEmpty()) { db.updateClip(x.id, s); render(); }
        }));
        if (Prefs.b(c, "clip_folders_enabled", false)) { labels.add("نقل إلى مجلد"); icons.add("folder"); acts.add(() -> moveToFolder(x)); }
        for (String a : ClipActions.forText(x.text)) {
            labels.add(ClipActions.label(a)); icons.add(ClipActions.icon(a)); acts.add(() -> ClipActions.run(a, x.text, h));
        }
        labels.add("نسخ"); icons.add("copy"); acts.add(() -> Edit.setClip(c, x.text, false));
        labels.add("حذف"); icons.add("trash"); acts.add(() -> { db.deleteClip(x.id); render(); });
        String title = x.text.length() > 80 ? x.text.substring(0, 80) + "…" : x.text;
        root.showOverlay(Ui.menu(h, root, title.replace('\n', ' '), labels.toArray(new String[0]), icons.toArray(new String[0]), k -> acts.get(k).run()), true);
    }

    private void moveToFolder(TDb.Clip x) {
        List<TDb.Folder> fs = db.folders();
        String[] labels = new String[fs.size() + 1];
        String[] icons = new String[fs.size() + 1];
        labels[0] = "بدون مجلد"; icons[0] = "close";
        for (int i = 0; i < fs.size(); i++) { labels[i + 1] = fs.get(i).name + (x.folder == fs.get(i).id ? "  ✓" : ""); icons[i + 1] = "folder"; }
        root.showOverlay(Ui.menu(h, root, "نقل إلى مجلد", labels, icons, k -> {
            db.setFolder(x.id, k == 0 ? 0 : fs.get(k - 1).id); render();
        }), true);
    }

    private void preview(TDb.Clip x) {
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 4), Ui.px(c, 2), Ui.px(c, 8), 0);
        top.addView(Ui.iconBtn(h, "back~", 34, 20, "رجوع", v -> root.closeOverlay()));
        top.addView(Ui.text(c, t, "معاينة المقطع", 14.5f, t.text, true), Ui.lp(0, Ui.WC, 1));
        top.addView(Ui.button(h, "نسخ", false, v -> { Edit.setClip(c, x.text, false); h.toast("نُسخ"); }), Ui.lpm(Ui.WC, Ui.px(c, 30), 0, 0, Ui.px(c, 6), 0));
        top.addView(Ui.button(h, "لصق", true, v -> { root.closeOverlay(); paste(x); }), Ui.lp(Ui.WC, Ui.px(c, 30)));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 40)));
        ScrollView sv = new ScrollView(c);
        TextView tv = Ui.text(c, t, x.text, 15, t.text, false);
        tv.setTextIsSelectable(false);
        tv.setLineSpacing(0, 1.25f);
        tv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        tv.setPadding(Ui.px(c, 14), Ui.px(c, 10), Ui.px(c, 14), Ui.px(c, 10));
        tv.setBackground(Ui.round(Ui.card(t), Ui.dp(c, 12)));
        sv.addView(tv);
        sv.setPadding(Ui.px(c, 8), 0, Ui.px(c, 8), Ui.px(c, 8));
        col.addView(sv, Ui.lp(Ui.MP, 0, 1));
        String[] acts = ClipActions.forText(x.text);
        if (acts.length > 0) {
            LinearLayout chips = Ui.row(c);
            for (String a : acts) {
                TextView ch = Ui.chip(h, ClipActions.label(a), false, v -> ClipActions.run(a, x.text, h));
                LinearLayout.LayoutParams p = Ui.lp(Ui.WC, Ui.px(c, 30)); p.setMarginEnd(Ui.px(c, 6));
                chips.addView(ch, p);
            }
            col.addView(Ui.chipStrip(c, chips), Ui.lp(Ui.MP, Ui.px(c, 40)));
        }
        root.showSheet(col);
    }

    private void askClear() {
        Runnable go = () -> { db.clearUnpinned(); h.toast("تم مسح سجل الحافظة"); render(); };
        if (Prefs.b(c, "clip_confirm_clear", true))
            Sheets.confirm(h, root, "مسح سجل الحافظة؟", "تُحذف كل المقاطع غير المثبّتة.", "مسح", true, go);
        else go.run();
    }

    private void openSearch() {
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 6), Ui.px(c, 4), Ui.px(c, 6), Ui.px(c, 2));
        top.addView(Ui.iconBtn(h, "back~", 34, 20, "رجوع", v -> root.closeOverlay()));
        Field f = new Field(h, "ابحث في الحافظة…", false);
        top.addView(f, Ui.lp(0, Ui.px(c, 34), 1));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 42)));
        LinearLayout res = Ui.row(c);
        HorizontalScrollView hs = Ui.chipStrip(c, res);
        col.addView(hs, Ui.lp(Ui.MP, Ui.px(c, 58)));
        MiniKeys keys = new MiniKeys(h);
        keys.setTarget(f);
        keys.setListener("بحث", () -> { });
        List<TDb.Clip> all = db.clips();
        f.onChange = () -> {
            res.removeAllViews();
            String q = f.value().trim().toLowerCase(Locale.ROOT);
            int n = 0;
            for (TDb.Clip x : all) {
                if (ClipImages.isImage(x.text)) continue;
                if (!q.isEmpty()) {
                    String tx = EmojiData.norm(x.text.toLowerCase(Locale.ROOT));
                    boolean ok = true;
                    for (String w : EmojiData.norm(q).split("\\s+")) if (!tx.contains(w)) { ok = false; break; }
                    if (!ok) continue;
                }
                TextView card = Ui.text(c, t, x.text.replace('\n', ' '), 13, t.text, false);
                card.setMaxLines(2); card.setEllipsize(TextUtils.TruncateAt.END);
                card.setPadding(Ui.px(c, 10), Ui.px(c, 6), Ui.px(c, 10), Ui.px(c, 6));
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 10)));
                card.setOnClickListener(v -> { Ui.tap(v); h.commit(x.text); db.pasted(x.id); });
                LinearLayout.LayoutParams p = Ui.lp(Ui.px(c, 150), Ui.px(c, 48)); p.setMarginEnd(Ui.px(c, 6));
                res.addView(card, p);
                if (++n >= 60) break;
            }
            if (n == 0) res.addView(Ui.text(c, t, q.isEmpty() ? "الحافظة فارغة" : "لا توجد مقاطع فيها «" + f.value().trim() + "»", 13, Ui.sub(t), false));
            Ui.scrollStart(hs);
        };
        f.onChange.run();
        col.addView(keys, Ui.lp(Ui.MP, 0, 1));
        root.showSheet(col);
    }
}
