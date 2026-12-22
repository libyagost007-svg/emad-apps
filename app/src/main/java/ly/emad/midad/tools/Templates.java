package ly.emad.midad.tools;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reply templates: 3 built-ins plus the user's shortcuts whose phrase has {{variables}}. */
final class Templates {
    private Templates() { }

    static final class Tpl { String name, body, key; List<String> vars = new ArrayList<>(); List<String> labels = new ArrayList<>(); boolean builtin; }

    private static final Pattern VAR = Pattern.compile("\\{\\{\\s*([^{}]{1,30}?)\\s*\\}\\}");

    static final String[][] BUILTIN = {
            {"اعتذار عن التأخير", "مرحبًا {{name}}، أعتذر عن التأخير. سأصل خلال {{detail}}.", "الاسم", "الوقت المتوقع"},
            {"تأكيد حجز", "مرحبًا {{name}}، تم تأكيد حجزك في {{detail}}.", "الاسم", "الموعد"},
            {"متابعة طلب", "مرحبًا {{name}}، طلبك رقم {{detail}} قيد التجهيز.", "الاسم", "رقم الطلب"},
    };

    static List<String> vars(String body) {
        LinkedHashSet<String> s = new LinkedHashSet<>();
        Matcher m = VAR.matcher(body);
        while (m.find() && s.size() < 6) s.add(m.group(1).trim());
        return new ArrayList<>(s);
    }

    static boolean isTemplate(String phrase) { return phrase != null && VAR.matcher(phrase).find(); }

    static String fill(String body, Map<String, String> values) { return fill(body, values, true); }

    /** Fills the variables; unfilled ones stay as {{name}} for the preview, or are removed when keep is false. */
    static String fill(String body, Map<String, String> values, boolean keep) {
        Matcher m = VAR.matcher(body);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String v = values.get(m.group(1).trim());
            m.appendReplacement(sb, Matcher.quoteReplacement(v == null || v.isEmpty() ? (keep ? m.group(0) : "") : v));
        }
        m.appendTail(sb);
        return keep ? sb.toString() : sb.toString().replaceAll("[ \\t]{2,}", " ").replaceAll(" ([،,.])", "$1");
    }

    static List<Tpl> all(Context c) {
        List<Tpl> l = new ArrayList<>();
        for (String[] b : BUILTIN) {
            Tpl t = new Tpl();
            t.name = b[0]; t.body = b[1]; t.builtin = true;
            t.vars.add("name"); t.vars.add("detail");
            t.labels.add(b[2]); t.labels.add(b[3]);
            l.add(t);
        }
        for (TDb.Sc s : TDb.get(c).shortcuts()) {
            if (!s.template && !isTemplate(s.phrase)) continue;
            Tpl t = new Tpl();
            t.name = s.key; t.key = s.key; t.body = s.phrase;
            t.vars = vars(s.phrase);
            t.labels = new ArrayList<>(t.vars);
            l.add(t);
        }
        return l;
    }
}
