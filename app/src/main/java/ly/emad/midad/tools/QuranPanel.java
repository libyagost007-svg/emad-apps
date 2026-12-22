package ly.emad.midad.tools;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Quran verses: daily shuffled short verses or the whole Quran in order, surah jump, diacritics-insensitive search. */
final class QuranPanel {
    // ---------------------------------------------------------------- data (assets/tools/quran.txt)
    static final String[] NAMES = new String[115];
    private static int[] sura, aya;
    private static String[] text, plain;
    private static int[] firstOfSura;

    static synchronized boolean load(Context c) {
        if (text != null) return true;
        List<int[]> refs = new ArrayList<>();
        List<String> tx = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("tools/quran.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\t", 3);
                if (p.length < 3) continue;
                if (p[0].equals("S")) { NAMES[Integer.parseInt(p[1])] = p[2]; continue; }
                refs.add(new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])});
                tx.add(p[2]);
            }
        } catch (Exception e) { return false; }
        int n = tx.size();
        sura = new int[n]; aya = new int[n]; text = tx.toArray(new String[0]);
        firstOfSura = new int[115];
        for (int i = n - 1; i >= 0; i--) { sura[i] = refs.get(i)[0]; aya[i] = refs.get(i)[1]; firstOfSura[sura[i]] = i; }
        return true;
    }

    static String plain(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= 0x0610 && ch <= 0x061A || ch >= 0x064B && ch <= 0x065F || ch == 0x0670 || ch >= 0x06D6 && ch <= 0x06ED || ch == 0x0640) continue;
            switch (ch) {
                case 'ٱ': case 'أ': case 'إ': case 'آ': ch = 'ا'; break;
                case 'ى': ch = 'ي'; break;
                case 'ة': ch = 'ه'; break;
                case 'ؤ': ch = 'و'; break;
                case 'ئ': ch = 'ي'; break;
                default: break;
            }
            b.append(ch);
        }
        return b.toString().replaceAll("\\s+", " ");
    }

    private static synchronized void buildPlain() {
        if (plain != null) return;
        String[] p = new String[text.length];
        for (int i = 0; i < text.length; i++) p[i] = plain(text[i]);
        plain = p;
    }

    static int count() { return text == null ? 0 : text.length; }
    static int suraOf(int i) { return sura[i]; }
    static int ayaOf(int i) { return aya[i]; }
    static String textOf(int i) { return text[i]; }
    static int firstIndex(int s) { return s >= 1 && s <= 114 ? firstOfSura[s] : -1; }

    static String ref(int i) { return "سورة " + NAMES[sura[i]] + "، الآية " + aya[i]; }
    static String insertText(int i) { return "﴿" + text[i] + "﴾ [سورة " + NAMES[sura[i]] + ": " + aya[i] + "]"; }

    // ---------------------------------------------------------------- panel
    private final Host h; private final Context c; private final KTheme t;
    private final Ui.PanelRoot root;
    private ListView list;
    private final List<Integer> items = new ArrayList<>();
    private Adapter adapter;
    private Ui.IconView modeIcon;
    private static int savedPos;

    static void open(Host h) { QuranPanel p = new QuranPanel(h); h.showPanel(p.root, "آية قرآنية"); }

    private QuranPanel(Host h) {
        this.h = h; c = h.ctx(); t = h.theme();
        root = new Ui.PanelRoot(h);
        root.setContent(build());
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok = load(c);
            main.post(() -> { if (ok) fill(); else h.toast("تعذّر تحميل الآيات"); });
            if (ok) buildPlain();
        }).start();
    }

    private boolean ordered() { return Prefs.b(c, "quran_ordered", false); }

    private View build() {
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 6), Ui.px(c, 2));
        LinearLayout search = Ui.row(c);
        search.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 16)));
        search.setPadding(Ui.px(c, 10), 0, Ui.px(c, 10), 0);
        search.addView(new Ui.IconView(c, "search", Ui.sub(t), 16), Ui.lp(Ui.px(c, 20), Ui.px(c, 20)));
        TextView hint = Ui.text(c, t, "ابحث في الآيات…", 13.5f, Ui.sub(t), false);
        hint.setPadding(Ui.px(c, 6), 0, 0, 0);
        search.addView(hint, Ui.lp(0, Ui.WC, 1));
        search.setOnClickListener(v -> { Ui.tap(v); if (text != null) openSearch(); });
        top.addView(search, Ui.lp(0, Ui.px(c, 32), 1));
        modeIcon = (Ui.IconView) Ui.iconBtn(h, ordered() ? "ordered" : "shuffle", 34, 19, "الترتيب", v -> {
            boolean o = !ordered();
            Prefs.put(c, "quran_ordered", o);
            modeIcon.set(o ? "ordered" : "shuffle", t.toolbarIcon);
            h.toast(o ? "الآيات بترتيب المصحف" : "آيات مختارة عشوائياً");
            savedPos = 0;
            fill();
        });
        top.addView(modeIcon);
        top.addView(Ui.iconBtn(h, "quran", 34, 19, "السور", v -> { if (text != null) pickSura(); }));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 38)));
        list = new ListView(c);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setPadding(Ui.px(c, 8), 0, Ui.px(c, 8), Ui.px(c, 6));
        list.setClipToPadding(false);
        adapter = new Adapter(items);
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int vis, int total) { savedPos = first; }
        });
        col.addView(list, Ui.lp(Ui.MP, 0, 1));
        return col;
    }

    private void fill() {
        items.clear();
        if (ordered()) { for (int i = 0; i < text.length; i++) items.add(i); }
        else {
            for (int i = 0; i < text.length; i++) if (text[i].length() <= 230 && text[i].length() >= 25) items.add(i);
            Calendar cal = Calendar.getInstance();
            Collections.shuffle(items, new Random(cal.get(Calendar.YEAR) * 1000L + cal.get(Calendar.DAY_OF_YEAR)));
        }
        adapter.notifyDataSetChanged();
        list.setSelection(Math.min(savedPos, Math.max(0, items.size() - 1)));
    }

    private final class Adapter extends BaseAdapter {
        final List<Integer> data;
        Adapter(List<Integer> d) { data = d; }
        @Override public int getCount() { return data.size(); }
        @Override public Object getItem(int p) { return data.get(p); }
        @Override public long getItemId(int p) { return data.get(p); }
        @Override public View getView(int p, View v, ViewGroup parent) {
            Card cd = v instanceof Card ? (Card) v : new Card();
            cd.bind(data.get(p));
            return cd;
        }
    }

    private final class Card extends LinearLayout {
        final TextView verse, refv; int idx;
        Card() {
            super(c);
            setOrientation(VERTICAL);
            setPadding(Ui.px(c, 6), Ui.px(c, 3), Ui.px(c, 6), Ui.px(c, 3));
            LinearLayout in = Ui.col(c);
            in.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 14)));
            in.setPadding(Ui.px(c, 14), Ui.px(c, 10), Ui.px(c, 14), Ui.px(c, 9));
            verse = Ui.text(c, t, "", 17, t.text, false);
            verse.setLineSpacing(Ui.dp(c, 9), 1f);
            verse.setGravity(Gravity.START);
            verse.setTextDirection(TEXT_DIRECTION_RTL);
            refv = Ui.text(c, t, "", 12, Ui.sub(t), false);
            refv.setPadding(0, Ui.px(c, 6), 0, 0);
            in.addView(verse); in.addView(refv);
            addView(in, new LayoutParams(Ui.MP, Ui.WC));
            in.setOnClickListener(x -> { Ui.tap(x); h.commit(insertText(idx)); });
            in.setOnLongClickListener(x -> {
                root.showOverlay(Ui.menu(h, root, ref(idx), new String[]{"إدراج مع اسم السورة", "إدراج الآية فقط", "نسخ"}, new String[]{"insert", "quran", "copy"}, k -> {
                    if (k == 0) h.commit(insertText(idx));
                    else if (k == 1) h.commit("﴿" + text[idx] + "﴾");
                    else { Edit.setClip(c, insertText(idx), false); h.toast("نُسخت الآية"); }
                }), true);
                return true;
            });
        }
        void bind(int i) { idx = i; verse.setText("﴿" + text[i] + "﴾"); refv.setText(ref(i)); }
    }

    private void pickSura() {
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 4), Ui.px(c, 2), Ui.px(c, 8), 0);
        top.addView(Ui.iconBtn(h, "back~", 34, 20, "رجوع", v -> root.closeOverlay()));
        top.addView(Ui.text(c, t, "اختر السورة", 14.5f, t.text, true), Ui.lp(0, Ui.WC, 1));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 38)));
        Flow f = new Flow(c, Ui.px(c, 6));
        f.setPadding(Ui.px(c, 8), Ui.px(c, 2), Ui.px(c, 8), Ui.px(c, 8));
        for (int s = 1; s <= 114; s++) {
            final int k = s;
            TextView ch = Ui.chip(h, s + ". " + NAMES[s], false, v -> {
                root.closeOverlay();
                if (!ordered()) { Prefs.put(c, "quran_ordered", true); modeIcon.set("ordered", t.toolbarIcon); }
                savedPos = firstOfSura[k];
                fill();
            });
            ch.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.px(c, 32)));
            f.addView(ch);
        }
        ScrollView sv = new ScrollView(c);
        sv.addView(f);
        col.addView(sv, Ui.lp(Ui.MP, 0, 1));
        root.showSheet(col);
    }

    private void openSearch() {
        buildPlain();
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 6), Ui.px(c, 4), Ui.px(c, 6), Ui.px(c, 2));
        top.addView(Ui.iconBtn(h, "back~", 34, 20, "رجوع", v -> root.closeOverlay()));
        Field f = new Field(h, "ابحث في الآيات…", false);
        top.addView(f, Ui.lp(0, Ui.px(c, 34), 1));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 42)));
        List<Integer> found = new ArrayList<>();
        ListView lv = new ListView(c);
        lv.setDivider(null);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        lv.setPadding(Ui.px(c, 8), 0, Ui.px(c, 8), 0);
        Adapter ad = new Adapter(found);
        lv.setAdapter(ad);
        TextView empty = Ui.text(c, t, "", 13, Ui.sub(t), false);
        empty.setGravity(Gravity.CENTER);
        lv.setEmptyView(empty);
        android.widget.FrameLayout box = new android.widget.FrameLayout(c);
        box.addView(lv); box.addView(empty);
        col.addView(box, Ui.lp(Ui.MP, 0, 1));
        MiniKeys keys = new MiniKeys(h);
        keys.setTarget(f);
        keys.setListener("بحث", () -> { });
        f.onChange = () -> {
            found.clear();
            String q = plain(f.value().trim());
            if (q.length() >= 2) {
                String[] words = q.split(" ");
                for (int i = 0; i < plain.length && found.size() < 150; i++) {
                    String p = plain[i], sn = NAMES[sura[i]] == null ? "" : plain(NAMES[sura[i]]);
                    boolean ok = true;
                    for (String w : words) if (!p.contains(w) && !sn.contains(w)) { ok = false; break; }
                    if (ok) found.add(i);
                }
                empty.setText(found.isEmpty() ? "لا توجد آية فيها «" + f.value().trim() + "»" : "");
            } else empty.setText("اكتب كلمة من الآية أو اسم السورة");
            ad.notifyDataSetChanged();
        };
        f.onChange.run();
        col.addView(keys, Ui.lp(Ui.MP, Ui.px(c, 150)));
        root.showSheet(col);
    }
}
