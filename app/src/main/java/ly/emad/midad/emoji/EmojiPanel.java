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
    private final List<TextView> tabViews = new ArrayList<>();
    private final List<String> tabCats = new ArrayList<>();

    private String cat;
    private Map<String, List<String>> data;
    private String style = "system";
    private boolean fontOn;
    private String message;
    private boolean shown;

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
        grid.onScroll = this::scheduleChanged;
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
        root.addView(area, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), dp(2), dp(4), dp(4));
        back = button("أبج", true);
        back.setContentDescription("رجوع للحروف");
        back.setOnClickListener(v -> host.close());
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(52), dp(40));
        bl.setMarginEnd(dp(4));
        bar.addView(back, bl);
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
            showStatus("نحمّلوا شكل الإيموجي…");
            EmojiFonts.download(c, s, (pc, done, err) -> {
                if (!shown || !want.equals(style)) return;
                if (!done) {
                    showStatus(pc >= 0 ? "نحمّلوا شكل الإيموجي… " + pc + "٪" : "نحمّلوا شكل الإيموجي…");
                } else if (err != null) {
                    showStatus("ما تحمّلش شكل الإيموجي: " + err);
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
                        for (EmojiData.E x : e.getValue()) l.add(x.ch);
                        m.put(e.getKey(), Collections.unmodifiableList(l));
                    }
                } catch (Exception ignored) { }
                synchronized (CACHE) { CACHE.put(v, m); }
            }
            loadRecents(ac);
            final Map<String, List<String>> fm = m;
            h.post(() -> {
                if (!shown) return;
                data = fm;
                buildTabs();
                List<String> r = recentsCopy();
                select(cat != null && (data.containsKey(cat) || EmojiData.RECENT.equals(cat)) ? cat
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

    private static void addRecent(Context c, String e) {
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
        List<String> l = EmojiData.RECENT.equals(k) ? recentsCopy() : data == null ? null : data.get(k);
        grid.setItems(l == null ? new ArrayList<>() : new ArrayList<>(l), EmojiData.RECENT.equals(k) ? "اللي تستعمله يطلع هني" : null);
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

    // ------------------------------------------------------------------ typing
    private void type(String e) {
        try { host.editor().commit(e); } catch (Throwable ignored) { }
        addRecent(c, e);   // the recents tab itself is not reordered under his finger; it shows the new order next time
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
