package ly.emad.midad.tools;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Host;
import ly.emad.midad.core.Prefs;
import ly.emad.midad.theme.KTheme;

/** Athkar (Hisn al-Muslim) panel: tabs الصباح · المساء · النوم · الكل; tap inserts the dhikr. */
final class AthkarPanel {
    static final class Item { final String title, text; final int count; Item(String title, String text, int count) { this.title = title; this.text = text; this.count = count; } }

    private static List<Item> morning, evening, sleep, all;

    static synchronized boolean load(Context c) {
        if (all != null) return true;
        try (InputStream in = c.getAssets().open("tools/athkar.json")) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            JSONObject o = new JSONObject(new String(bo.toByteArray(), StandardCharsets.UTF_8));
            morning = items(o.getJSONArray("morning"), null);
            evening = items(o.getJSONArray("evening"), null);
            sleep = items(o.getJSONArray("sleep"), null);
            List<Item> a = new ArrayList<>();
            JSONArray secs = o.getJSONArray("sections");
            for (int i = 0; i < secs.length(); i++) {
                JSONObject s = secs.getJSONObject(i);
                String title = s.getString("title");
                a.add(new Item(title, null, 0));
                a.addAll(items(s.getJSONArray("items"), title));
            }
            all = a;
            return true;
        } catch (Exception e) { return false; }
    }

    private static List<Item> items(JSONArray a, String title) throws org.json.JSONException {
        List<Item> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) { JSONObject x = a.getJSONObject(i); l.add(new Item(title, x.getString("t"), x.optInt("c", 1))); }
        return l;
    }

    static List<Item> allItems() { return all; }

    /** Full text of a named dhikr for bar suggestions (e.g. «آية الكرسي»), or null. */
    static String byName(Context c, String name) {
        if (!load(c)) return null;
        for (Item i : all) if (i.text == null && i.title.equals(name)) {
            int k = all.indexOf(i) + 1;
            return k < all.size() && all.get(k).text != null ? all.get(k).text : null;
        }
        return null;
    }

    private static final String[] TABS = {"الصباح", "المساء", "النوم", "الكل"};

    static void open(Host h) {
        Context c = h.ctx();
        KTheme t = h.theme();
        Ui.PanelRoot root = new Ui.PanelRoot(h);
        if (!load(c)) { h.toast("تعذّر تحميل الأذكار"); return; }
        LinearLayout col = Ui.col(c);
        LinearLayout tabs = Ui.row(c);
        tabs.setPadding(Ui.px(c, 8), Ui.px(c, 4), Ui.px(c, 8), Ui.px(c, 4));
        List<Item> data = new ArrayList<>();
        ListView lv = new ListView(c);
        lv.setDivider(null);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        lv.setVerticalScrollBarEnabled(false);
        lv.setPadding(Ui.px(c, 8), 0, Ui.px(c, 8), Ui.px(c, 6));
        lv.setClipToPadding(false);
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return data.size(); }
            @Override public Object getItem(int p) { return data.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public int getViewTypeCount() { return 2; }
            @Override public int getItemViewType(int p) { return data.get(p).text == null ? 1 : 0; }
            @Override public View getView(int p, View v, ViewGroup parent) {
                Item it = data.get(p);
                if (it.text == null) {
                    TextView tv = v instanceof TextView ? (TextView) v : Ui.text(c, t, "", 13, t.accent, true);
                    tv.setText(it.title);
                    tv.setPadding(Ui.px(c, 8), Ui.px(c, 12), Ui.px(c, 8), Ui.px(c, 4));
                    return tv;
                }
                Card cd = v instanceof Card ? (Card) v : new Card(h, root);
                cd.bind(it);
                return cd;
            }
        };
        lv.setAdapter(ad);
        int start = Prefs.i(c, "athkar_tab", defaultTab());
        TextView[] chips = new TextView[TABS.length];
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            chips[i] = Ui.chip(h, TABS[i], false, v -> select(h, k, chips, data, ad, lv));
            tabs.addView(chips[i], Ui.lpm(0, Ui.px(c, 30), Ui.px(c, 3), 0, Ui.px(c, 3), 0));
            ((LinearLayout.LayoutParams) chips[i].getLayoutParams()).weight = 1;
        }
        col.addView(tabs, Ui.lp(Ui.MP, Ui.px(c, 40)));
        col.addView(lv, Ui.lp(Ui.MP, 0, 1));
        select(h, start, chips, data, ad, lv);
        root.setContent(col);
        h.showPanel(root, "الأذكار");
    }

    private static int defaultTab() {
        int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return hr >= 3 && hr < 13 ? 0 : hr >= 13 && hr < 21 ? 1 : 2;
    }

    private static void select(Host h, int k, TextView[] chips, List<Item> data, BaseAdapter ad, ListView lv) {
        KTheme t = h.theme(); Context c = h.ctx();
        Prefs.put(c, "athkar_tab", k);
        for (int i = 0; i < chips.length; i++) {
            boolean on = i == k;
            chips[i].setTextColor(on ? t.accentText : t.text);
            chips[i].setBackground(Ui.press(on ? t.accent : Ui.card(t), on ? Ui.mix(t.accent, 0xFF000000, 0.15f) : Ui.cardPressed(t), Ui.dp(c, 16)));
        }
        data.clear();
        data.addAll(k == 0 ? morning : k == 1 ? evening : k == 2 ? sleep : all);
        ad.notifyDataSetChanged();
        lv.setSelection(0);
    }

    private static final class Card extends FrameLayout {
        final TextView tv, badge; Item it; final Host h;
        Card(Host h, Ui.PanelRoot root) {
            super(h.ctx());
            this.h = h;
            Context c = h.ctx(); KTheme t = h.theme();
            setPadding(Ui.px(c, 4), Ui.px(c, 3), Ui.px(c, 4), Ui.px(c, 3));
            FrameLayout in = new FrameLayout(c);
            in.setBackground(Ui.press(Ui.card(t), Ui.cardPressed(t), Ui.dp(c, 14)));
            tv = Ui.text(c, t, "", 15, t.text, false);
            tv.setLineSpacing(Ui.dp(c, 6), 1f);
            tv.setMaxLines(4);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setTextDirection(TEXT_DIRECTION_RTL);
            tv.setPadding(Ui.px(c, 14), Ui.px(c, 10), Ui.px(c, 14), Ui.px(c, 10));
            in.addView(tv, new LayoutParams(Ui.MP, Ui.WC));
            badge = Ui.text(c, t, "", 11.5f, t.accent, true);
            badge.setBackground(Ui.round(Ui.alpha(t.accent, 0.14f), Ui.dp(c, 9)));
            badge.setPadding(Ui.px(c, 7), Ui.px(c, 2), Ui.px(c, 7), Ui.px(c, 2));
            LayoutParams bp = new LayoutParams(Ui.WC, Ui.WC, Gravity.BOTTOM | Gravity.LEFT);
            bp.setMargins(Ui.px(c, 8), 0, 0, Ui.px(c, 6));
            in.addView(badge, bp);
            addView(in, new LayoutParams(Ui.MP, Ui.WC));
            in.setOnClickListener(v -> { Ui.tap(v); h.commit(it.text); });
            in.setOnLongClickListener(v -> { preview(h, root, it); return true; });
        }
        void bind(Item i) {
            it = i;
            tv.setText(i.text);
            badge.setVisibility(i.count > 1 ? VISIBLE : GONE);
            badge.setText("×" + i.count);
        }
    }

    private static void preview(Host h, Ui.PanelRoot root, Item it) {
        Context c = h.ctx(); KTheme t = h.theme();
        LinearLayout col = Ui.col(c);
        LinearLayout top = Ui.row(c);
        top.setPadding(Ui.px(c, 4), Ui.px(c, 2), Ui.px(c, 8), 0);
        top.addView(Ui.iconBtn(h, "back~", 34, 20, "رجوع", v -> root.closeOverlay()));
        top.addView(Ui.text(c, t, it.count > 1 ? "يُقال " + it.count + " مرات" : "الذكر", 14, t.text, true), Ui.lp(0, Ui.WC, 1));
        top.addView(Ui.button(h, "إدراج", true, v -> { root.closeOverlay(); h.commit(it.text); }), Ui.lp(Ui.WC, Ui.px(c, 30)));
        col.addView(top, Ui.lp(Ui.MP, Ui.px(c, 40)));
        ScrollView sv = new ScrollView(c);
        TextView tv = Ui.text(c, t, it.text, 16, t.text, false);
        tv.setLineSpacing(Ui.dp(c, 8), 1f);
        tv.setPadding(Ui.px(c, 16), Ui.px(c, 8), Ui.px(c, 16), Ui.px(c, 12));
        sv.addView(tv);
        col.addView(sv, Ui.lp(Ui.MP, 0, 1));
        root.showSheet(col);
    }
}
