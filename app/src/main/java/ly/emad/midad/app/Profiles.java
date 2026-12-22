package ly.emad.midad.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Named settings («إعداداتي»، «الشغل»…): each one is the keyboard settings as JSON (Backup's prefs⇄json format), kept in
 *  files/profiles/profiles.json (so backups carry them). The first «حفظ» goes to the current name; later saves ask
 *  «احفظ على «…»» or «احفظ باسم جديد». The settings tab lists them; choosing one applies it to the keyboard. Owner: app. */
final class Profiles {
    private Profiles() { }

    static final String DEFAULT_NAME = "إعداداتي";

    /** Settings that are state or content, not a look to switch between. */
    static final Set<String> SKIP = new HashSet<>(Arrays.asList("kb_in_use_at", "cur_lang", "float_x", "float_y", "float_width", "emoji_counts",
            "recent_emoji", "key_design_edited", "theme_edited", "seen_new_themes", "layout_edit_landscape", "tools_theme_recent",
            "whats_new_version_seen", "requests_updated", "tr_from", "tr_to", "read_tr_to", "notif_asked", "pro_plan", "push_lang",
            "stickers_deleted", "ai_tool_added", "bar_hide_hint_seen", "apply_parts", "key_designs", "gif_history", "gif_recents", "clip_list",
            "ai_lim_hit", "tools_clip_seen"));

    static boolean profileKey(String k) {
        if (k == null || SKIP.contains(k) || Backup.isContentKey(k)) return false;
        return !(k.startsWith("ai_usage_") || k.startsWith("ai_rl_") || k.startsWith("profile_") || k.contains("password") || k.contains("token"));
    }

    // ------------------------------------------------------------------ store
    static File file(Context c) {
        File d = new File(c.getFilesDir(), "profiles");
        d.mkdirs();
        return new File(d, "profiles.json");
    }

    static synchronized JSONObject load(Context c) {
        File f = file(c);
        if (!f.exists()) return new JSONObject();
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; }
            return new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static synchronized void store(Context c, JSONObject o) {
        File f = file(c), tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { return; }
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
    }

    static JSONArray list(JSONObject o) {
        JSONArray a = o.optJSONArray("list");
        return a == null ? new JSONArray() : a;
    }

    static List<String> names(Context c) {
        JSONArray a = list(load(c));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) { JSONObject p = a.optJSONObject(i); if (p != null) out.add(p.optString("name")); }
        return out;
    }

    static boolean any(Context c) { return list(load(c)).length() > 0; }

    static String current(Context c) {
        String n = load(c).optString("current", "");
        return n.isEmpty() ? DEFAULT_NAME : n;
    }

    static long savedAt(Context c, String name) {
        JSONObject p = find(list(load(c)), name);
        return p == null ? 0 : p.optLong("saved");
    }

    static JSONObject find(JSONArray a, String name) {
        for (int i = 0; i < a.length(); i++) { JSONObject p = a.optJSONObject(i); if (p != null && name.equals(p.optString("name"))) return p; }
        return null;
    }

    /** The saved keyboard settings as JSON (only settings, see profileKey). */
    static JSONObject snapshot(Context c) {
        SharedPreferences r = Staging.real(c);
        List<String> keys = new ArrayList<>();
        for (String k : r.getAll().keySet()) if (profileKey(k)) keys.add(k);
        JSONObject out = new JSONObject();
        for (Map.Entry<String, ?> e : r.getAll().entrySet()) {
            if (!keys.contains(e.getKey())) continue;
            try { out.put(e.getKey(), Backup.valueToJson(e.getValue())); } catch (Exception ignored) { }
        }
        return out;
    }

    /** Saves the current real settings under name and makes it the current name. */
    static void saveAs(Context c, String name) {
        JSONObject o = load(c);
        JSONArray a = list(o);
        JSONObject p = find(a, name);
        try {
            if (p == null) { p = new JSONObject().put("name", name); a.put(p); }
            p.put("prefs", snapshot(c));
            p.put("saved", System.currentTimeMillis());
            o.put("list", a);
            o.put("current", name);
        } catch (Exception ignored) { }
        store(c, o);
    }

    /** Applies a saved name to the keyboard: the current name keeps what is set now, then the chosen one is written. */
    static boolean apply(Context c, String name) {
        String cur = current(c);
        if (any(c) && find(list(load(c)), cur) != null) saveAs(c, cur);
        JSONObject o = load(c);
        JSONObject p = find(list(o), name);
        if (p == null) return false;
        JSONObject prefs = p.optJSONObject("prefs");
        if (prefs == null) prefs = new JSONObject();
        SharedPreferences r = Staging.real(c);
        SharedPreferences.Editor e = r.edit();
        for (String k : r.getAll().keySet()) if (profileKey(k) && !prefs.has(k)) e.remove(k);
        Iterator<String> it = prefs.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (profileKey(k)) Backup.putJson(e, k, prefs.optJSONObject(k));
        }
        e.commit();
        try { o.put("current", name); } catch (Exception ignored) { }
        store(c, o);
        return true;
    }

    static void delete(Context c, String name) {
        JSONObject o = load(c);
        JSONArray a = list(o), b = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject p = a.optJSONObject(i); if (p != null && !name.equals(p.optString("name"))) b.put(p); }
        try { o.put("list", b); } catch (Exception ignored) { }
        store(c, o);
    }

    // ------------------------------------------------------------------ save flow (pages)
    /** «حفظ» on a staged page. Nothing to save → a toast. First save → straight to the current name; later → asks same / new name. */
    static void savePressed(Activity a, Runnable after) {
        if (!Staging.dirty(a)) {
            if (!any(a)) { saveAs(a, current(a)); }
            Sheets.toast(a, "ما فيش تعديلات جديدة");
            if (after != null) after.run();
            return;
        }
        if (!any(a)) { commitTo(a, current(a)); if (after != null) after.run(); return; }
        ask(a, false, after, null);
    }

    /** Leaving a staged page with unsaved edits: «تحفظ التعديلات؟». after runs once the user saved or dropped them. */
    static void askLeave(Activity a, Runnable after) { ask(a, true, after, after); }

    static void ask(Activity a, boolean leaving, Runnable afterSave, Runnable afterDiscard) {
        String name = current(a);
        int n = Staging.changes(a).size();
        Sheets.Sheet s = new Sheets.Sheet(a, "تحفظ التعديلات؟");
        TextView msg = Ui.text(a, "عندك " + count(n) + " على «" + name + "». تبان في كيبورد التجربة، وما توصل للكيبورد إلا لما تحفظها.", 13, 400, Ui.MUTED);
        msg.setLineSpacing(Ui.dpf(a, 3), 1f);
        msg.setPaddingRelative(Ui.dp(a, 22), 0, Ui.dp(a, 22), Ui.dp(a, 8));
        s.body.addView(msg, Ui.lp(Ui.MATCH, Ui.WRAP));
        boolean have = any(a);
        String same = have ? "احفظ على «" + name + "»" : "حفظ";
        s.option(same, "التعديلات تتطبق على الكيبورد", false, () -> {
            s.dismiss();
            commitTo(a, name);
            if (afterSave != null) afterSave.run();
        });
        View fieldBox = newNameBox(a, s, afterSave);
        fieldBox.setVisibility(View.GONE);
        s.option("احفظ باسم جديد", "يبقى «" + name + "» زي ما هو، والتعديلات تنحفظ باسم ثاني", false, () -> {
            fieldBox.setVisibility(View.VISIBLE);
            EditText e = fieldBox.findViewWithTag("name");
            if (e != null) e.requestFocus();
        });
        s.body.addView(fieldBox, Ui.lp(Ui.MATCH, Ui.WRAP));
        if (leaving) {
            View row = s.option("تجاهل", "يرجع كل شي زي ما كان", false, () -> {
                s.dismiss();
                Staging.drop();
                if (afterDiscard != null) afterDiscard.run();
            });
            TextView t = findFirstText(row);
            if (t != null) t.setTextColor(Ui.DANGER);
        }
        s.show();
    }

    static View newNameBox(Activity a, Sheets.Sheet s, Runnable afterSave) {
        LinearLayout box = Ui.hbox(a);
        box.setPaddingRelative(Ui.dp(a, 18), Ui.dp(a, 4), Ui.dp(a, 18), Ui.dp(a, 8));
        EditText e = Sheets.field(a, "الاسم (مثلاً: الشغل)", null, false);
        e.setTag("name");
        e.setContentDescription("الاسم الجديد");
        box.addView(e, Ui.lp(0, Ui.WRAP, 1));
        TextView ok = Ui.primary(a, "احفظ", v -> {
            String n = e.getText().toString().trim();
            if (n.isEmpty()) { Sheets.toast(a, "اكتب اسم"); return; }
            s.dismiss();
            commitTo(a, n);
            if (afterSave != null) afterSave.run();
        });
        ok.setContentDescription("احفظ بالاسم الجديد");
        LinearLayout.LayoutParams l = Ui.lp(Ui.WRAP, Ui.WRAP);
        l.setMarginStart(Ui.dp(a, 8));
        box.addView(ok, l);
        return box;
    }

    static TextView findFirstText(View v) {
        if (v instanceof TextView) return (TextView) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { TextView t = findFirstText(g.getChildAt(i)); if (t != null) return t; }
        }
        return null;
    }

    /** Commits the staged edits to the keyboard and stores them under name. */
    static void commitTo(Activity a, String name) {
        Staging.commit(a);
        saveAs(a, name);
        Sheets.toast(a, "انحفظت على «" + name + "»");
    }

    static String count(int n) {
        if (n <= 1) return "تعديل واحد";
        if (n == 2) return "تعديلين";
        if (n <= 10) return n + " تعديلات";
        return n + " تعديل";
    }

    // ------------------------------------------------------------------ switcher (settings tab)
    static void pick(Activity a, Runnable after) {
        List<String> names = names(a);
        String cur = current(a);
        if (!names.contains(cur)) names.add(0, cur);
        Sheets.Sheet s = new Sheets.Sheet(a, "الإعدادات المحفوظة");
        TextView msg = Ui.text(a, "اختار اسم وتتطبق إعداداته على الكيبورد فوراً. تنحفظ أسماء جديدة من زر «حفظ» في صفحات الشكل والأزرار.", 13, 400, Ui.MUTED);
        msg.setLineSpacing(Ui.dpf(a, 3), 1f);
        msg.setPaddingRelative(Ui.dp(a, 22), 0, Ui.dp(a, 22), Ui.dp(a, 8));
        s.body.addView(msg, Ui.lp(Ui.MATCH, Ui.WRAP));
        for (String n : names) {
            long t = savedAt(a, n);
            String sub = t == 0 ? "ما انحفظش بعد" : "آخر حفظ: " + android.text.format.DateFormat.format("yyyy/MM/dd HH:mm", t);
            View row = s.option(n, sub, n.equals(cur), () -> {
                s.dismiss();
                if (n.equals(cur)) return;
                if (apply(a, n)) Sheets.toast(a, "تطبّقت «" + n + "»");
                if (after != null) after.run();
            });
            if (!n.equals(cur)) row.setOnLongClickListener(v -> {
                s.dismiss();
                Pages.confirmDanger(a, "حذف «" + n + "»؟", "الكيبورد ما يتغيرش، بس الاسم يختفي من القائمة.", "حذف", () -> {
                    delete(a, n);
                    if (after != null) after.run();
                });
                return true;
            });
        }
        s.show();
    }
}
