package ly.emad.midad.kb;

import android.content.Context;
import android.content.res.Configuration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ly.emad.midad.core.Prefs;
import ly.emad.midad.tools.Tools;

/** Key designs («ترتيب الأزرار»): a whole keyboard order that the builder (Layouts) follows — Arabic / English letter rows, digit
 *  order, bottom-row order (one per language optional), symbol rows, toolbar order, per-key changes (width, hidden, merged letter,
 *  long-press list, other text, action, long-press command, colours, end-of-word letter), added keys, uniform size, row heights and
 *  extra rows, per-key height / text size. Built-in presets: مِداد (the default, preset_midad), الترتيب الأصلي (id ""), آيفون,
 *  مايكروسوفت, الكمبيوتر, العربية 2.
 *  Prefs: "key_design" = id of the design in use (portrait), "key_design_landscape" = "same" or an id, "key_designs" = JSON array of
 *  the user's designs, "theme_design" = optional design of the theme (its "parts" replace the user's). Owner: kb. */
public final class Designs {
    private Designs() { }

    /** Our default (a fresh install, and anyone who never picked a design): his phone's order (see MIDAD below). */
    public static final String P_MIDAD = "preset_midad", DEFAULT_ID = P_MIDAD;
    public static final String P_IPHONE = "preset_iphone", P_MICROSOFT = "preset_microsoft", P_PC = "preset_pc", P_ARABIC2 = "preset_arabic2";
    /** Bottom-row slots in their default order. */
    public static final List<String> BOTTOM = Collections.unmodifiableList(Arrays.asList("mode", "comma", "third", "space", "period", "tashkeel", "enter"));
    /** Bottom slots that can be hidden / given another text. */
    public static final Set<String> BOTTOM_OPTIONAL = new LinkedHashSet<>(Arrays.asList("comma", "third", "period", "tashkeel"));
    /** Bottom slots that always stay. */
    public static final Set<String> BOTTOM_FIXED = new LinkedHashSet<>(Arrays.asList("mode", "space", "enter"));
    public static final int ROWH_MIN = 60, ROWH_MAX = 160;
    /** Per-key height and text size limits (%). */
    public static final int KEYH_MIN = 50, KEYH_MAX = 160, TEXT_MIN = 50, TEXT_MAX = 200;
    /** Arabic letter rows a design may have. */
    public static final int AR_ROWS_MIN = 1, AR_ROWS_MAX = 6;

    // ------------------------------------------------------------------ one key's changes
    public static final class KeyMod {
        public List<String> popup;      // null = the usual long-press list
        public float w = 1f;            // width factor
        public boolean hidden;
        public String merged;           // letter merged into this key
        public String text;             // other text written / shown
        public String action;           // a command instead of a character
        public String lng;              // command on long press
        public Integer bg, fg;          // colours
        public String end;              // letter at the end of a word
        public int hgt = 100;           // key height (% of its row)
        public int ts = 100;            // text size (%)

        public boolean isEmpty() {
            return popup == null && w == 1f && !hidden && merged == null && text == null && action == null && lng == null && bg == null && fg == null && end == null
                    && hgt == 100 && ts == 100;
        }

        public KeyMod copy() {
            KeyMod m = new KeyMod();
            m.popup = popup == null ? null : new ArrayList<>(popup);
            m.w = w; m.hidden = hidden; m.merged = merged; m.text = text; m.action = action; m.lng = lng; m.bg = bg; m.fg = fg; m.end = end;
            m.hgt = hgt; m.ts = ts;
            return m;
        }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject().put("w", (double) w).put("h", hidden);
            if (popup != null) o.put("p", new JSONArray(popup));
            if (merged != null) o.put("m", merged);
            if (text != null) o.put("x", text);
            if (action != null) o.put("a", action);
            if (lng != null) o.put("l", lng);
            if (bg != null) o.put("bg", (int) bg);
            if (fg != null) o.put("fg", (int) fg);
            if (end != null) o.put("e", end);
            if (hgt != 100) o.put("hg", hgt);
            if (ts != 100) o.put("ts", ts);
            return o;
        }

        static KeyMod fromJson(JSONObject o) {
            KeyMod m = new KeyMod();
            m.w = (float) o.optDouble("w", 1);
            m.hidden = o.optBoolean("h", false);
            m.popup = strList(o.optJSONArray("p"));
            m.merged = optStr(o, "m");
            m.text = optStr(o, "x");
            m.action = optStr(o, "a");
            m.lng = optStr(o, "l");
            m.bg = o.has("bg") ? o.optInt("bg") : null;
            m.fg = o.has("fg") ? o.optInt("fg") : null;
            m.end = optStr(o, "e");
            m.hgt = clamp(o.optInt("hg", 100), KEYH_MIN, KEYH_MAX);
            m.ts = clamp(o.optInt("ts", 100), TEXT_MIN, TEXT_MAX);
            return m;
        }
    }

    // ------------------------------------------------------------------ a key the user added
    public static final class Added {
        public String id, part, after, out, action, lng, end;
        public int row;
        public List<String> popup = new ArrayList<>();
        public float w = 1f;
        public Integer bg, fg;
        public int hgt = 100, ts = 100;

        public Added copy() {
            Added a = new Added();
            a.id = id; a.part = part; a.row = row; a.after = after; a.out = out; a.popup = new ArrayList<>(popup); a.w = w;
            a.action = action; a.bg = bg; a.fg = fg; a.lng = lng; a.end = end; a.hgt = hgt; a.ts = ts;
            return a;
        }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject().put("id", id).put("lang", part).put("row", row).put("after", after == null ? "" : after)
                    .put("out", out == null ? "" : out).put("p", new JSONArray(popup)).put("w", (double) w);
            if (action != null) o.put("a", action);
            if (bg != null) o.put("bg", (int) bg);
            if (fg != null) o.put("fg", (int) fg);
            if (lng != null) o.put("l", lng);
            if (end != null) o.put("e", end);
            if (hgt != 100) o.put("hg", hgt);
            if (ts != 100) o.put("ts", ts);
            return o;
        }

        static Added fromJson(JSONObject o) {
            Added a = new Added();
            a.id = o.optString("id", "k" + Long.toString(System.nanoTime(), 36));
            a.part = o.optString("lang", "ar");
            a.row = o.optInt("row", 0);
            String af = o.optString("after", "");
            a.after = af.isEmpty() ? null : af;
            a.out = o.optString("out", "");
            List<String> p = strList(o.optJSONArray("p"));
            a.popup = p == null ? new ArrayList<>() : p;
            a.w = (float) o.optDouble("w", 1);
            a.action = optStr(o, "a");
            a.bg = o.has("bg") ? o.optInt("bg") : null;
            a.fg = o.has("fg") ? o.optInt("fg") : null;
            a.lng = optStr(o, "l");
            a.end = optStr(o, "e");
            a.hgt = clamp(o.optInt("hg", 100), KEYH_MIN, KEYH_MAX);
            a.ts = clamp(o.optInt("ts", 100), TEXT_MIN, TEXT_MAX);
            return a;
        }
    }

    // ------------------------------------------------------------------ the design
    public static final class Design {
        public String id = "", name = "الترتيب الأصلي";
        public List<List<String>> ar = rows(AR_ROWS), en = rows(EN_ROWS);
        public String digits = "1234567890";
        public List<String> tools = new ArrayList<>(Arrays.asList(Tools.IDS));
        public List<String> bottom = new ArrayList<>(BOTTOM);
        public final Map<String, KeyMod> keys = new LinkedHashMap<>();
        public final List<Added> added = new ArrayList<>();
        public boolean uniform;
        public int keyScale = 100;
        public List<List<String>> sym = rows(SYM_ROWS);
        public final Set<String> parts = new LinkedHashSet<>();
        public final Map<String, List<String>> bottoms = new LinkedHashMap<>();
        public List<Integer> rowH = new ArrayList<>(Arrays.asList(100, 100, 100, 100, 100));
        public final Map<String, Integer> xrows = new LinkedHashMap<>();
        /** The tashkeel key (ـَ) stays in the Arabic bottom row even when «زر التشكيل بجانب النقطة» is off. */
        public boolean tashkeel;

        public boolean isPreset() { return id.isEmpty() || id.startsWith("preset_"); }

        /** Changes of key label in part ("ar", "en", "digits", "sym", "bottom", "bottom@fr"); never null. */
        public KeyMod mod(String part, String label) {
            KeyMod m = keys.get(part + ":" + label);
            return m != null ? m : new KeyMod();
        }

        public void setMod(String part, String label, KeyMod m) {
            if (m == null || m.isEmpty()) keys.remove(part + ":" + label); else keys.put(part + ":" + label, m);
        }

        /** Key in part whose merged letter is label, or null. */
        public String mergedInto(String part, String label) {
            for (Map.Entry<String, KeyMod> e : keys.entrySet())
                if (e.getKey().startsWith(part + ":") && label.equals(e.getValue().merged)) return e.getKey().substring(part.length() + 1);
            return null;
        }

        /** Hides or shows a key; showing a merged letter also undoes its merge. */
        public void toggleHidden(String part, String label) {
            KeyMod m = mod(part, label).copy();
            boolean was = m.hidden;
            m.hidden = !was;
            setMod(part, label, m);
            if (was) {
                String host = mergedInto(part, label);
                if (host != null) { KeyMod h = mod(part, host).copy(); h.merged = null; setMod(part, host, h); }
            }
        }

        /** Puts letter other on key label (other's own key hides). */
        public void merge(String part, String label, String other) {
            if (label.equals(other)) return;
            unmerge(part, label);
            KeyMod m = mod(part, label).copy();
            m.merged = other;
            setMod(part, label, m);
            KeyMod o = mod(part, other).copy();
            o.hidden = true;
            setMod(part, other, o);
        }

        public void unmerge(String part, String label) {
            KeyMod m = mod(part, label);
            String other = m.merged;
            if (other == null) return;
            m = m.copy();
            m.merged = null;
            setMod(part, label, m);
            KeyMod o = mod(part, other).copy();
            o.hidden = false;
            setMod(part, other, o);
        }

        /** Bottom part name for a language: its own bottom row when it has one. */
        public String bottomPart(String lang) {
            if (bottoms.containsKey(lang)) return "bottom@" + lang;
            if (bottoms.containsKey(LATIN) && !Langs.arabicScript(lang)) return "bottom@" + LATIN;
            return "bottom";
        }

        public List<String> bottomOrder(String part) {
            if (!"bottom".equals(part) && part.startsWith("bottom@")) {
                List<String> l = bottoms.get(part.substring(7));
                if (l != null) return l;
            }
            return bottom;
        }

        public List<Added> addedIn(String part) {
            List<Added> l = new ArrayList<>();
            for (Added a : added) if (part.equals(a.part)) l.add(a);
            return l;
        }

        public Design copy() { return fromJson(toJson()); }

        /** This design's own parts over base (used for a theme's design). */
        public Design over(Design base) {
            if (parts.isEmpty()) return this;
            Design d = base.copy();
            if (parts.contains("ar")) d.ar = rowsCopy(ar);
            if (parts.contains("en")) d.en = rowsCopy(en);
            if (parts.contains("digits")) d.digits = digits;
            if (parts.contains("bottom")) { d.bottom = new ArrayList<>(bottom); d.bottoms.clear(); d.bottoms.putAll(bottoms); d.tashkeel = tashkeel; }
            if (parts.contains("tools")) d.tools = new ArrayList<>(tools);
            if (parts.contains("sym")) d.sym = rowsCopy(sym);
            for (Iterator<String> it = d.keys.keySet().iterator(); it.hasNext(); ) if (parts.contains(partOf(it.next()))) it.remove();
            for (Map.Entry<String, KeyMod> e : keys.entrySet()) if (parts.contains(partOf(e.getKey()))) d.keys.put(e.getKey(), e.getValue().copy());
            for (Iterator<Added> it = d.added.iterator(); it.hasNext(); ) if (parts.contains(basePart(it.next().part))) it.remove();
            for (Added a : added) if (parts.contains(basePart(a.part))) d.added.add(a.copy());
            if (parts.contains("ar") || parts.contains("en")) { d.uniform = uniform; d.keyScale = keyScale; d.rowH = new ArrayList<>(rowH); }
            for (Map.Entry<String, Integer> e : xrows.entrySet()) if (parts.contains(e.getKey())) d.xrows.put(e.getKey(), e.getValue());
            return d;
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id).put("name", name).put("ar", rowsJson(ar)).put("en", rowsJson(en)).put("digits", digits)
                        .put("tools", new JSONArray(tools)).put("bottom", new JSONArray(bottom));
                JSONObject k = new JSONObject();
                for (Map.Entry<String, KeyMod> e : keys.entrySet()) k.put(e.getKey(), e.getValue().toJson());
                o.put("keys", k);
                JSONArray ad = new JSONArray(), xad = new JSONArray();
                for (Added a : added) ("top".equals(a.part) || "under".equals(a.part) ? xad : ad).put(a.toJson());
                o.put("added", ad).put("uniform", uniform).put("keyScale", keyScale).put("sym", rowsJson(sym)).put("parts", new JSONArray(parts));
                JSONObject b = new JSONObject();
                for (Map.Entry<String, List<String>> e : bottoms.entrySet()) b.put(e.getKey(), new JSONArray(e.getValue()));
                o.put("bottoms", b).put("rowH", new JSONArray(rowH));
                if (tashkeel) o.put("tk", true);
                if (!xrows.isEmpty() || xad.length() > 0) {
                    JSONObject x = new JSONObject();
                    for (Map.Entry<String, Integer> e : xrows.entrySet()) x.put(e.getKey(), (int) e.getValue());
                    o.put("xrows", x).put("xadded", xad);
                }
            } catch (Exception ignored) { }
            return o;
        }

        public static Design fromJson(JSONObject o) {
            Design d = new Design();
            if (o == null) return d;
            d.id = o.optString("id", "");
            d.name = o.optString("name", d.name);
            List<List<String>> r = rowsFrom(o.optJSONArray("ar"));
            if (r != null && r.size() >= AR_ROWS_MIN && r.size() <= AR_ROWS_MAX) d.ar = r;
            r = rowsFrom(o.optJSONArray("en"));
            if (r != null && r.size() == 3) d.en = r;
            String dg = o.optString("digits", "1234567890");
            if (validDigits(dg)) d.digits = dg;
            List<String> t = strList(o.optJSONArray("tools"));
            if (t != null && !t.isEmpty()) {
                d.tools = t;
                for (String id : Tools.IDS) if (!d.tools.contains(id)) d.tools.add(id);
            }
            List<String> b = strList(o.optJSONArray("bottom"));
            if (b != null && b.containsAll(BOTTOM_FIXED)) d.bottom = fixBottom(b);
            JSONObject k = o.optJSONObject("keys");
            if (k != null) for (Iterator<String> it = k.keys(); it.hasNext(); ) {
                String key = it.next();
                JSONObject m = k.optJSONObject(key);
                if (m != null && key.indexOf(':') > 0) d.keys.put(key, KeyMod.fromJson(m));
            }
            addAll(d.added, o.optJSONArray("added"));
            addAll(d.added, o.optJSONArray("xadded"));
            d.uniform = o.optBoolean("uniform", false);
            d.tashkeel = o.optBoolean("tk", false);
            d.keyScale = Math.max(60, Math.min(160, o.optInt("keyScale", 100)));
            r = rowsFrom(o.optJSONArray("sym"));
            if (r != null && r.size() == SYM_ROWS.length) d.sym = r;
            List<String> p = strList(o.optJSONArray("parts"));
            if (p != null) d.parts.addAll(p);
            JSONObject bs = o.optJSONObject("bottoms");
            if (bs != null) for (Iterator<String> it = bs.keys(); it.hasNext(); ) {
                String lang = it.next();
                List<String> l = strList(bs.optJSONArray(lang));
                if (l != null && l.containsAll(BOTTOM_FIXED)) d.bottoms.put(lang, fixBottom(l));
            }
            JSONArray rh = o.optJSONArray("rowH");
            if (rh != null && rh.length() == 5) {
                d.rowH = new ArrayList<>();
                for (int i = 0; i < 5; i++) d.rowH.add(Math.max(ROWH_MIN, Math.min(ROWH_MAX, rh.optInt(i, 100))));
            }
            JSONObject x = o.optJSONObject("xrows");
            if (x != null) for (Iterator<String> it = x.keys(); it.hasNext(); ) {
                String key = it.next();
                if ("top".equals(key) || "under".equals(key)) d.xrows.put(key, Math.max(ROWH_MIN, Math.min(ROWH_MAX, x.optInt(key, 100))));
            }
            return d;
        }
    }

    static void addAll(List<Added> l, JSONArray a) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) l.add(Added.fromJson(o));
        }
    }

    static List<String> fixBottom(List<String> l) {
        List<String> out = new ArrayList<>();
        for (String s : l) if (BOTTOM.contains(s) && !out.contains(s)) out.add(s);
        for (String s : BOTTOM) if (!out.contains(s)) out.add(s);
        return out;
    }

    static boolean validDigits(String s) {
        if (s == null || s.length() != 10) return false;
        for (char c : "1234567890".toCharArray()) if (s.indexOf(c) < 0) return false;
        return true;
    }

    public static String partOf(String key) { int i = key.indexOf(':'); return basePart(i < 0 ? key : key.substring(0, i)); }

    static String basePart(String part) { return part != null && part.startsWith("bottom@") ? "bottom" : part; }

    static int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }

    static String optStr(JSONObject o, String k) { return o.has(k) && !o.isNull(k) ? o.optString(k) : null; }

    static List<String> strList(JSONArray a) {
        if (a == null) return null;
        List<String> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) l.add(a.optString(i));
        return l;
    }

    static JSONArray rowsJson(List<List<String>> rows) {
        JSONArray a = new JSONArray();
        for (List<String> r : rows) a.put(new JSONArray(r));
        return a;
    }

    static List<List<String>> rowsFrom(JSONArray a) {
        if (a == null) return null;
        List<List<String>> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            List<String> r = strList(a.optJSONArray(i));
            if (r == null) return null;
            l.add(r);
        }
        return l;
    }

    static List<List<String>> rows(String[][] src) {
        List<List<String>> l = new ArrayList<>();
        for (String[] r : src) l.add(new ArrayList<>(Arrays.asList(r)));
        return l;
    }

    public static List<List<String>> rowsCopy(List<List<String>> src) {
        List<List<String>> l = new ArrayList<>();
        for (List<String> r : src) l.add(new ArrayList<>(r));
        return l;
    }

    static String[] sp(String s) { return s.trim().split(" +"); }

    static final String[][] AR_ROWS = {sp("ض ص ث ق ف غ ع ه خ ح ج"), sp("ش س ي ب ل ا ت ن م ك ط"), sp("ذ ء ؤ ر ى ة و ز ظ د")};
    static final String[][] EN_ROWS = {sp("q w e r t y u i o p"), sp("a s d f g h j k l"), sp("z x c v b n m")};
    /** Symbol keys the design can reorder (pages ?123 / =\<), in five rows. */
    static final String[][] SYM_ROWS = {sp("@ # $ _ & - + ( ) /"), sp("* \" ' : ; ! ?"), sp("~ ` | • √ π ÷ × § ∆"), sp("£ € ¥ ¢ ^ ° = { } \\"), sp("% © ® ™ ✓ [ ]")};

    // ------------------------------------------------------------------ presets
    public static final Design ORIGINAL = new Design();
    public static final Design MIDAD, IPHONE, MICROSOFT, PC, ARABIC2;
    /** bottoms key of the bottom row shared by the non-Arabic languages (a design can keep them on the usual row). */
    public static final String LATIN = "latin";
    public static final List<Design> PRESETS;

    static {
        IPHONE = preset(P_IPHONE, "آيفون", "ض ص ث ق ف غ ع ه خ ح ج", "ش س ي ب ل ا ت ن م ك ة", "ء ظ ط ذ د ز ر و ى ؤ");
        IPHONE.setMod("ar", "ؤ", hiddenMod());
        MICROSOFT = preset(P_MICROSOFT, "مايكروسوفت", "ض ص ث ق ف غ ع ه خ ح ج د", "ش س ي ب ل ا ت ن م ك ذ", "ء ؤ ر ى ة و ز ظ ط");
        PC = preset(P_PC, "الكمبيوتر", "ض ص ث ق ف غ ع ه خ ح ج د", "ش س ي ب ل ا ت ن م ك ط", "ء ؤ ر ى ة و ز ظ ذ");
        Added ya = new Added();
        ya.id = "pc_yeh_hamza"; ya.part = "ar"; ya.row = 2; ya.after = null; ya.out = "ئ"; ya.popup.add("~");
        Added la = new Added();
        la.id = "pc_lam_alef"; la.part = "ar"; la.row = 2; la.after = "ر"; la.out = "لا"; la.popup.addAll(Arrays.asList("لآ", "لأ", "لإ"));
        PC.added.add(ya);
        PC.added.add(la);
        ARABIC2 = preset(P_ARABIC2, "العربية 2", "ض ص ق ف غ ع ه خ ح ج", "ش س ي ب ل ا ت ن م ك", "ظ ط ذ د ز ر و ة ث ء ؤ ى");
        for (String s : sp("ء ؤ ى")) ARABIC2.setMod("ar", s, hiddenMod());
        MIDAD = midad();
        PRESETS = Collections.unmodifiableList(Arrays.asList(MIDAD, ORIGINAL, IPHONE, MICROSOFT, PC, ARABIC2));
    }

    /** «مِداد (الافتراضي)»: the order of his phone — rows «ض ص ق ف غ ع ه خ ح ج» / «ش س ي ب ل ا ت ن م ك» / «ظ ط ذ د ز ر و ة ث ⌫»
     *  (ء ؤ ى on long press of ا و ي), a wider ⌫, and the bottom row ?123 · ـَ · - · space · . · ؟ · ↵ (comma and emoji off).
     *  Other languages keep the usual bottom row. */
    static Design midad() {
        Design d = preset(P_MIDAD, "مِداد", "ض ص ق ف غ ع ه خ ح ج", "ش س ي ب ل ا ت ن م ك", "ظ ط ذ د ز ر و ة ث ء ؤ ى");
        for (String s : sp("ء ؤ ى")) d.setMod("ar", s, hiddenMod());
        KeyMod del = new KeyMod();
        del.w = 1.25f;
        d.setMod("ar", "delete", del);
        d.tashkeel = true;
        d.bottom = new ArrayList<>(Arrays.asList("mode", "tashkeel", "comma", "third", "space", "period", "enter"));
        d.setMod("bottom", "comma", hiddenMod());
        d.setMod("bottom", "third", hiddenMod());
        String[][] w = {{"mode", "0.75"}, {"tashkeel", "0.93"}, {"period", "0.93"}, {"enter", "0.875"}};
        for (String[] x : w) { KeyMod m = new KeyMod(); m.w = Float.parseFloat(x[1]); d.setMod("bottom", x[0], m); }
        Added dash = new Added();
        dash.id = "midad_dash"; dash.part = "bottom"; dash.after = "tashkeel"; dash.out = "-"; dash.w = 0.93f;
        dash.popup.addAll(Arrays.asList("_", "–", "—", "ـ"));
        Added q = new Added();
        q.id = "midad_question"; q.part = "bottom"; q.after = "period"; q.out = "؟"; q.w = 0.93f;
        q.popup.addAll(Arrays.asList("?", "!", "؛", ":"));
        d.added.add(dash);
        d.added.add(q);
        d.bottoms.put(LATIN, new ArrayList<>(BOTTOM));
        return d;
    }

    static KeyMod hiddenMod() { KeyMod m = new KeyMod(); m.hidden = true; return m; }

    static Design preset(String id, String name, String r1, String r2, String r3) {
        Design d = new Design();
        d.id = id;
        d.name = name;
        d.ar = rows(new String[][]{sp(r1), sp(r2), sp(r3)});
        return d;
    }

    // ------------------------------------------------------------------ store
    private static List<Design> cache;
    private static String cacheSrc;

    /** The user's own designs (newest last). */
    public static synchronized List<Design> saved(Context c) {
        migrate(c);
        String s = Prefs.s(c, "key_designs", "[]");
        if (s == null) s = "[]";
        if (cache == null || !s.equals(cacheSrc)) {
            List<Design> l = new ArrayList<>();
            try {
                JSONArray a = new JSONArray(s);
                for (int i = 0; i < a.length(); i++) {
                    Design d = Design.fromJson(a.optJSONObject(i));
                    if (!d.id.isEmpty() && !d.id.startsWith("preset_")) l.add(d);
                }
            } catch (Exception ignored) { }
            cache = l;
            cacheSrc = s;
        }
        List<Design> out = new ArrayList<>();
        for (Design d : cache) out.add(d.copy());
        return out;
    }

    public static synchronized void storeSaved(Context c, List<Design> l) {
        JSONArray a = new JSONArray();
        for (Design d : l) a.put(d.toJson());
        Prefs.put(c, "key_designs", a.toString());
        Prefs.put(c, "key_design_edited", System.currentTimeMillis());
    }

    /** Adds d as a new design (new id) and returns it. */
    public static Design add(Context c, Design d) {
        Design n = d.copy();
        n.id = "d" + Long.toString(System.currentTimeMillis(), 36);
        n.parts.clear();
        List<Design> l = saved(c);
        l.add(n);
        storeSaved(c, l);
        return n;
    }

    /** Replaces the saved design with the same id. */
    public static void update(Context c, Design d) {
        List<Design> l = saved(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(d.id)) { l.set(i, d.copy()); storeSaved(c, l); return; }
    }

    public static void delete(Context c, String id) {
        List<Design> l = saved(c);
        for (Iterator<Design> it = l.iterator(); it.hasNext(); ) if (it.next().id.equals(id)) it.remove();
        storeSaved(c, l);
        if (id.equals(usedId(c))) Prefs.put(c, "key_design", DEFAULT_ID);
        if (id.equals(Prefs.s(c, "key_design_landscape", "same"))) Prefs.put(c, "key_design_landscape", DEFAULT_ID);
    }

    /** Id of the portrait design in use: pref key_design, or our default when the user never picked one
     *  (an empty id stored by the user is «كيبورد برو», the original order). */
    public static String usedId(Context c) {
        // an iPhone-style theme that reset the order (removed key_design) keeps the original rows, as before
        if (!Prefs.get(c).contains("key_design") && Prefs.b(c, "ios_layout", false)) return "";
        String id = Prefs.s(c, "key_design", DEFAULT_ID);
        return id == null ? DEFAULT_ID : id;
    }

    /** Design by id (the user's, then the presets); unknown ids give the original order. */
    public static Design byId(Context c, String id) {
        if (id == null) id = "";
        for (Design d : PRESETS) if (d.id.equals(id)) return d.copy();
        for (Design d : saved(c)) if (d.id.equals(id)) return d;
        return ORIGINAL.copy();
    }

    /** Id of the design for this orientation (landscape keeps its own when «نفس التخطيط للعمودي والأفقي» is off). */
    public static String activeId(Context c, boolean landscape) {
        migrate(c);
        String land = Prefs.s(c, "key_design_landscape", "same");
        if (landscape && land != null && !"same".equals(land)) return land;
        return usedId(c);
    }

    public static boolean landscape(Context c) {
        return c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    /** The design the keyboard uses now (with the theme's own parts over it). */
    public static synchronized Design current(Context c) {
        String id = activeId(c, landscape(c));
        String key = id + "\u0000" + Prefs.s(c, "key_designs", "") + "\u0000" + Prefs.s(c, "theme_design", "");
        if (curDesign != null && key.equals(curKey)) return curDesign;
        Design d = byId(c, id);
        Design t = themeDesign(c);
        curDesign = t != null ? t.over(d) : d;
        curKey = key;
        return curDesign;
    }

    private static Design curDesign;
    private static String curKey;

    /** The theme's own design (pref theme_design, JSON), or null. */
    public static Design themeDesign(Context c) {
        String s = Prefs.s(c, "theme_design", null);
        if (s == null || !s.trim().startsWith("{")) return null;
        try {
            Design d = Design.fromJson(new JSONObject(s));
            if (d.parts.isEmpty()) d.parts.addAll(Arrays.asList("ar", "en", "digits", "bottom", "tools"));
            return d;
        } catch (Exception e) { return null; }
    }

    /** Uses design d (portrait, or landscape when forLandscape); portrait also orders the toolbar like the design. */
    public static void use(Context c, Design d, boolean forLandscape) {
        if (forLandscape) Prefs.put(c, "key_design_landscape", d.id);
        else { Prefs.put(c, "key_design", d.id); orderToolbar(c, d); }
        Prefs.put(c, "key_design_edited", System.currentTimeMillis());
    }

    /** Sorts the tools on the bar by the design's tool order. */
    public static void orderToolbar(Context c, Design d) {
        String s = Prefs.s(c, "toolbar_tools", null);
        if (s == null) return;
        List<String> bar = new ArrayList<>();
        for (String p : s.split(",")) { p = p.trim(); if (!p.isEmpty() && !bar.contains(p)) bar.add(p); }
        final List<String> order = d.tools;
        List<String> sorted = new ArrayList<>(bar);
        Collections.sort(sorted, (a, b) -> Integer.compare(idx(order, a), idx(order, b)));
        if (!sorted.equals(bar)) Prefs.put(c, "toolbar_tools", Langs.join(sorted));
    }

    static int idx(List<String> l, String s) { int i = l.indexOf(s); return i < 0 ? Integer.MAX_VALUE : i; }

    /** Round-1 prefs (key_design as JSON, key_design_preset) → ids. */
    static void migrate(Context c) {
        String kd = Prefs.s(c, "key_design", "");
        String preset = Prefs.s(c, "key_design_preset", null);
        if (kd == null) kd = "";
        if (!kd.trim().startsWith("{") && preset == null) return;
        String presetId = preset == null || "original".equals(preset) || preset.isEmpty() ? "" : "preset_" + preset;
        String newId = presetId;
        if (kd.trim().startsWith("{")) {
            try {
                JSONObject o = new JSONObject(kd);
                JSONObject keys = o.optJSONObject("keys");
                if (keys != null && keys.length() > 0) {
                    Design d = byIdRaw(presetId);
                    for (Iterator<String> it = keys.keys(); it.hasNext(); ) {
                        String id = it.next();
                        JSONObject k = keys.optJSONObject(id);
                        if (k == null) continue;
                        String part = id.startsWith("lat:") ? "en" : id.startsWith("ar:") ? "ar" : null;
                        if (part == null) continue;
                        String label = id.substring(id.indexOf(':') + 1);
                        KeyMod m = d.mod(part, label).copy();
                        if (k.has("w")) m.w = (float) Math.max(0.5, Math.min(2, k.optDouble("w", 1)));
                        if (k.has("c")) m.bg = (int) k.optLong("c");
                        d.setMod(part, label, m);
                    }
                    d.name = o.optString("name", "").isEmpty() ? "تصميمي" : o.optString("name");
                    d.id = "d" + Long.toString(System.currentTimeMillis(), 36);
                    JSONArray a;
                    try { a = new JSONArray(Prefs.s(c, "key_designs", "[]")); } catch (Exception e) { a = new JSONArray(); }
                    JSONArray b = new JSONArray();
                    for (int i = 0; i < a.length(); i++) { JSONObject x = a.optJSONObject(i); if (x != null && x.has("ar")) b.put(x); }
                    b.put(d.toJson());
                    Prefs.put(c, "key_designs", b.toString());
                    newId = d.id;
                }
            } catch (Exception ignored) { }
        }
        Prefs.put(c, "key_design", newId);
        Prefs.get(c).edit().remove("key_design_preset").apply();
    }

    static Design byIdRaw(String id) {
        for (Design d : PRESETS) if (d.id.equals(id)) return d.copy();
        return ORIGINAL.copy();
    }
}
