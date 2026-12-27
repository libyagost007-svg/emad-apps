package ly.emad.idara.fill;

import android.app.assist.AssistStructure;
import android.util.Pair;
import android.view.View;
import android.view.ViewStructure;
import android.view.autofill.AutofillId;

import java.util.ArrayList;
import java.util.List;

/** صفحة تطبيق آخر كما يعطيها أندرويد لخدمة التعبئة: خانات الكتابة وأنواعها فقط. لا يُحفظ منها شيء ولا يُكتب في أي سجل. */
final class Page {
    static final class Field {
        AutofillId id;
        int kind;
        int maxLen = -1;
        boolean web;            // خانة في صفحة ويب
        String around = "", domain = "", text = "";
        Fields.F f;
    }

    final String pkg;
    final List<Field> fields = new ArrayList<>();
    private String lastText = "", domain = "";

    Page(AssistStructure s) {
        pkg = s.getActivityComponent() == null ? "" : s.getActivityComponent().getPackageName();
        for (int i = 0; i < s.getWindowNodeCount(); i++) walk(s.getWindowNodeAt(i).getRootViewNode(), 0);
        boolean pass = false;
        for (Field x : fields) if ((x.kind = Fields.kind(x.f)) == Fields.PASSWORD) pass = true;
        if (pass) for (Field x : fields) { x.f.withPassword = true; x.kind = Fields.kind(x.f); }
    }

    private void walk(AssistStructure.ViewNode n, int depth) {
        if (n == null || depth > 90) return;
        String was = domain;
        if (n.getWebDomain() != null && !n.getWebDomain().isEmpty()) domain = n.getWebDomain();
        boolean shown = n.getVisibility() == View.VISIBLE;
        if (shown && input(n)) {
            Field x = new Field();
            x.id = n.getAutofillId();
            x.domain = domain;
            x.maxLen = n.getMaxTextLength();
            Fields.F f = x.f = new Fields.F();
            f.hints = n.getAutofillHints();
            f.id = s(n.getIdEntry());
            f.hint = s(n.getHint());
            f.desc = s(n.getContentDescription());
            f.inputType = n.getInputType();
            f.maxLen = x.maxLen;
            f.label = lastText;
            ViewStructure.HtmlInfo h = n.getHtmlInfo();
            x.web = h != null;
            if (h != null && h.getAttributes() != null) for (Pair<String, String> a : h.getAttributes()) {
                String k = s(a.first), v = s(a.second);
                if (k.equals("type")) f.htmlType = v;
                else if (k.equals("autocomplete")) f.htmlAuto = v;
                else if (k.equals("name") || k.equals("id") || k.equals("label") || k.equals("placeholder")) f.htmlName += v + " ";
            }
            x.around = f.hint;
            if (n.getAutofillValue() != null && n.getAutofillValue().isText()) x.text = s(n.getAutofillValue().getTextValue());
            if (x.id != null) fields.add(x);
            lastText = "";
        } else if (shown && n.getText() != null && n.getText().length() > 0 && n.getText().length() < 80) {
            lastText = n.getText().toString();
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChildAt(i), depth + 1);
        domain = was;
    }

    private static boolean input(AssistStructure.ViewNode n) {
        if (n.getAutofillType() != View.AUTOFILL_TYPE_TEXT) return false;
        ViewStructure.HtmlInfo h = n.getHtmlInfo();
        if (h != null) return "input".equalsIgnoreCase(h.getTag());
        String c = s(n.getClassName());
        return n.getInputType() != 0 || n.getAutofillHints() != null || c.isEmpty() || c.endsWith("EditText") || c.contains("AutoComplete") || c.endsWith("TextField")
                || n.getHint() != null;
    }

    Field byId(AutofillId id) { for (Field x : fields) if (x.id.equals(id)) return x; return null; }
    Field first(int kind) { for (Field x : fields) if (x.kind == kind) return x; return null; }

    static String s(CharSequence c) { return c == null ? "" : c.toString(); }
}
