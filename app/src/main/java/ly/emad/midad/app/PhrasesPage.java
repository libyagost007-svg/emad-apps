package ly.emad.midad.app;

import android.text.InputFilter;
import android.text.Spanned;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import ly.emad.midad.core.Prefs;

/** «الاختصارات»: his own shortcuts only. His words: «خليني حرية الاختيار … لما نكتب ثلاث حروف منها يعطيني الجملة الفلانية».
 *  Setting {@code phrases} = JSON [{"k": letters, "v": phrase}]; missing = exactly his example «الس» → «السلام عليكم ورحمة الله وبركاته». */
final class PhrasesPage extends Page {
    static final String DEFAULT_K = "الس", DEFAULT_V = "السلام عليكم ورحمة الله وبركاته";

    static final class Item {
        String k, v;
        Item(String k, String v) { this.k = k; this.v = v; }
    }

    private LinearLayout list;
    private EditText keyField, phraseField;
    private TextView addBtn, cancelBtn, err;
    private int editing = -1;

    PhrasesPage(MainActivity a) { super(a); }

    @Override String id() { return "phrases"; }

    @Override String title() { return "الاختصارات"; }

    /** The list in effect (draft first). */
    static List<Item> read(Prefs.Src s) {
        List<Item> out = new ArrayList<>();
        String raw = s.s(Prefs.PHRASES, null);
        if (raw == null) { out.add(new Item(DEFAULT_K, DEFAULT_V)); return out; }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String k = o.optString("k", "").trim(), v = o.optString("v", "").trim();
                // 3.1.4: a sentence with no letters is his own «الجمل المستخدمة» line (shown in the clipboard only)
                if (!v.isEmpty()) out.add(new Item(k, v));
            }
        } catch (Exception e) {
            out.clear();
            out.add(new Item(DEFAULT_K, DEFAULT_V));
        }
        return out;
    }

    static String json(List<Item> l) {
        JSONArray arr = new JSONArray();
        try {
            for (Item it : l) {
                JSONObject o = new JSONObject();
                o.put("k", it.k);
                o.put("v", it.v);
                arr.put(o);
            }
        } catch (Exception ignored) { }
        return arr.toString();
    }

    /** Letters only (Arabic or English), no spaces or digits. */
    static final InputFilter LETTERS = new InputFilter() {
        @Override public CharSequence filter(CharSequence src, int start, int end, Spanned dst, int ds, int de) {
            StringBuilder b = new StringBuilder();
            boolean changed = false;
            for (int i = start; i < end; i++) {
                char ch = src.charAt(i);
                if (Character.isLetter(ch) || ch == '\u0640') b.append(ch); else changed = true;
            }
            return changed ? b.toString() : null;
        }
    };

    @Override View build() {
        LinearLayout col = column();
        col.addView(Ui.section(c, "اختصاراتك"));
        col.addView(noteBox("عندما تكتب الحروف تظهر الجملة أول اقتراح فوق لوحة المفاتيح، وعند الضغط عليها تُستبدل الحروف بالجملة. "
                + "تظهر كل الجمل هنا في الحافظة تحت «الجمل المستخدمة»، والجملة التي بلا حروف تظهر هناك فقط."));
        list = Ui.vbox(c);
        col.addView(list, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 14, 4, 14, 6));
        col.addView(Ui.section(c, "اختصار جديد"));
        LinearLayout form = Ui.cardBox(c);
        keyField = Ui.field(c, "الحروف (مثلًا الس) أو اتركها فارغة", "الحروف");
        keyField.setFilters(new InputFilter[]{LETTERS, new InputFilter.LengthFilter(12)});
        keyField.setSingleLine(true);
        form.addView(keyField, Ui.lp(Ui.MATCH, Ui.WRAP));
        phraseField = Ui.field(c, "الجملة التي تظهر", "الجملة");
        phraseField.setMaxLines(4);
        form.addView(phraseField, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 8, 0, 0));
        err = Ui.text(c, "", 13, 600, Ui.DANGER);
        err.setVisibility(View.GONE);
        form.addView(err, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 6, 0, 0));
        LinearLayout btns = Ui.hbox(c);
        addBtn = Ui.primary(c, "أضف الاختصار", v -> submit());
        btns.addView(addBtn, Ui.lp(0, Ui.WRAP, 1));
        cancelBtn = Ui.secondary(c, "إلغاء", v -> stopEditing());
        LinearLayout.LayoutParams cl = Ui.lp(Ui.WRAP, Ui.WRAP);
        cl.setMarginStart(Ui.dp(c, 8));
        btns.addView(cancelBtn, cl);
        cancelBtn.setVisibility(View.GONE);
        form.addView(btns, Ui.lpm(Ui.MATCH, Ui.WRAP, c, 0, 10, 0, 0));
        form.setLayoutParams(Ui.lpm(Ui.MATCH, Ui.WRAP, c, 14, 4, 14, 6));
        col.addView(form);
        fill();
        return scroll(col);
    }

    private void fill() {
        list.removeAllViews();
        List<Item> l = read(d);
        if (l.isEmpty()) {
            TextView t = Ui.note(c, "لا توجد اختصارات. أضف واحدًا من الأسفل.");
            t.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8));
            list.addView(t);
        }
        for (int i = 0; i < l.size(); i++) {
            final int idx = i;
            Item it = l.get(i);
            LinearLayout row = Ui.hbox(c);
            Ui.card(row);
            row.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
            LinearLayout texts = Ui.vbox(c);
            TextView k = Ui.text(c, it.k.isEmpty() ? "بدون اختصار" : it.k, it.k.isEmpty() ? 13 : 16, 700,
                    it.k.isEmpty() ? Ui.TEXT2 : Ui.GOLD2);
            texts.addView(k);
            TextView v = Ui.text(c, it.v, 14, 400, Ui.TEXT2);
            Ui.ellipsize(v, 2);
            texts.addView(v);
            row.addView(texts, Ui.lp(0, Ui.WRAP, 1));
            String nm = it.k.isEmpty() ? it.v : it.k;
            row.addView(Ui.small(c, "✎", "تعديل " + nm, x -> startEditing(idx)));
            LinearLayout.LayoutParams dl = Ui.lp(Ui.WRAP, Ui.WRAP);
            dl.setMarginStart(Ui.dp(c, 6));
            TextView del = Ui.small(c, "✕", "حذف " + nm, x -> {
                List<Item> cur = read(d);
                if (idx >= cur.size()) return;
                String name = cur.get(idx).k.isEmpty() ? cur.get(idx).v : cur.get(idx).k;
                cur.remove(idx);
                d.put(Prefs.PHRASES, json(cur));
                if (editing == idx) stopEditing(); else if (editing > idx) editing--;
                fill();
                a.toast("حُذف «" + name + "»");
            });
            del.setTextColor(Ui.DANGER);
            row.addView(del, dl);
            LinearLayout.LayoutParams rl = Ui.lp(Ui.MATCH, Ui.WRAP);
            rl.bottomMargin = Ui.dp(c, 8);
            list.addView(row, rl);
        }
    }

    private void startEditing(int idx) {
        List<Item> l = read(d);
        if (idx >= l.size()) return;
        editing = idx;
        keyField.setText(l.get(idx).k);
        phraseField.setText(l.get(idx).v);
        addBtn.setText("حفظ التعديل");
        addBtn.setContentDescription("حفظ التعديل");
        cancelBtn.setVisibility(View.VISIBLE);
        err.setVisibility(View.GONE);
        keyField.requestFocus();
    }

    private void stopEditing() {
        editing = -1;
        keyField.setText("");
        phraseField.setText("");
        addBtn.setText("أضف الاختصار");
        addBtn.setContentDescription("أضف الاختصار");
        cancelBtn.setVisibility(View.GONE);
        err.setVisibility(View.GONE);
    }

    private void submit() {
        String k = keyField.getText().toString().trim(), v = phraseField.getText().toString().trim();
        String problem = null;
        if (v.isEmpty()) problem = "اكتب الجملة";
        List<Item> l = read(d);
        if (problem == null) for (int i = 0; i < l.size(); i++) {
            if (i == editing) continue;
            if (!k.isEmpty() && l.get(i).k.equals(k)) { problem = "الحروف «" + k + "» لها اختصار، عدّله من القائمة"; break; }
            if (k.isEmpty() && l.get(i).k.isEmpty() && l.get(i).v.equals(v)) { problem = "هذه الجملة موجودة"; break; }
        }
        if (problem != null) {
            err.setText(problem);
            err.setVisibility(View.VISIBLE);
            return;
        }
        if (editing >= 0 && editing < l.size()) { l.get(editing).k = k; l.get(editing).v = v; }
        else l.add(new Item(k, v));
        d.put(Prefs.PHRASES, json(l));
        String nm = k.isEmpty() ? (v.length() > 20 ? v.substring(0, 20) + "…" : v) : k;
        a.toast(editing >= 0 ? "عُدّل «" + nm + "»" : "أُضيف «" + nm + "»");
        stopEditing();
        a.hideKeyboard();
        fill();
    }
}
