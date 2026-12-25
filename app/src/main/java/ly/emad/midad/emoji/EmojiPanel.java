package ly.emad.midad.emoji;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.kb.Panel;
import ly.emad.midad.kb.PanelHost;

/** The emoji panel: categories from assets/tools/emoji.txt plus «المستعملة مؤخراً», tap types the emoji, ⌫ deletes the one before
 *  the cursor, «أبج» goes back to the letters. Drawn in the {@code emoji_style} font (downloaded once, with a progress line, the
 *  first time the panel needs it). Exactly as tall as the host makes it. */
public final class EmojiPanel implements Panel {

    private final PanelHost host;
    private final Context c;
    private final int[] col;
    private final float d;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final LinearLayout root;
    private final EmojiGrid grid;
    private final TextView status, back, del;
    private final LinearLayout tabs;
    private TextView searchBtn;
    private final List<TextView> tabViews = new ArrayList<>();
    private final List<String> tabCats = new ArrayList<>();

    private String cat;
    private Map<String, List<String>> data;
    private String style = "system";
    private boolean fontOn;
    private String message;
    private boolean shown;
    private LinearLayout longBar;
    private String longFor;
    /** emoji → its skin-tone variants (from the emoji list). */
    private static final Map<String, List<String>> TONES = new HashMap<>();
    private static List<String> favs;

    public EmojiPanel(PanelHost host) {
        this.host = host;
        this.c = host.ctx();
        this.col = host.colors();
        this.d = c.getResources().getDisplayMetrics().density;

        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(col[0]);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        FrameLayout area = new FrameLayout(c);
        grid = new EmojiGrid(c, (col[3] & 0x00FFFFFF) | 0x44000000, col[2]);
        grid.listener = this::type;
        grid.longListener = this::onLong;
        grid.onScroll = this::scheduleChanged;
        grid.swipe = new EmojiGrid.Swipe() {
            // the pages run right to left like the tabs under them: the finger moving right brings in the page on the left
            @Override public boolean can(int dir) { int i = tabCats.indexOf(cat) + dir; return dir != 0 && i >= 0 && i < tabCats.size(); }
            @Override public void go(int dir) {
                if (dir != 0 && can(dir)) select(tabCats.get(tabCats.indexOf(cat) + dir));
                else host.changed();
            }
            @Override public void started() { hideLong(); }
        };
        area.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        status = new TextView(c);
        status.setTextSize(13);
        status.setTextColor(0xFFFFFFFF);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(14), dp(6), dp(14), dp(6));
        GradientDrawable sg = new GradientDrawable();
        sg.setCornerRadius(dp(16));
        sg.setColor((col[3] & 0x00FFFFFF) | 0xE6000000);
        status.setBackground(sg);
        status.setVisibility(View.GONE);
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sl.topMargin = dp(6);
        area.addView(status, sl);
        longBar = new LinearLayout(c);
        longBar.setOrientation(LinearLayout.HORIZONTAL);
        longBar.setGravity(Gravity.CENTER_VERTICAL);
        longBar.setPadding(dp(6), dp(4), dp(6), dp(4));
        GradientDrawable lg = new GradientDrawable();
        lg.setCornerRadius(dp(16));
        lg.setColor((col[1] & 0x00FFFFFF) | 0xF5000000);
        lg.setStroke(dp(1), col[3]);
        longBar.setBackground(lg);
        longBar.setElevation(dp(6));
        longBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        ll.setMargins(dp(6), 0, dp(6), dp(6));
        area.addView(longBar, ll);
        root.addView(area, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), dp(2), dp(4), dp(4));
        back = button("أبج", true);
        back.setContentDescription("العودة إلى الحروف");
        back.setOnClickListener(v -> host.close());
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(52), dp(40));
        bl.setMarginEnd(dp(4));
        bar.addView(back, bl);
        // 3.1.6: search by name, in Arabic or English, typed with the keyboard's own letters
        TextView find = button("⌕", false);
        find.setContentDescription("بحث");
        find.setOnClickListener(v -> host.emojiSearch());
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(dp(44), dp(40));
        fl.setMarginEnd(dp(4));
        bar.addView(find, fl);
        searchBtn = find;
        tabs = new LinearLayout(c);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        bar.addView(tabs, new LinearLayout.LayoutParams(0, dp(40), 1f));
        del = button("⌫", false);
        del.setContentDescription("حذف");
        del.setOnTouchListener(new Repeat());
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(52), dp(40));
        dl.setMarginStart(dp(4));
        bar.addView(del, dl);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }

    // ------------------------------------------------------------------ Panel
    @Override public View view() { return root; }

    @Override public String id() { return "emoji"; }

    @Override public void onShow() {
        shown = true;
        message = null;
        applyStyle();
        load();
    }

    @Override public void onHide() {
        shown = false;
        h.removeCallbacksAndMessages(null);
    }

    // ------------------------------------------------------------------ style
    private void applyStyle() {
        String s = host.src().s(Prefs.EMOJI_STYLE, "system");
        if (EmojiFonts.pack(s) == null || !EmojiFonts.supported(s)) s = "system";
        style = s;
        Typeface t = EmojiFonts.typeface(c, s);
        fontOn = t != null;
        grid.setTypefaceEmoji(t);
        for (TextView tv : tabViews) tv.setTypeface(t);
        if (!"system".equals(s) && !EmojiFonts.downloaded(c, s)) {
            final String want = s;
            showStatus("جارٍ تنزيل شكل الرموز التعبيرية…");
            EmojiFonts.download(c, s, (pc, done, err) -> {
                if (!shown || !want.equals(style)) return;
                if (!done) {
                    showStatus(pc >= 0 ? "جارٍ تنزيل شكل الرموز التعبيرية… " + pc + "٪" : "جارٍ تنزيل شكل الرموز التعبيرية…");
                } else if (err != null) {
                    showStatus("لم يُنزَّل شكل الرموز التعبيرية: " + err);
                    h.postDelayed(this::hideStatus, 4000);
                } else {
                    hideStatus();
                    applyStyle();
                    load();
                }
            });
        } else hideStatus();
    }

    private void showStatus(String s) {
        message = s;
        status.setText(s);
        status.setVisibility(View.VISIBLE);
        host.changed();
    }

    private void hideStatus() {
        message = null;
        status.setVisibility(View.GONE);
        host.changed();
    }

    // ------------------------------------------------------------------ data
    private static Handler io;
    private static final Map<Float, Map<String, List<String>>> CACHE = new HashMap<>();
    private static List<String> recents;

    private static synchronized Handler io() {
        if (io == null) {
            HandlerThread t = new HandlerThread("midad-emoji");
            t.start();
            io = new Handler(t.getLooper());
        }
        return io;
    }

    private void load() {
        final Typeface tf = fontOn ? EmojiFonts.typeface(c, style) : null;
        final Context ac = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        io().post(() -> {
            float v = maxVersion(tf);
            Map<String, List<String>> m;
            synchronized (CACHE) { m = CACHE.get(v); }
            if (m == null) {
                m = new java.util.LinkedHashMap<>();
                try (InputStreamReader r = new InputStreamReader(ac.getAssets().open("tools/emoji.txt"), StandardCharsets.UTF_8)) {
                    for (Map.Entry<String, List<EmojiData.E>> e : EmojiData.parse(r, v).entrySet()) {
                        List<String> l = new ArrayList<>();
                        for (EmojiData.E x : e.getValue()) {
                            l.add(x.ch);
                            if (!x.tones.isEmpty()) synchronized (TONES) { TONES.put(x.ch, new ArrayList<>(x.tones)); }
                        }
                        m.put(e.getKey(), Collections.unmodifiableList(l));
                    }
                } catch (Exception ignored) { }
                synchronized (CACHE) { CACHE.put(v, m); }
            }
            loadRecents(ac);
            loadFavs(ac);
            final Map<String, List<String>> fm = m;
            h.post(() -> {
                if (!shown) return;
                data = fm;
                buildTabs();
                List<String> r = recentsCopy();
                select(cat != null && (data.containsKey(cat) || EmojiData.RECENT.equals(cat) || EmojiData.FAV.equals(cat)) ? cat
                        : !r.isEmpty() ? EmojiData.RECENT : firstCat());
            });
        });
    }

    private String firstCat() { return data.isEmpty() ? EmojiData.RECENT : data.keySet().iterator().next(); }

    /** Highest emoji version the font (or the phone's own) draws. */
    static float maxVersion(Typeface tf) {
        Paint p = new Paint();
        if (tf != null) p.setTypeface(tf);
        String[][] probe = {{"16.0", "🫩"}, {"15.1", "🙂‍↔️"}, {"15.0", "🫨"}, {"14.0", "🫠"}, {"13.1", "😮‍💨"}, {"13.0", "🥲"}};
        for (String[] s : probe) {
            try { if (p.hasGlyph(s[1])) return Float.parseFloat(s[0]); } catch (Throwable ignored) { }
        }
        return 12.1f;
    }

    private static synchronized void loadRecents(Context c) {
        if (recents != null) return;
        String s = null;
        File f = new File(c.getFilesDir(), "emoji_recent.txt");
        if (f.isFile()) try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            s = new String(b.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception ignored) { }
        recents = EmojiData.parseRecents(s);
    }

    private static synchronized List<String> recentsCopy() { return recents == null ? new ArrayList<>() : new ArrayList<>(recents); }

    public static void addRecent(Context c, String e) {
        final String txt;
        synchronized (EmojiPanel.class) {
            if (recents == null) recents = new ArrayList<>();
            EmojiData.push(recents, e);
            txt = EmojiData.joinRecents(recents);
        }
        final File f = new File(c.getFilesDir(), "emoji_recent.txt");
        io().post(() -> {
            File tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(txt.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ex) { tmp.delete(); return; }
            if (!tmp.renameTo(f)) tmp.delete();
        });
    }

    // ------------------------------------------------------------------ tabs
    private void buildTabs() {
        tabs.removeAllViews();
        tabViews.clear();
        tabCats.clear();
        List<String> cats = new ArrayList<>();
        cats.add(EmojiData.FAV);
        cats.add(EmojiData.RECENT);
        cats.addAll(data.keySet());
        Typeface t = fontOn ? EmojiFonts.typeface(c, style) : null;
        for (String k : cats) {
            TextView tv = new TextView(c);
            tv.setText(EmojiData.icon(k));
            tv.setTextSize(17);
            tv.setGravity(Gravity.CENTER);
            tv.setTypeface(t);
            tv.setContentDescription(EmojiData.name(k));
            tv.setOnClickListener(v -> select(k));
            tabs.addView(tv, new LinearLayout.LayoutParams(0, -1, 1f));
            tabViews.add(tv);
            tabCats.add(k);
        }
    }

    private void select(String k) {
        cat = k;
        hideLong();
        List<String> l = EmojiData.RECENT.equals(k) ? recentsCopy() : EmojiData.FAV.equals(k) ? favsCopy() : data == null ? null : data.get(k);
        String empty = EmojiData.RECENT.equals(k) ? "يظهر هنا ما تستخدمه"
                : EmojiData.FAV.equals(k) ? "اضغط مطوّلًا على أي رمز تعبيري لإضافته هنا" : null;
        grid.setItems(l == null ? new ArrayList<>() : new ArrayList<>(l), empty);
        for (int i = 0; i < tabViews.size(); i++) {
            TextView tv = tabViews.get(i);
            boolean on = tabCats.get(i).equals(k);
            if (on) {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(12));
                g.setColor((col[3] & 0x00FFFFFF) | 0x40000000);
                tv.setBackground(g);
            } else tv.setBackground(null);
            tv.setAlpha(on ? 1f : 0.7f);
        }
        host.changed();
    }

    // ------------------------------------------------------------------ favourites and skin tones (long press)
    private static synchronized void loadFavs(Context c) {
        if (favs != null) return;
        String s = null;
        File f = new File(c.getFilesDir(), "emoji_fav.txt");
        if (f.isFile()) try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            s = new String(b.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception ignored) { }
        favs = new ArrayList<>();
        if (s != null) for (String x : s.trim().split("\\s+")) if (!x.isEmpty() && !favs.contains(x)) favs.add(x);
    }

    private static synchronized List<String> favsCopy() { return favs == null ? new ArrayList<>() : new ArrayList<>(favs); }

    private static synchronized boolean isFav(String e) { return favs != null && favs.contains(e); }

    /** Adds e to the end of his favourites (in the order he adds them) or takes it out. */
    private static void toggleFav(Context c, String e) {
        final String txt;
        synchronized (EmojiPanel.class) {
            if (favs == null) favs = new ArrayList<>();
            if (!favs.remove(e)) favs.add(e);
            txt = String.join(" ", favs);
        }
        final File f = new File(c.getFilesDir(), "emoji_fav.txt");
        io().post(() -> {
            File tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(txt.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ex) { tmp.delete(); return; }
            if (!tmp.renameTo(f)) tmp.delete();
        });
    }

    private void onLong(String e) {
        longFor = e;
        longBar.removeAllViews();
        List<String> tones;
        synchronized (TONES) { tones = TONES.get(e); }
        Typeface tf = fontOn ? EmojiFonts.typeface(c, style) : null;
        if (tones != null) {
            List<String> all = new ArrayList<>();
            all.add(e);
            all.addAll(tones);
            for (String t : all) {
                TextView tv = new TextView(c);
                tv.setText(t);
                tv.setTextSize(24);
                tv.setGravity(Gravity.CENTER);
                tv.setTypeface(tf);
                tv.setContentDescription("اكتب " + t);
                tv.setOnClickListener(v -> { hideLong(); type(t); });
                longBar.addView(tv, new LinearLayout.LayoutParams(0, dp(44), 1f));
            }
        } else {
            TextView tv = new TextView(c);
            tv.setText(e);
            tv.setTextSize(24);
            tv.setGravity(Gravity.CENTER);
            tv.setTypeface(tf);
            longBar.addView(tv, new LinearLayout.LayoutParams(dp(48), dp(44)));
        }
        boolean on = isFav(e);
        TextView fav = button(on ? "أزله من المفضلة" : "⭐ أضفه إلى المفضلة", !on);
        fav.setTextSize(13);
        fav.setContentDescription(on ? "أزله من المفضلة" : "أضفه إلى المفضلة");
        fav.setOnClickListener(v -> {
            toggleFav(c, e);
            hideLong();
            if (EmojiData.FAV.equals(cat)) select(cat);
            showStatus(on ? "أُزيل من المفضلة" : "أُضيف إلى المفضلة ⭐");
            h.postDelayed(this::hideStatus, 1500);
        });
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-2, dp(40));
        fl.setMarginStart(dp(6));
        longBar.addView(fav, fl);
        TextView x = button("✕", false);
        x.setContentDescription("إغلاق");
        x.setOnClickListener(v -> hideLong());
        LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(dp(40), dp(40));
        xl.setMarginStart(dp(4));
        longBar.addView(x, xl);
        longBar.setVisibility(View.VISIBLE);
        host.changed();
    }

    private void hideLong() {
        if (longBar == null || longBar.getVisibility() != View.VISIBLE) return;
        longBar.setVisibility(View.GONE);
        longFor = null;
        host.changed();
    }

    // ------------------------------------------------------------------ typing
    private void type(String e) {
        try { host.editor().commit(e); } catch (Throwable ignored) { }
        addRecent(c, e);   // the recents tab itself is not reordered under his finger; it shows the new order next time
        try { host.typedEmoji(e); } catch (Throwable ignored) { }
        host.changed();
    }

    /** Deletes the last character cluster (a whole emoji, flags and joined emoji included). */
    private void deleteOne() {
        CharSequence b;
        try { b = host.editor().before(32); } catch (Throwable t) { b = ""; }
        int n = 1;
        if (b != null && b.length() > 0) {
            BreakIterator it = BreakIterator.getCharacterInstance();
            String s = b.toString();
            it.setText(s);
            int end = it.last(), prev = it.previous();
            if (prev != BreakIterator.DONE) n = Math.max(1, end - prev);
        }
        try { host.editor().deleteBefore(n); } catch (Throwable ignored) { }
        host.changed();
    }

    /** ⌫ deletes on press, then repeats while held. */
    private final class Repeat implements View.OnTouchListener {
        private final Runnable rep = new Runnable() {
            @Override public void run() { deleteOne(); h.postDelayed(this, 70); }
        };

        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    deleteOne();
                    h.postDelayed(rep, 450);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    h.removeCallbacks(rep);
                    return true;
                default:
                    return true;
            }
        }
    }

    private final Runnable changedTask = () -> { if (shown) EmojiPanel.this.host.changed(); };

    private void scheduleChanged() {
        h.removeCallbacks(changedTask);
        h.postDelayed(changedTask, 150);
    }

    // ------------------------------------------------------------------ test lines (SPEC: emoji_style, emoji; plus controls)
    /** state.tsv: {@code emoji_style <s>}, {@code emoji_font <s> <0|1 drawn in that font>}, {@code emoji_tab <category>},
     *  {@code emoji <ch> <cx> <cy>} for the first 30 visible, {@code emoji_cat <category> <cx> <cy>} per tab,
     *  {@code emoji_back <cx> <cy>}, {@code emoji_del <cx> <cy>}, {@code emoji_msg <text>} while a progress/message line shows. */
    public void stateLines(StringBuilder sb) {
        sb.append("emoji_style ").append(host.src().s(Prefs.EMOJI_STYLE, "system")).append('\n');
        sb.append("emoji_font ").append(style).append(' ').append(fontOn ? 1 : 0).append('\n');
        if (cat != null) sb.append("emoji_tab ").append(cat).append('\n');
        sb.append("emoji_swipe ").append(grid.swipeLine).append('\n');
        int[] loc = new int[2];
        if (grid.getWidth() > 0 && grid.isShown()) {
            grid.getLocationOnScreen(loc);
            List<String> it = grid.items();
            int n = 0;
            for (int i = 0; i < it.size() && n < 30; i++) {
                float[] p = grid.center(i);
                if (p[1] < 0 || p[1] > grid.getHeight()) continue;
                sb.append("emoji ").append(it.get(i)).append(' ').append(Math.round(loc[0] + p[0])).append(' ')
                        .append(Math.round(loc[1] + p[1])).append('\n');
                n++;
            }
        }
        for (int i = 0; i < tabViews.size(); i++) line(sb, "emoji_cat " + tabCats.get(i), tabViews.get(i));
        line(sb, "emoji_back", back);
        line(sb, "emoji_del", del);
        if (searchBtn != null) line(sb, "emoji_search", searchBtn);
        if (longFor != null && longBar.getVisibility() == View.VISIBLE) {
            sb.append("emoji_long ").append(longFor).append('\n');
            for (int i = 0; i < longBar.getChildCount(); i++) {
                View v = longBar.getChildAt(i);
                CharSequence cd = v.getContentDescription();
                if (cd != null) line(sb, "emoji_long_btn " + cd.toString().replace(' ', '_'), v);
            }
        }
        synchronized (EmojiPanel.class) { sb.append("emoji_favs ").append(favs == null ? "" : String.join(" ", favs)).append('\n'); }
        if (message != null) sb.append("emoji_msg ").append(message.replace('\n', ' ').replace('\t', ' ')).append('\n');
    }

    private static void line(StringBuilder sb, String head, View v) {
        if (v == null || v.getWidth() <= 0 || !v.isShown()) return;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        sb.append(head).append(' ').append(loc[0] + v.getWidth() / 2).append(' ').append(loc[1] + v.getHeight() / 2).append('\n');
    }

    // ------------------------------------------------------------------ helpers
    private TextView button(String label, boolean accent) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(accent ? 15 : 19);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(accent ? 0xFFFFFFFF : col[2]);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(accent ? col[3] : col[1]);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), g, null));
        t.setClickable(true);
        t.setSoundEffectsEnabled(false);
        return t;
    }

    private int dp(float v) { return Math.round(v * d); }
}
